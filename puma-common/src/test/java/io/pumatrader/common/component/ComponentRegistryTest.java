// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/component.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.identifiers.ComponentId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * The registry entry points. Upstream's borrow tracking becomes the busy mark: upstream tests
 * set a borrow by hand, so these tests make a component's own hook call back into the registry.
 */
class ComponentRegistryTest {

    private final ComponentRegistry registry = new ComponentRegistry();

    private ComponentId add(TestComponent component) {
        registry.register(component);
        return component.componentId();
    }

    /** Upstream's {@code registry_entry_points}: start, stop, reset, dispose and release. */
    private static Map<String, Consumer<ComponentId>> entryPoints(ComponentRegistry registry) {
        Map<String, Consumer<ComponentId>> entryPoints = new LinkedHashMap<>();
        entryPoints.put("start", registry::start);
        entryPoints.put("stop", registry::stop);
        entryPoints.put("reset", registry::reset);
        entryPoints.put("dispose", registry::dispose);
        entryPoints.put("release", registry::releaseSubscriptions);
        return entryPoints;
    }

    @Test
    void componentBorrowTrackingPreventsDoubleBorrow() {
        ComponentId id = add(new TestComponent("test-component-1"));

        registry.start(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.RUNNING);

        registry.stop(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.STOPPED);
    }

    @Test
    void componentBorrowReleasedAfterLifecycleCall() {
        ComponentId id = add(new TestComponent("test-component-2"));

        registry.start(id);

        assertThat(registry.isBusy(id)).isFalse();
    }

    @Test
    void componentBorrowReleasedOnPanic() {
        TestComponent component = new TestComponent("test-component-3");
        component.panic = true;
        ComponentId id = add(component);

        assertThatThrownBy(() -> registry.start(id)).isInstanceOf(AssertionError.class);

        assertThat(registry.isBusy(id)).isFalse();
        assertThat(registry.state(id)).isEqualTo(ComponentState.STARTING);
    }

    @Test
    void registryEntryPointsRejectUnknownComponent() {
        ComponentId id = new ComponentId("absent-component");

        entryPoints(registry).forEach((name, entryPoint) ->
                assertThatThrownBy(() -> entryPoint.accept(id))
                        .as(name)
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("Component 'absent-component' not found in registry"));
        assertThatThrownBy(() -> registry.state(id))
                .hasMessage("Component 'absent-component' not found in registry");
    }

    @Test
    void registryEntryPointsRejectBorrowedComponent() {
        TestComponent component = new TestComponent("borrowed-component");
        ComponentId id = add(component);
        List<String> errors = new ArrayList<>();
        List<Boolean> busyInside = new ArrayList<>();
        component.onStartAction = () -> {
            busyInside.add(registry.isBusy(id));
            entryPoints(registry).forEach((name, entryPoint) -> {
                try {
                    entryPoint.accept(id);
                    errors.add(name + ": accepted");
                } catch (IllegalStateException e) {
                    errors.add(e.getMessage());
                }
            });
            try {
                registry.state(id);
                errors.add("state: accepted");
            } catch (IllegalStateException e) {
                errors.add(e.getMessage());
            }
        };

        registry.start(id);

        String busy = "Component 'borrowed-component' is busy: a lifecycle call on it is already "
                + "running";
        assertThat(errors).containsExactly(busy, busy, busy, busy, busy, busy);
        assertThat(busyInside).containsExactly(true);
        assertThat(component.releases).isZero();
        assertThat(registry.state(id)).isEqualTo(ComponentState.RUNNING);
        assertThat(registry.isBusy(id)).isFalse();
    }

    @Test
    void aHookMayDriveAnotherComponentThroughTheRegistry() {
        TestComponent outer = new TestComponent("outer");
        ComponentId inner = add(new TestComponent("inner"));
        ComponentId outerId = add(outer);
        outer.onStartAction = () -> registry.start(inner);

        registry.start(outerId);

        assertThat(registry.state(inner)).isEqualTo(ComponentState.RUNNING);
        assertThat(registry.state(outerId)).isEqualTo(ComponentState.RUNNING);
    }

    @Test
    void registryEntryPointsDriveTheFullLifecycle() {
        ComponentId id = add(new TestComponent("lifecycle-component"));
        assertThat(registry.state(id)).isEqualTo(ComponentState.READY);

        registry.start(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.RUNNING);
        registry.stop(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.STOPPED);
        registry.reset(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.READY);
        registry.dispose(id);
        assertThat(registry.state(id)).isEqualTo(ComponentState.DISPOSED);

        assertThat(registry.isBusy(id)).isFalse();
    }

    @Test
    void releaseComponentSubscriptionsInvokesTheComponentHook() {
        TestComponent component = new TestComponent("releasing-component");
        ComponentId id = add(component);

        registry.releaseSubscriptions(id);
        registry.releaseSubscriptions(id);

        assertThat(component.releases).isEqualTo(2);
    }

    @Test
    void aFailedDisposalCanBeRetiredThroughTheRegistry() {
        TestComponent component = new TestComponent("retiring-component");
        component.hooksFail = true;
        ComponentId id = add(component);

        assertThatThrownBy(() -> registry.dispose(id)).hasMessage("on_dispose failed");
        assertThat(registry.state(id)).isEqualTo(ComponentState.FAULTED);
        assertThat(component.releases).isZero();

        registry.releaseSubscriptions(id);
        assertThat(component.releases).isEqualTo(1);
    }

    @Test
    void deregisterComponentRemovesOnlyTheNamedComponent() {
        ComponentId kept = add(new TestComponent("kept-component"));
        ComponentId removed = add(new TestComponent("removed-component"));

        registry.deregister(removed);

        assertThat(registry.get(removed)).isNull();
        assertThat(registry.get(kept)).isNotNull();
        assertThat(registry.state(kept)).isEqualTo(ComponentState.READY);
    }

    @Test
    void componentRegistryDebugReportsComponentsAndBorrows() {
        TestComponent component = new TestComponent("debug-component");
        ComponentId id = add(component);
        add(new TestComponent("other-component"));
        List<String> inside = new ArrayList<>();
        component.onStartAction = () -> inside.add(registry.toString());

        registry.start(id);

        assertThat(inside).containsExactly(
                "ComponentRegistry{components=[debug-component, other-component], busy=1}");
        assertThat(registry).hasToString(
                "ComponentRegistry{components=[debug-component, other-component], busy=0}");
    }

    @Test
    void registryRemoveReturnsTheRegisteredComponent() {
        TestComponent component = new TestComponent("removable");
        ComponentId id = add(component);

        assertThat(registry.remove(id)).isSameAs(component);
        assertThat(registry.remove(id)).isNull();
    }

    @Test
    void registerReplacesAComponentWithTheSameIdAndKeepsOrder() {
        add(new TestComponent("first"));
        add(new TestComponent("second"));
        TestComponent replacement = new TestComponent("first");

        registry.register(replacement);

        assertThat(registry.get(new ComponentId("first"))).isSameAs(replacement);
        assertThat(registry.ids()).extracting(ComponentId::value)
                .containsExactly("first", "second");
    }
}
