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
import io.pumatrader.common.logging.LogSink;
import io.pumatrader.common.logging.Slf4jLogSink;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TraderId;

/**
 * A system component with a lifecycle ({@code Component}). {@link ComponentBase} implements the
 * lifecycle; this interface is what the registry and the kernel drive.
 *
 * <p>Each lifecycle method applies its trigger, runs the component's hook, then applies the
 * completing trigger. A hook that throws stops the operation in the in-between state, and the
 * exception propagates; {@link #fault()}, {@link #reset()} and {@link #dispose()} have their own
 * rules for subscriptions, given on each.
 */
public interface Component {

    /** The component's ID. */
    ComponentId componentId();

    /** The current state. */
    ComponentState state();

    /**
     * Registers the component with its trader, clock, cache and bus, and the source of the IDs it
     * mints. Upstream's {@code register} takes no bus, because its bus is thread-local, and no ID
     * source, because it draws IDs at random; the Java bus is an object, and the kernel owns one
     * seeded {@link UuidSource} for every component.
     *
     * @throws IllegalStateException if the component is already registered
     */
    void register(TraderId traderId, Clock clock, Cache cache, MessageBus msgbus,
            UuidSource uuids, LogSink logSink);

    /**
     * {@link #register(TraderId, Clock, Cache, MessageBus, UuidSource, LogSink)}, logging through
     * SLF4J.
     */
    default void register(TraderId traderId, Clock clock, Cache cache, MessageBus msgbus,
            UuidSource uuids) {
        register(traderId, clock, cache, msgbus, uuids, Slf4jLogSink.INSTANCE);
    }

    /**
     * Initializes the component: {@code PRE_INITIALIZED} to {@code READY}.
     *
     * @throws IllegalStateException if the transition is invalid
     */
    void initialize();

    /** Starts the component. */
    void start();

    /**
     * Stops the component. One with work to finish first can return while still running, and stop
     * later.
     */
    void stop();

    /** Resumes the component after a stop or a degrade. */
    void resume();

    /** Degrades the component. */
    void degrade();

    /**
     * Faults the component. Subscriptions are released whether or not the fault hook throws;
     * the component reaches {@code FAULTED} only if it does not.
     */
    void fault();

    /**
     * Resets the component. If the reset hook throws, the component stays {@code RESETTING} and
     * keeps its subscriptions; otherwise they are released and it returns to {@code READY}.
     */
    void reset();

    /**
     * Disposes of the component. If the dispose hook throws, the component moves to
     * {@code FAULTED} without running the fault hook, keeps its subscriptions so a later
     * retirement can release them, and the exception propagates.
     */
    void dispose();

    /**
     * Releases the bus subscriptions the component installed. Runs after a successful reset or
     * dispose, after the fault hook, and when a failed disposal is retired. Must be idempotent.
     */
    void releaseSubscriptions();

    /** Whether the component is {@code READY}. */
    default boolean isReady() {
        return state() == ComponentState.READY;
    }

    /** Whether the component is not {@code RUNNING}. */
    default boolean notRunning() {
        return !isRunning();
    }

    /** Whether the component is {@code RUNNING}. */
    default boolean isRunning() {
        return state() == ComponentState.RUNNING;
    }

    /** Whether the component is {@code STOPPED}. */
    default boolean isStopped() {
        return state() == ComponentState.STOPPED;
    }

    /** Whether the component is {@code DEGRADED}. */
    default boolean isDegraded() {
        return state() == ComponentState.DEGRADED;
    }

    /** Whether the component is {@code FAULTED}. */
    default boolean isFaulted() {
        return state() == ComponentState.FAULTED;
    }

    /** Whether the component is {@code DISPOSED}. */
    default boolean isDisposed() {
        return state() == ComponentState.DISPOSED;
    }
}
