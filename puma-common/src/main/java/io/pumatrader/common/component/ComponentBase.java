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

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.common.logging.LogSink;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The lifecycle of {@link Component} as upstream's default trait methods, with the hooks for a
 * subclass to override. A component starts in {@code PRE_INITIALIZED}.
 *
 * <p>Hooks throw unchecked exceptions where upstream returns an error. An {@link Error} is not
 * caught: like a Rust panic it leaves the component in the in-between state.
 */
public abstract class ComponentBase implements Component {

    private final ComponentId componentId;
    private ComponentState state = ComponentState.PRE_INITIALIZED;
    private @Nullable TraderId traderId;
    private @Nullable Clock clock;
    private @Nullable CacheView cache;
    private @Nullable MessageBus msgbus;
    private @Nullable UuidSource uuids;
    private @Nullable ComponentLogger log;
    /** Counts the state transitions, so a queued callback can tell that one has happened. */
    private int lifecycle;
    /** Counts the times the registry has removed or replaced the component. */
    private int removals;
    private boolean removed;
    private boolean staleDelivery;

    /**
     * A component whose ID depends on its class, for a component that takes its name from it.
     * The class is all the function sees, because the component is not built yet.
     */
    protected ComponentBase(Function<Class<?>, ComponentId> componentId) {
        this.componentId = Objects.requireNonNull(componentId.apply(getClass()), "componentId");
    }

    /** A component with {@code componentId}, in {@code PRE_INITIALIZED}. */
    protected ComponentBase(ComponentId componentId) {
        this.componentId = Objects.requireNonNull(componentId, "componentId");
    }

    @Override
    public final ComponentId componentId() {
        return componentId;
    }

    @Override
    public final ComponentState state() {
        return state;
    }

    @Override
    public void register(TraderId traderId, Clock clock, Cache cache, MessageBus msgbus,
            UuidSource uuids, LogSink logSink) {
        if (this.traderId != null) {
            throw new IllegalStateException(
                    "Component " + componentId + " already registered with trader "
                            + this.traderId);
        }
        this.traderId = Objects.requireNonNull(traderId, "traderId");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.cache = Objects.requireNonNull(cache, "cache");
        this.msgbus = Objects.requireNonNull(msgbus, "msgbus");
        this.uuids = Objects.requireNonNull(uuids, "uuids");
        ComponentLogger logger =
                new ComponentLogger(traderId, componentId.value(), clock, logSink);
        this.log = logger;
        logger.debug("Registered " + componentId + " with trader " + traderId);
    }

    /** Whether {@link #register} has run. */
    public final boolean isRegistered() {
        return traderId != null;
    }

    /** The trader ID. @throws IllegalStateException if not registered */
    protected final TraderId traderId() {
        return registered(traderId, "trader ID");
    }

    /** The clock. @throws IllegalStateException if not registered */
    protected final Clock clock() {
        return registered(clock, "clock");
    }

    /** The cache, read-only. @throws IllegalStateException if not registered */
    protected final CacheView cache() {
        return registered(cache, "cache");
    }

    /** The message bus. @throws IllegalStateException if not registered */
    protected final MessageBus msgbus() {
        return registered(msgbus, "message bus");
    }

    /**
     * The source of the IDs the component mints.
     *
     * @throws IllegalStateException if not registered
     */
    protected final UuidSource uuids() {
        return registered(uuids, "ID source");
    }

    /** The component's logger. @throws IllegalStateException if not registered */
    protected final ComponentLogger log() {
        return registered(log, "logger");
    }

    private <T> T registered(@Nullable T value, String resource) {
        if (value == null) {
            throw new IllegalStateException("Cannot access the " + resource + ": component "
                    + componentId + " is not registered");
        }
        return value;
    }

    // -- Lifecycle -------------------------------------------------------------------------------

    @Override
    public final void initialize() {
        transition(ComponentTrigger.INITIALIZE);
    }

    @Override
    public final void start() {
        transition(ComponentTrigger.START);
        beforeStart();
        onStart();
        transition(ComponentTrigger.START_COMPLETED);
    }

    @Override
    public final void stop() {
        if (defersStop()) {
            return;
        }
        transition(ComponentTrigger.STOP);
        onStop();
        transition(ComponentTrigger.STOP_COMPLETED);
    }

    @Override
    public final void resume() {
        transition(ComponentTrigger.RESUME);
        onResume();
        transition(ComponentTrigger.RESUME_COMPLETED);
    }

    @Override
    public final void degrade() {
        transition(ComponentTrigger.DEGRADE);
        onDegrade();
        transition(ComponentTrigger.DEGRADE_COMPLETED);
    }

    @Override
    public final void fault() {
        transition(ComponentTrigger.FAULT);
        try {
            onFault();
        } finally {
            releaseSubscriptions();
        }
        transition(ComponentTrigger.FAULT_COMPLETED);
    }

