// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import static io.pumatrader.common.actor.ActorFixture.AUDUSD_SIM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.actor.TestDataActor.Seen;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.QuotesResponse;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;
import org.jspecify.annotations.Nullable;

/**
 * Random requests, completion groups, partial and terminal responses, and resets, checked
 * against a model after every step: the envelopes {@code onDataResponse} saw, in order, the
 * pending requests and groups, and the response handlers left on the bus.
 *
 * <p>The model keeps no counters: a group is ready when every one of its children is complete,
 * and groups notify breadth first, in registration order among the groups one completion makes
 * ready. A group fails with the first failed child in its order. A reset forgets everything.
 */
class DataActorRequestPropertiesTest {

    /** One step; the indices pick among the IDs seen so far, cleared ones included. */
    sealed interface Step {
        record Request() implements Step {}

        record Group(List<Integer> picks) implements Step {}

        record Partial(int pick) implements Step {}

        record Terminal(int pick, boolean fail) implements Step {}

        record Reset() implements Step {}
    }

    @Provide
    Arbitrary<List<Step>> steps() {
        Arbitrary<Integer> pick = Arbitraries.integers().between(0, 1_000);
        Arbitrary<Step> step = Arbitraries.frequencyOf(
                Tuple.of(4, Arbitraries.just(new Step.Request())),
                Tuple.of(3, pick.list().ofMinSize(1).ofMaxSize(3)
                        .map(Step.Group::new)),
                Tuple.of(2, pick.map(Step.Partial::new)),
                Tuple.of(5, Combinators.combine(pick,
                        Arbitraries.of(false, true)).as(Step.Terminal::new)),
                Tuple.of(1, Arbitraries.just(new Step.Reset())));
        return step.list().ofMinSize(4).ofMaxSize(24);
    }

    /** The model's request or group. */
    private static final class Entry {
        final List<UUID4> children;
        final boolean group;
        boolean complete;
        @Nullable String reason;

        Entry(List<UUID4> children, boolean group) {
            this.children = children;
            this.group = group;
        }
    }

    private static final class Model {
        final SequencedMap<UUID4, Entry> entries = new LinkedHashMap<>();
        final List<Seen> seen = new ArrayList<>();
        int quotes;

        boolean pending(UUID4 id) {
            Entry entry = entries.get(id);
            return entry != null && !entry.complete;
        }

        /** Completes {@code id} and notifies every group that becomes ready, breadth first. */
        void complete(UUID4 id, @Nullable String reason) {
            Entry entry = entries.get(id);
            entry.complete = true;
            entry.reason = reason;
            seen.add(new Seen(id, true, reason, quotes, false));
            var queue = new ArrayList<UUID4>(readyGroupsWaitingOn(id));
            while (!queue.isEmpty()) {
                UUID4 group = queue.removeFirst();
                notifyGroup(group);
                queue.addAll(readyGroupsWaitingOn(group));
            }
        }

        /** The pending groups holding {@code child} whose children are all complete. */
        private List<UUID4> readyGroupsWaitingOn(UUID4 child) {
            var ready = new ArrayList<UUID4>();
            entries.forEach((id, entry) -> {
                if (entry.group && !entry.complete && entry.children.contains(child)
                        && entry.children.stream().allMatch(c -> entries.get(c).complete)) {
                    ready.add(id);
                }
            });
            return ready;
        }

        private void notifyGroup(UUID4 group) {
            Entry entry = entries.get(group);
            String reason = null;
            for (UUID4 child : entry.children) {
                String failed = entries.get(child).reason;
                if (failed != null) {
                    reason = "Request " + child + ": " + failed;
                    break;
                }
            }
            entry.complete = true;
            entry.reason = reason;
            seen.add(new Seen(group, true, reason, quotes, false));
        }

        /** Registers a group; one whose children are all complete notifies at once. */
        void group(UUID4 id, List<UUID4> children) {
            entries.put(id, new Entry(children, true));
            if (children.stream().allMatch(c -> entries.get(c).complete)) {
                var queue = new ArrayList<UUID4>(List.of(id));
                while (!queue.isEmpty()) {
                    UUID4 group = queue.removeFirst();
                    notifyGroup(group);
                    queue.addAll(readyGroupsWaitingOn(group));
                }
            }
        }

