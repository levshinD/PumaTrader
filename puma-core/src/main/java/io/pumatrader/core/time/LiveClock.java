// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/live/clock.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * A clock on wall-clock time ({@code LiveClock}), for live trading. It is the only class in the
 * core that reads the system clock (CLAUDE.md), and the time it reports is strictly increasing
 * ({@link MonotonicTime}).
 *
 * <p>Timers run on a {@link TimerScheduler} and send their events through a {@link
 * TimeEventSender} to the engine thread, which runs the callbacks. The clock's own methods are
 * called from the engine thread; {@link #timestampNs()} may be called from any thread.
 */
public final class LiveClock implements Clock {

    private static final MonotonicTime SYSTEM_TIME = new MonotonicTime(systemWallTime());

    private final MonotonicTime time;
    private final TimeEventSender sender;
    private final TimerScheduler scheduler;
    private final EventIds ids;
    private final TreeMap<String, LiveTimer> timers = new TreeMap<>();
    private final CallbackRegistry callbacks = new CallbackRegistry();

    /**
     * A clock on the system clock. All system clocks share one {@link MonotonicTime}, as upstream
     * shares one {@code AtomicTime}, so their times are strictly increasing together.
     *
     * @param seed the seed of the event IDs
     */
    public LiveClock(TimeEventSender sender, TimerScheduler scheduler, long seed) {
        this(SYSTEM_TIME, sender, scheduler, seed);
    }

    /** A clock on the given time source. */
    public LiveClock(MonotonicTime time, TimeEventSender sender, TimerScheduler scheduler,
            long seed) {
        this.time = time;
        this.sender = sender;
        this.scheduler = scheduler;
        this.ids = new EventIds(seed);
    }

    /** The system clock, in UNIX nanoseconds. The only read of wall-clock time in the core. */
    public static WallTime systemWallTime() {
        return () -> {
            Instant now = Instant.now();
            return Math.addExact(Math.multiplyExact(now.getEpochSecond(), 1_000_000_000L),
                    now.getNano());
        };
    }

    @Override
    public long timestampNs() {
        return time.nowNs();
    }

    @Override
    public List<String> timerNames() {
        List<String> names = new ArrayList<>();
        timers.forEach((name, timer) -> {
            if (!timer.isExpired()) {
                names.add(name);
            }
        });
        return names;
    }

    @Override
    public int timerCount() {
        return timerNames().size();
    }

    @Override
    public boolean timerExists(String name) {
        LiveTimer timer = timers.get(name);
        return timer != null && !timer.isExpired();
    }

    @Override
    public void registerDefaultHandler(TimeEventCallback callback) {
        callbacks.registerDefaultHandler(callback);
    }

    @Override
    public void cancelDefaultHandler() {
        callbacks.cancelDefaultHandler();
    }

    @Override
    public void cancelCallbacks() {
        callbacks.clear();
    }

    @Override
    public void setTimeAlertNs(String name, long alertTimeNs, @Nullable TimeEventCallback callback,
            boolean allowPast) {
        long nowNs = time.nowNs();
        long alertNs = Timers.prepareTimeAlert(name, alertTimeNs, allowPast, nowNs);
        start(name, Timers.validInterval(alertNs - nowNs), nowNs, alertNs, callback,
                alertNs == nowNs);
    }

    @Override
    public void setTimerNs(String name, long intervalNs, long startTimeNs,
            @Nullable Long stopTimeNs, @Nullable TimeEventCallback callback, boolean allowPast,
            boolean fireImmediately) {
        Timers.Prepared timer = Timers.prepareTimer(name, intervalNs, startTimeNs, stopTimeNs,
                allowPast, fireImmediately, time.nowNs());
        start(name, intervalNs, timer.startTimeNs(), timer.stopTimeNs(), callback,
                timer.fireImmediately());
    }

    private void start(String name, long intervalNs, long startTimeNs, @Nullable Long stopTimeNs,
            @Nullable TimeEventCallback callback, boolean fireImmediately) {
        Timers.checkCallback(callback, callbacks, name);
        replaceExisting(name);
        if (callback != null) {
            callbacks.registerCallback(name, callback);
        }
        TimeEventCallback resolved = callbacks.callback(name);
        if (resolved == null) {
            throw new IllegalStateException("Callback should exist");
        }
        LiveTimer timer = new LiveTimer(name, intervalNs, startTimeNs, stopTimeNs, resolved,
                fireImmediately, sender, scheduler, time, ids);
        timer.start();
        timers.values().removeIf(LiveTimer::isExpired);
        timers.put(name, timer);
    }

    @Override
    public OptionalLong nextTimeNs(String name) {
        LiveTimer timer = timers.get(name);
        return timer == null || timer.isExpired() ? OptionalLong.empty()
                : OptionalLong.of(timer.nextTimeNs());
    }

    @Override
    public void cancelTimer(String name) {
        LiveTimer timer = timers.remove(name);
        if (timer != null) {
            timer.cancel();
        }
    }

    @Override
    public void cancelTimers() {
        timers.values().forEach(LiveTimer::cancel);
        timers.clear();
    }

    @Override
    public void reset() {
        cancelTimers();
        callbacks.clear();
    }

    private void replaceExisting(String name) {
        LiveTimer timer = timers.remove(name);
        if (timer != null && !timer.isExpired()) {
            timer.cancel();
        }
    }
}