    @Override
    public final void reset() {
        transition(ComponentTrigger.RESET);
        onReset();
        releaseSubscriptions();
        transition(ComponentTrigger.RESET_COMPLETED);
    }

    @Override
    public final void dispose() {
        transition(ComponentTrigger.DISPOSE);
        try {
            onDispose();
        } catch (RuntimeException e) {
            transition(ComponentTrigger.FAULT);
            transition(ComponentTrigger.FAULT_COMPLETED);
            throw e;
        }
        releaseSubscriptions();
        transition(ComponentTrigger.DISPOSE_COMPLETED);
    }

    private void transition(ComponentTrigger trigger) {
        state = state.transition(trigger);
        lifecycle++;
    }

    // -- Delivery --------------------------------------------------------------------------------

    /**
     * Passes {@code message} to {@code handler}: at once, or through the bus's
     * {@link CallbackQueue} when it is on ({@code deliver_actor}).
     *
     * <p>A queued message belongs to the component's registration, so it is dropped if the
     * registry has removed or replaced the component by the time it runs. If the component's
     * state has changed since it arrived, the handler still runs, with {@link #skipsHooks()}
     * true. A message that arrives after the removal is logged and not queued.
     *
     * @param route what the message is, for the log
     */
    protected final <T> void deliver(String route, T message, Consumer<? super T> handler) {
        CallbackQueue callbacks = msgbus().callbacks();
        if (!callbacks.isQueued()) {
            handler.accept(message);
            return;
        }
        if (removed) {
            log().error("Actor " + componentId + " not found for " + route + " handling");
            return;
        }
        int arrivalLifecycle = lifecycle;
        int arrivalRemovals = removals;
        callbacks.add(() -> {
            if (removals != arrivalRemovals) {
                return;
            }
            staleDelivery = lifecycle != arrivalLifecycle;
            try {
                handler.accept(message);
            } finally {
                staleDelivery = false;
            }
        });
    }

    /**
     * Whether data and timer hooks must be skipped: the component is not running, or its state
     * has changed since the queued message being delivered arrived ({@code stale_delivery}).
     */
    protected final boolean skipsHooks() {
        return staleDelivery || notRunning();
    }

    /** Called by the registry when it takes the component in. */
    final void onRegistered() {
        removed = false;
    }

    /** Called by the registry when it removes or replaces the component. */
    final void onRemoved() {
        removed = true;
        removals++;
    }

    /** Releases nothing; a component that subscribes overrides this. */
    @Override
    public void releaseSubscriptions() {}

    // -- Hooks -----------------------------------------------------------------------------------

    /**
     * Runs on start, before {@link #onStart()}. For work of the framework that a user's
     * {@code onStart} must not be able to skip; a base class that uses it makes it final.
     */
    protected void beforeStart() {}

    /**
     * Whether a stop must not go ahead now. Runs first in {@link #stop()}, in any state. A base
     * class that returns true stops the component itself later, or already has; it makes this
     * method final.
     */
    protected boolean defersStop() {
        return false;
    }

    /** Runs on start. The default logs upstream's warning that it was not overridden. */
    protected void onStart() {
        warnNotOverridden("The `on_start` handler was called when not overridden, it's expected "
                + "that any actions required when stopping the component occur here, such as "
                + "unsubscribing from data");
    }

    /** Runs on stop. The default logs upstream's warning that it was not overridden. */
    protected void onStop() {
        warnNotOverridden("The `on_stop` handler was called when not overridden, it's expected "
                + "that any actions required when stopping the component occur here, such as "
                + "unsubscribing from data");
    }

    /** Runs on resume. The default logs upstream's warning that it was not overridden. */
    protected void onResume() {
        warnNotOverridden("The `on_resume` handler was called when not overridden, it's "
                + "expected that any actions required when resuming the component following a "
                + "stop occur here");
    }

    /** Runs on reset. The default logs upstream's warning that it was not overridden. */
    protected void onReset() {
        warnNotOverridden("The `on_reset` handler was called when not overridden, it's expected "
                + "that any actions required when resetting the component occur here, such as "
                + "resetting indicators and other state");
    }

    /** Runs on dispose. The default does nothing. */
    protected void onDispose() {}

    /** Runs on degrade. The default does nothing. */
    protected void onDegrade() {}

    /** Runs on fault. The default does nothing. */
    protected void onFault() {}

    /**
     * Logs a default hook's warning. Upstream logs through the global logger; a Java component
     * has a logger only once registered, so an unregistered component logs nothing.
     */
    private void warnNotOverridden(String message) {
        ComponentLogger logger = log;
        if (logger != null) {
            logger.warn(message);
        }
    }

    @Override
    public String toString() {
        return componentId.value();
    }
}
