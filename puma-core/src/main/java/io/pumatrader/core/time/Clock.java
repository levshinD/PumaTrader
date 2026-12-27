// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/clock/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import io.pumatrader.core.UnixNanos;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * The engine's only source of time, and the scheduler of named time alerts and timers. {@link
 * TestClock} runs on simulated time and {@link LiveClock} on wall time.
 *
 * <p>Alerts fire once; timers repeat every interval from a start time, up to an optional,
 * inclusive stop time. Each fires its named callback, or the default handler when it has none.
 * Setting an alert or timer under an existing name replaces it; a refused call leaves the
 * existing one in place. Refusals throw {@link IllegalArgumentException} with upstream's message.
 */
public interface Clock {

    /** The current time, UNIX nanoseconds. */
    long timestampNs();

    /** The current time, UNIX microseconds (truncated). */
    default long timestampUs() {
        return UnixNanos.asMicros(timestampNs());
    }

    /** The current time, UNIX milliseconds (truncated). */
    default long timestampMs() {
        return UnixNanos.asMillis(timestampNs());
    }

    /** The current time in UNIX seconds, for display and the Python boundary only. */
    default double timestamp() {
        return UnixNanos.asSecsDouble(timestampNs());
    }

    /** The current time as an {@link Instant}. */
    default Instant utcNow() {
        long ns = timestampNs();
        return Instant.ofEpochSecond(ns / UnixNanos.NANOS_PER_SECOND,
                ns % UnixNanos.NANOS_PER_SECOND);
    }

    /** The names of the active alerts and timers, sorted. */
    List<String> timerNames();

    /** The number of active alerts and timers. */
    int timerCount();

    /** Whether an active alert or timer has this name. */
    boolean timerExists(String name);

    /** Sets the handler for events whose alert or timer has no callback of its own. */
    void registerDefaultHandler(TimeEventCallback callback);

    /** Removes the default handler; handlers already matched with it no longer run. */
    void cancelDefaultHandler();

    /** Removes the named callbacks; handlers already matched with them no longer run. */
    void cancelCallbacks();

    /**
     * Sets a one-shot alert. A past alert time fires at once when {@code allowPast}, and is
     * refused otherwise.
     *
     * @param callback the alert's callback, or {@code null} for the one already registered under
     *     the name, or the default handler
     */
    void setTimeAlertNs(String name, long alertTimeNs, @Nullable TimeEventCallback callback,
            boolean allowPast);

    /** As {@link #setTimeAlertNs(String, long, TimeEventCallback, boolean)}, allowing the past. */
    default void setTimeAlertNs(String name, long alertTimeNs,
            @Nullable TimeEventCallback callback) {
        setTimeAlertNs(name, alertTimeNs, callback, true);
    }

    /** As {@link #setTimeAlertNs(String, long, TimeEventCallback, boolean)}, with no callback. */
    default void setTimeAlertNs(String name, long alertTimeNs) {
        setTimeAlertNs(name, alertTimeNs, null, true);
    }

    /** As {@link #setTimeAlertNs(String, long, TimeEventCallback, boolean)}, at an instant. */
    default void setTimeAlert(String name, Instant alertTime,
            @Nullable TimeEventCallback callback, boolean allowPast) {
        setTimeAlertNs(name, Timers.toUnixNanos(alertTime), callback, allowPast);
    }

    /**
     * Sets a repeating timer.
     *
     * @param intervalNs the interval, positive
     * @param startTimeNs the time the interval counts from; 0 means now
     * @param stopTimeNs the inclusive stop time, or {@code null} for none; after the start
     * @param callback the timer's callback, or {@code null} for the one already registered under
     *     the name, or the default handler
     * @param allowPast if false, a first event or stop time in the past is refused
     * @param fireImmediately whether the first event is at the start rather than one interval
     *     later
     */
    void setTimerNs(String name, long intervalNs, long startTimeNs, @Nullable Long stopTimeNs,
            @Nullable TimeEventCallback callback, boolean allowPast, boolean fireImmediately);

    /** A timer from now, with no stop time and no callback of its own. */
    default void setTimerNs(String name, long intervalNs) {
        setTimerNs(name, intervalNs, 0, null, null, true, false);
    }

    /** A timer with a start and stop time and no callback of its own. */
    default void setTimerNs(String name, long intervalNs, long startTimeNs,
            @Nullable Long stopTimeNs) {
        setTimerNs(name, intervalNs, startTimeNs, stopTimeNs, null, true, false);
    }

    /**
     * As {@link #setTimerNs(String, long, long, Long, TimeEventCallback, boolean, boolean)}, with
     * a {@link Duration} interval and instants.
     *
     * @throws IllegalArgumentException also if the interval exceeds {@code i64} nanoseconds or an
     *     instant is outside the timestamp range
     */
    default void setTimer(String name, Duration interval, @Nullable Instant startTime,
            @Nullable Instant stopTime, @Nullable TimeEventCallback callback, boolean allowPast,
            boolean fireImmediately) {
        long intervalNs = Timers.toNanos(interval);
        long startNs = startTime == null ? 0 : Timers.toUnixNanos(startTime);
        Long stopNs = stopTime == null ? null : Timers.toUnixNanos(stopTime);
        setTimerNs(name, intervalNs, startNs, stopNs, callback, allowPast, fireImmediately);
    }

    /** The time of a timer's next event, if it is active. */
    OptionalLong nextTimeNs(String name);

    /** Cancels an alert or timer; an unknown name does nothing. */
    void cancelTimer(String name);

    /** Cancels every alert and timer. */
    void cancelTimers();

    /** Cancels every alert and timer and removes the named callbacks. */
    void reset();
}
