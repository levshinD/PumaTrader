// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/registry.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.identifiers.ComponentId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The actor registry's typed access, which the Java {@link ComponentRegistry} serves (step 6d):
 * upstream's tests from {@code actor/registry.rs}, the four registry tests of
 * {@code actor/tests.rs}, and the missing and wrong-type half of {@code access.rs}'s
 * {@code test_actor_access_distinguishes_missing_wrong_type_and_busy}.
 *
 * <p>Skipped: the detached, owned and queued delivery tests (step 8), the thread-local test
 * (the Java registry is an object), and the {@code access.rs} tests of Rust borrow tracking and
 * allocation lifetimes, which have no Java counterpart.
 */
class ComponentRegistryLookupTest {

    /** Upstream's {@code TestActor}: an ID and a value. */
    static final class ValueComponent extends ComponentBase {
        int value;

        ValueComponent(String id, int value) {
            super(new ComponentId(id));
            this.value = value;
        }
    }

    /** Upstream's {@code OtherActor}, another type under the same ID. */
    static final class OtherComponent extends ComponentBase {
        OtherComponent(String id) {
            super(new ComponentId(id));
        }
    }

    private final ComponentRegistry registry = new ComponentRegistry();

    private static ComponentId id(String value) {
        return new ComponentId(value);
    }

    // -- actor/tests.rs --------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"actor-001", "actor-002"})
    void registerAndGet(String name) {
        var component = new ValueComponent(name, 0);
        registry.register(component);

        assertThat(registry.get(id(name))).isSameAs(component);
    }

    @Test
    void getNonexistent() {
        assertThat(registry.get(id("no_such_actor"))).isNull();
    }

    @Test
    void getActorUncheckedPanic() {
        assertThatThrownBy(() -> registry.get(id("unknown"), ValueComponent.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Component 'unknown' not found in registry");
    }

    @Test
    void getActorUncheckedMutate() {
        registry.register(new ValueComponent("mutant", 0));

        registry.get(id("mutant"), ValueComponent.class).value = 42;

        assertThat(registry.get(id("mutant"), ValueComponent.class).value).isEqualTo(42);
    }

    // -- actor/registry.rs -----------------------------------------------------------------------

    @Test
    void registerAndGetActor() {
        registry.register(new ValueComponent("test-actor", 42));

        assertThat(registry.get(id("test-actor"), ValueComponent.class).value).isEqualTo(42);
    }

    @Test
    void mutationThroughReference() {
        registry.register(new ValueComponent("test-actor-mut", 0));

        ValueComponent component = registry.get(id("test-actor-mut"), ValueComponent.class);
        component.value = 999;

        assertThat(registry.get(id("test-actor-mut"), ValueComponent.class).value)
                .isEqualTo(999);
    }

    @Test
    void tryGetReturnsNoneForMissing() {
        assertThat(registry.find(id("nonexistent"), ValueComponent.class)).isEmpty();
    }

    @Test
    void tryGetReturnsNoneForWrongType() {
        registry.register(new OtherComponent("other-actor"));

        assertThat(registry.find(id("other-actor"), ValueComponent.class)).isEmpty();
    }

    @Test
    void actorRefSurvivesRegistryRemoval() {
        registry.register(new ValueComponent("removable-actor", 7));
        assertThat(registry.size()).isEqualTo(1);
        ValueComponent held = registry.get(id("removable-actor"), ValueComponent.class);

        registry.remove(id("removable-actor"));

        assertThat(registry.contains(id("removable-actor"))).isFalse();
        assertThat(registry.size()).isZero();
        assertThat(held.value).isEqualTo(7);
        held.value = 99;
        assertThat(held.value).isEqualTo(99);
    }

    @Test
    void deregisterActorRemovesOnlyRequestedActorAndRetainsGuard() {
        registry.register(new ValueComponent("removed-actor", 7));
        registry.register(new ValueComponent("retained-actor", 11));
        ValueComponent removed = registry.get(id("removed-actor"), ValueComponent.class);

        registry.deregister(id("removed-actor"));

        assertThat(registry.contains(id("removed-actor"))).isFalse();
        assertThat(registry.contains(id("retained-actor"))).isTrue();
        assertThat(registry.size()).isEqualTo(1);
        assertThat(removed.value).isEqualTo(7);
        assertThat(registry.get(id("retained-actor"), ValueComponent.class).value)
                .isEqualTo(11);
    }

    @Test
    void actorRefSurvivesSameIdReplacement() {
        registry.register(new ValueComponent("replaceable-actor", 1));
        ValueComponent first = registry.get(id("replaceable-actor"), ValueComponent.class);

        registry.register(new ValueComponent("replaceable-actor", 2));

        assertThat(first.value).isEqualTo(1);
        assertThat(registry.get(id("replaceable-actor"), ValueComponent.class).value)
                .isEqualTo(2);
        assertThat(registry.size()).isEqualTo(1);
    }

    @Test
    void getActorUncheckedPanicsOnTypeMismatch() {
        registry.register(new OtherComponent("mismatch-actor"));

        assertThatThrownBy(() -> registry.get(id("mismatch-actor"), ValueComponent.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Component type mismatch for 'mismatch-actor': expected "
                        + ValueComponent.class.getName() + ", found "
                        + OtherComponent.class.getName());
    }

    /** The synchronous case; the queued case waits for step 8. */
    @Test
    void actorEntryRejectsMissingAndMistypedActors() {
        registry.register(new ValueComponent("typed-entry-actor", 3));

        assertThat(registry.find(id("absent-entry-actor"), ValueComponent.class)).isEmpty();
        assertThat(registry.find(id("typed-entry-actor"), OtherComponent.class)).isEmpty();
        assertThat(registry.find(id("typed-entry-actor"), ValueComponent.class)).isPresent();
    }

    // -- actor/access.rs -------------------------------------------------------------------------

    /** The missing and wrong-type half; the busy half is Rust borrow tracking. */
    @Test
    void actorAccessDistinguishesMissingWrongTypeAndBusy() {
        ComponentId checked = id("checked-errors");
        assertThatThrownBy(() -> registry.get(checked, ValueComponent.class))
                .hasMessageContaining("not found");
        registry.register(new ValueComponent("checked-errors", 11));

        assertThatThrownBy(() -> registry.get(checked, OtherComponent.class))
                .hasMessageContaining("type mismatch");
        assertThat(registry.get(checked, ValueComponent.class).value).isEqualTo(11);
    }

    // -- Added -----------------------------------------------------------------------------------

    @Test
    void typedLookupAcceptsASupertype() {
        var component = new ValueComponent("super", 5);
        registry.register(component);

        assertThat(registry.get(id("super"), Component.class)).isSameAs(component);
        assertThat(registry.find(id("super"), ComponentBase.class)).containsSame(component);
    }
}
