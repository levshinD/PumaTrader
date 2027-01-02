// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/component.rs @ 3bc9d273
//  Ported from: nautilus_trader/crates/common/src/actor/registry.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

import io.pumatrader.model.identifiers.ComponentId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The components of one trader, by ID ({@code ComponentRegistry} and its entry points such as
 * {@code start_component}). Upstream's registry is thread-local; this one is an object the
 * kernel owns, on the engine thread.
 *
 * <p>Upstream refuses an entry point on a component that is already borrowed, which happens when
 * a hook calls back into the registry for its own component. This registry marks a component
 * busy for the length of each call, refuses a reentrant call on it, and clears the mark when the
 * call ends, also when it throws.
 */
public final class ComponentRegistry {

    private final Map<ComponentId, Component> components = new LinkedHashMap<>();
    private final Set<ComponentId> busy = new LinkedHashSet<>();

    /** Adds {@code component}, replacing any registered under its ID, as upstream's insert. */
    public void register(Component component) {
        ended(components.put(component.componentId(), component));
        if (component instanceof ComponentBase base) {
            base.onRegistered();
        }
    }

    /** The component registered under {@code id}, or null. */
    public @Nullable Component get(ComponentId id) {
        return components.get(id);
    }

    /**
     * The component registered under {@code id} as a {@code type} ({@code get_actor_unchecked}).
     * Upstream keeps a second, actor registry for typed access; actors are components here, so
     * this registry serves both. Upstream's checked access, which refuses an actor already
     * borrowed, guards Rust aliasing and has no Java counterpart: a reference is returned
     * whether or not a lifecycle call on the component is running.
     *
     * @throws IllegalStateException if no component has {@code id}, or it is not a {@code type}
     */
    public <T extends Component> T get(ComponentId id, Class<T> type) {
        Component component = components.get(Objects.requireNonNull(id, "id"));
        if (component == null) {
            throw new IllegalStateException("Component '" + id + "' not found in registry");
        }
        if (!type.isInstance(component)) {
            throw new IllegalStateException("Component type mismatch for '" + id + "': expected "
                    + type.getName() + ", found " + component.getClass().getName());
        }
        return type.cast(component);
    }

    /**
     * The component registered under {@code id} as a {@code type}, or empty if there is none or
     * it is of another type ({@code try_get_actor_unchecked}).
     */
    public <T extends Component> Optional<T> find(ComponentId id, Class<T> type) {
        Component component = components.get(Objects.requireNonNull(id, "id"));
        return type.isInstance(component) ? Optional.of(type.cast(component)) : Optional.empty();
    }

    /** Whether a component is registered under {@code id} ({@code actor_exists}). */
    public boolean contains(ComponentId id) {
        return components.containsKey(id);
    }

    /** How many components are registered ({@code actor_count}). */
    public int size() {
        return components.size();
    }

    /** Removes and returns the component registered under {@code id}, or null. */
    public @Nullable Component remove(ComponentId id) {
        Component component = components.remove(id);
        ended(component);
        return component;
    }

    /** Removes the component registered under {@code id}, leaving the others. */
    public void deregister(ComponentId id) {
        remove(id);
    }

    /** Ends a registration, so callbacks queued for it are dropped. */
    private static void ended(@Nullable Component component) {
        if (component instanceof ComponentBase base) {
            base.onRemoved();
        }
    }

    /** Whether a call on the component registered under {@code id} is running. */
    public boolean isBusy(ComponentId id) {
        return busy.contains(id);
    }

    /** The registered IDs, in registration order. */
    public List<ComponentId> ids() {
        return List.copyOf(components.keySet());
    }

    /** Starts the component ({@code start_component}). */
    public void start(ComponentId id) {
        run(id, Component::start);
    }

    /** Stops the component, or asks it to, as {@link Component#stop} ({@code stop_component}). */
    public void stop(ComponentId id) {
        run(id, Component::stop);
    }

    /** Resets the component ({@code reset_component}). */
    public void reset(ComponentId id) {
        run(id, Component::reset);
    }

    /** Disposes of the component ({@code dispose_component}). */
    public void dispose(ComponentId id) {
        run(id, Component::dispose);
    }

    /**
     * Releases the component's subscriptions ({@code release_component_subscriptions}), as when
     * retiring a component whose dispose hook failed.
     */
    public void releaseSubscriptions(ComponentId id) {
        run(id, Component::releaseSubscriptions);
    }

    /** The component's state ({@code component_state}). */
    public ComponentState state(ComponentId id) {
        return call(id, Component::state);
    }

    private void run(ComponentId id, Consumer<Component> operation) {
        call(id, component -> {
            operation.accept(component);
            return component;
        });
    }

    /**
     * Runs {@code operation} on the component registered under {@code id}, marked busy.
     *
     * @throws IllegalStateException if no component has {@code id}, or a call on it is running
     */
    private <R> R call(ComponentId id, Function<Component, R> operation) {
        Objects.requireNonNull(id, "id");
        Component component = components.get(id);
        if (component == null) {
            throw new IllegalStateException("Component '" + id + "' not found in registry");
        }
        if (!busy.add(id)) {
            throw new IllegalStateException(
                    "Component '" + id + "' is busy: a lifecycle call on it is already running");
        }
        try {
            return operation.apply(component);
        } finally {
            busy.remove(id);
        }
    }

    /** As upstream's {@code Debug}: the IDs in registration order and the busy count. */
    @Override
    public String toString() {
        return "ComponentRegistry{components=" + components.keySet() + ", busy=" + busy.size()
                + "}";
    }
}