        List<UUID4> pendingIds() {
            var ids = new ArrayList<UUID4>();
            entries.forEach((id, entry) -> {
                if (!entry.complete) {
                    ids.add(id);
                }
            });
            return ids;
        }

        long pendingRequests() {
            return entries.values().stream().filter(e -> !e.group && !e.complete).count();
        }
    }

    @Property(tries = 500)
    void requestsGroupsAndResetsMatchTheModel(@ForAll("steps") List<Step> steps) {
        var fx = new ActorFixture();
        TestDataActor actor = fx.actor();
        var model = new Model();
        List<UUID4> requestIds = new ArrayList<>();
        List<UUID4> allIds = new ArrayList<>();
        var groupIds = new LinkedHashSet<UUID4>();
        boolean nested = false;
        boolean refused = false;
        int failures = 0;

        for (Step step : steps) {
            switch (step) {
                case Step.Request r -> {
                    UUID4 id = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
                    model.entries.put(id, new Entry(List.of(), false));
                    requestIds.add(id);
                    allIds.add(id);
                }
                case Step.Group g -> {
                    if (allIds.isEmpty()) {
                        continue;
                    }
                    var children = new LinkedHashSet<UUID4>();
                    for (int p : g.picks()) {
                        children.add(allIds.get(p % allIds.size()));
                    }
                    List<UUID4> list = List.copyOf(children);
                    if (list.stream().allMatch(model.entries::containsKey)) {
                        UUID4 id = actor.requestGroup(list, null);
                        nested |= list.stream().anyMatch(c -> model.entries.get(c).group);
                        model.group(id, list);
                        allIds.add(id);
                        groupIds.add(id);
                    } else {
                        refused = true;
                        assertThatThrownBy(() -> actor.requestGroup(list, null))
                                .hasMessageStartingWith("Unknown request ID: ");
                    }
                }
                case Step.Partial p -> {
                    if (requestIds.isEmpty()) {
                        continue;
                    }
                    UUID4 id = requestIds.get(p.pick() % requestIds.size());
                    var payload = new QuotesResponse(id, new ClientId("SOURCE"),
                            List.of(AUDUSD_SIM), List.of(ActorFixture.quote(AUDUSD_SIM, 1)), null,
                            null, 1, null);
                    fx.respond(DataResponseEnvelope.of(payload, false, null));
                    if (model.pending(id)) {
                        model.quotes++;
                        model.seen.add(new Seen(id, false, null, model.quotes, true));
                    }
                }
                case Step.Terminal t -> {
                    if (requestIds.isEmpty()) {
                        continue;
                    }
                    UUID4 id = requestIds.get(t.pick() % requestIds.size());
                    String reason = t.fail() ? "failure " + failures++ : null;
                    fx.respond(DataResponseEnvelope.terminal(id, reason));
                    if (model.pending(id)) {
                        model.complete(id, reason);
                    }
                }
                case Step.Reset r -> {
                    actor.reset();
                    model.entries.clear();
                }
            }

            assertThat(actor.responses).containsExactlyElementsOf(model.seen);
            assertThat(actor.pendingRequests()).containsExactlyElementsOf(model.pendingIds());
            assertThat(fx.bus.responseHandlerCount()).isEqualTo(model.pendingRequests());
            assertThat(actor.receivedQuotes).hasSize(model.quotes);
        }

        Map<String, Boolean> labels = new LinkedHashMap<>();
        labels.put("group notified", model.seen.stream()
                .anyMatch(s -> groupIds.contains(s.correlationId())));
        labels.put("group failed", model.seen.stream()
                .anyMatch(s -> groupIds.contains(s.correlationId()) && s.failureReason() != null));
        labels.put("nested group", nested);
        labels.put("refused group", refused);
        labels.forEach((label, hit) -> Statistics.label(label).collect(hit));
    }
}
