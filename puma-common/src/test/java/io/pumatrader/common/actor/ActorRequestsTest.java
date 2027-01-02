// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/requests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's {@code RequestLifecycle} tests. Dropping a Rust {@code ResponseScope} is
 * {@link ActorRequests#leave}. Skipped: {@code replacement_lifecycle_rejects_old_response_scope},
 * which tests Rust's {@code Clone} of the lifecycle; nothing copies it in Java.
 */
class ActorRequestsTest {

    private final UuidSource uuids = UuidSource.seeded(3);
    private final ActorRequests lifecycle = new ActorRequests();

    private UUID4 group(List<UUID4> children) {
        return lifecycle.registerGroup(children, null, uuids::next);
    }

    private ActorRequests.Scope begin(UUID4 id) {
        return Objects.requireNonNull(lifecycle.begin(id), "pending " + id);
    }

    private DataResponseEnvelope next() {
        return Objects.requireNonNull(lifecycle.nextGroupResponse(), "a ready group");
    }

    @Test
    void groupsWaitForAllChildrenAndPreserveFailureOrder() {
        UUID4 first = uuids.next();
        UUID4 second = uuids.next();
        lifecycle.register(first);
        lifecycle.register(second);
        UUID4 group = group(List.of(first, second));
        UUID4 overlapping = group(List.of(second));
        UUID4 parent = group(List.of(group, overlapping));

        ActorRequests.Scope scope = begin(second);
        var response = DataResponseEnvelope.terminal(second, "second failed");
        assertThat(lifecycle.complete(response, scope)).isTrue();
        assertThat(lifecycle.complete(response, scope)).isFalse();
        assertThat(lifecycle.nextGroupResponse()).isNull();
        lifecycle.leave(scope);
        response = next();
        assertThat(response.correlationId()).isEqualTo(overlapping);
        assertThat(response.failureReason()).isEqualTo("Request " + second + ": second failed");
        scope = begin(overlapping);
        assertThat(lifecycle.complete(response, scope)).isTrue();
        lifecycle.leave(scope);
        assertThat(lifecycle.nextGroupResponse()).isNull();

        scope = begin(first);
        response = DataResponseEnvelope.terminal(first, "first failed");
        assertThat(lifecycle.complete(response, scope)).isTrue();
        lifecycle.leave(scope);
        response = next();
        assertThat(response.correlationId()).isEqualTo(group);
        assertThat(response.failureReason()).isEqualTo("Request " + first + ": first failed");
        assertThat(response.completed()).isTrue();
        assertThat(response.response()).isNull();
        assertThat(response.subCorrelationId()).isNull();
        scope = begin(group);
        assertThat(lifecycle.complete(response, scope)).isTrue();
        lifecycle.leave(scope);
        response = next();
        assertThat(response.correlationId()).isEqualTo(parent);
        assertThat(response.failureReason())
                .isEqualTo("Request " + group + ": Request " + first + ": first failed");
        assertThat(lifecycle.nextGroupResponse()).isNull();
    }

    @Test
    void completedChildrenRemainJoinableAndScopesDeferNotifications() {
        UUID4 child = uuids.next();
        lifecycle.register(child);
        ActorRequests.Scope scope = begin(child);
        assertThat(lifecycle.complete(DataResponseEnvelope.terminal(child, null), scope))
                .isTrue();
        UUID4 first = group(List.of(child));
        UUID4 second = group(List.of(child));
        assertThat(lifecycle.nextGroupResponse()).isNull();
        lifecycle.leave(scope);

        for (UUID4 id : List.of(first, second)) {
            DataResponseEnvelope response = next();
            assertThat(response.correlationId()).isEqualTo(id);
            assertThat(response.completed()).isTrue();
            assertThat(response.failureReason()).isNull();
            assertThat(response.response()).isNull();
            assertThat(response.subCorrelationId()).isNull();
            ActorRequests.Scope groupScope = begin(id);
            assertThat(lifecycle.complete(response, groupScope)).isTrue();
            lifecycle.leave(groupScope);
        }

        assertThat(lifecycle.nextGroupResponse()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"empty", "duplicate", "unknown"})
    void invalidGroupHasNoEffects(String kind) {
        UUID4 child = uuids.next();
        UUID4 unknown = uuids.next();
        lifecycle.register(child);
        List<UUID4> ids = switch (kind) {
            case "empty" -> List.of();
            case "duplicate" -> List.of(child, child);
            default -> List.of(child, unknown);
        };
        String expected = switch (kind) {
            case "empty" -> "Request group must not be empty";
            case "duplicate" -> "Duplicate request ID in group: " + child;
            default -> "Unknown request ID: " + unknown;
        };

        assertThatThrownBy(() -> group(ids))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expected);
        assertThat(lifecycle.size()).isEqualTo(1);
        assertThat(lifecycle.isPending(child)).isTrue();
        assertThat(lifecycle.hasNoGroups()).isTrue();
    }

    @Test
    void clearInvalidatesScopesAndDiscardsReadyGroups() {
        UUID4 child = uuids.next();
        lifecycle.register(child);
        UUID4 group = group(List.of(child));
        ActorRequests.Scope scope = begin(child);
        var response = DataResponseEnvelope.terminal(child, null);
        assertThat(lifecycle.complete(response, scope)).isTrue();

        assertThat(lifecycle.clear()).isEmpty();
        assertThat(lifecycle.isPending(group)).isFalse();
        lifecycle.register(child);
        assertThat(lifecycle.complete(response, scope)).isFalse();
        assertThat(lifecycle.isPending(child)).isTrue();
        lifecycle.leave(scope);

        assertThat(lifecycle.nextGroupResponse()).isNull();
        assertThat(lifecycle.hasNoGroups()).isTrue();
    }

    // -- Added -----------------------------------------------------------------------------------

    @Test
    void aCompletionIsTakenOnceAndOnlyInItsOwnGeneration() {
        UUID4 id = uuids.next();
        List<UUID4> ran = new ArrayList<>();
        var response = DataResponseEnvelope.terminal(id, null);
        lifecycle.register(id);
        lifecycle.onCompletion(id, ran::add);
        ActorRequests.Scope scope = begin(id);

        Objects.requireNonNull(lifecycle.takeCompletion(response, scope)).accept(id);
        assertThat(ran).containsExactly(id);
        assertThat(lifecycle.takeCompletion(response, scope)).isNull();
        assertThat(lifecycle.hasNoGroups()).isTrue();

        // The same ID registered again after a clear keeps its completion from the old scope.
        lifecycle.clear();
        lifecycle.register(id);
        lifecycle.onCompletion(id, ran::add);
        assertThat(lifecycle.takeCompletion(response, scope)).isNull();
        lifecycle.leave(scope);
        assertThat(lifecycle.takeCompletion(response, begin(id))).isNotNull();

        lifecycle.onCompletion(id, ran::add);
        lifecycle.clear();
        assertThat(lifecycle.hasNoGroups()).isTrue();
    }

    @Test
    void clearReturnsPendingRequestsButNotGroupsInRegistrationOrder() {
        UUID4 first = uuids.next();
        UUID4 second = uuids.next();
        lifecycle.register(first);
        lifecycle.register(second);
        group(List.of(first));

        assertThat(lifecycle.pending()).hasSize(3).startsWith(first, second);
        assertThat(lifecycle.clear()).containsExactly(first, second);
        assertThat(lifecycle.pending()).isEmpty();
    }

    @Test
    void groupIdIsDrawnOnlyAfterTheChildrenAreChecked() {
        var drawn = new int[1];
        assertThatThrownBy(() -> lifecycle.registerGroup(List.of(), null, () -> {
            drawn[0]++;
            return uuids.next();
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(drawn[0]).isZero();
    }

    @Test
    void leavingAScopeTwiceClosesItOnce() {
        UUID4 child = uuids.next();
        lifecycle.register(child);
        ActorRequests.Scope scope = begin(child);
        assertThat(lifecycle.complete(DataResponseEnvelope.terminal(child, null), scope))
                .isTrue();
        UUID4 group = group(List.of(child));

        lifecycle.leave(scope);
        lifecycle.leave(scope);

        assertThat(next().correlationId()).isEqualTo(group);
    }
}
