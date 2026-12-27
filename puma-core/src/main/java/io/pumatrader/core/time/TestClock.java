// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/clock/virtual.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * A clock on simulated time ({@code VirtualClock}), for backtests and tests. Time moves only
 * through {@link #setTime} and {@link #advanceTime}; {@code advanceTime} returns the events that
 * fell due, which the caller matches to handlers and runs.
 *
 * <p>Pending events wait in a queue ordered by time, then name. Cancelling or replacing a timer
 * leaves its entry in the queue, to be skipped when it comes up, and the queue is rebuilt when it
 * holds more than twice as many entries as there are timers. Event IDs come from a seeded source
 * and are drawn only for events that fire, so the same seed and calls give the same IDs.
 *
 * <p>Owned by the engine thread; not thread-safe.
 */
public final class TestClock implements Clock {

    /** A queued event: its timer's name and next time, which must still match when it is due. */
    private record Entry(long tsEvent, String name) { }

    private static final Comparator<Entry> QUEUE_ORDER =
            Comparator.comparingLong(Entry::tsEvent).thenComparing(Entry::name);

    private final EventIds ids;
    private long timeNs;
    private final TreeMap<String, TestTimer> timers = new TreeMap<>();
    private PriorityQueue<Entry> queue = new PriorityQueue<>(QUEUE_ORDER);
    private final CallbackRegistry callbacks = new CallbackRegistry();

    /** A clock at time 0 whose event IDs are drawn from {@code seed}. */
    public TestClock(long seed) {
        this.ids = new EventIds(seed);
    }

    @Override
    public long timestampNs() {
        return timeNs;
    }

    /** Sets the time, in either direction, without firing anything. */
    public void setTime(long timeNs) {
        this.timeNs = timeNs;
    }

    /**
     * Advances to {@code toTimeNs} and returns the events due up to and including it, sorted by
     * time, then name. Each event fires once, however often the clock is advanced to a time.
     *
     * @param setTime whether to move the clock's time to {@code toTimeNs}
     * @throws IllegalStateException if {@code toTimeNs} is before the current time
     */
    public List<TimeEvent> advanceTime(long toTimeNs, boolean setTime) {
        long fromTimeNs = timeNs;
        if (toTimeNs < fromTimeNs) {
            throw new IllegalStateException("Invariant: time must be non-decreasing, `to_time_ns` "
                    + toTimeNs + " < `from_time_ns` " + fromTimeNs);
        }
        if (setTime) {
            timeNs = toTimeNs;
        }
        List<TimeEvent> events = new ArrayList<>();
        Entry entry;
        while ((entry = queue.peek()) != null && entry.tsEvent() <= toTimeNs) {
            queue.poll();
            TestTimer timer = timers.get(entry.name());
            if (timer == null || timer.nextTimeNs() != entry.tsEvent()) {
                continue;
            }
            TimeEvent event = timer.next();
            if (event == null) {
                timers.remove(entry.name());
                continue;
            }
            events.add(event);
            if (timer.isExpired()) {
                timers.remove(entry.name());
            } else {
                queue.add(new Entry(timer.nextTimeNs(), timer.name()));
            }
        }
        compactQueueIfNeeded();
        events.sort(Comparator.comparingLong(TimeEvent::tsEvent).thenComparing(TimeEvent::name));
        return events;
    }

    /** As {@link #advanceTime(long, boolean)}, moving the time. */
    public List<TimeEvent> advanceTime(long toTimeNs) {
        return advanceTime(toTimeNs, true);
    }

    /** The time of the earliest queued event, if any. A skipped stale entry may be the earliest. */
    public OptionalLong nextEventTimeNs() {
        Entry entry = queue.peek();
        return entry == null ? OptionalLong.empty() : OptionalLong.of(entry.tsEvent());
    }

    /** The callback an event under this name would run, if any. */
    public @Nullable TimeEventCallback timerCallback(String name) {
        return callbacks.callback(name);
    }

    /**
     * Pairs each event with its callback.
     *
     * @throws IllegalStateException if an event has neither a callback nor a default handler
     */
    public List<TimeEventHandler> matchHandlers(List<TimeEvent> events) {
        List<TimeEventHandler> handlers = new ArrayList<>(events.size());
        for (TimeEvent event : events) {
            handlers.add(callbacks.handler(event));
        }
        return handlers;
    }

    /** The number of queued entries, stale ones included. */
    int queueSize() {
        return queue.size();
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
        TestTimer timer = timers.get(name);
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
        long nowNs = timeNs;
        long alertNs = Timers.prepareTimeAlert(name, alertTimeNs, allowPast, nowNs);
        Timers.checkCallback(callback, callbacks, name);
        replaceExisting(name);
        if (callback != null) {
            callbacks.registerCallback(name, callback);
        }
        insert(new TestTimer(name, Timers.validInterval(alertNs - nowNs), nowNs, alertNs,
                alertNs == nowNs, ids));
    }

    @Override
    public void setTimerNs(String name, long intervalNs, long startTimeNs,
            @Nullable Long stopTimeNs, @Nullable TimeEventCallback callback, boolean allowPast,
            boolean fireImmediately) {
        Timers.Prepared timer = Timers.prepareTimer(name, intervalNs, startTimeNs, stopTimeNs,
                allowPast, fireImmediately, timeNs);
        Timers.checkCallback(callback, callbacks, name);
        replaceExisting(name);
        if (callback != null) {
            callbacks.registerCallback(name, callback);
        }
        insert(new TestTimer(name, intervalNs, timer.startTimeNs(), timer.stopTimeNs(),
                timer.fireImmediately(), ids));
    }

    @Override
    public OptionalLong nextTimeNs(String name) {
        TestTimer timer = timers.get(name);
        return timer == null || timer.isExpired() ? OptionalLong.empty()
                : OptionalLong.of(timer.nextTimeNs());
    }

    @Override
    public void cancelTimer(String name) {
        TestTimer timer = timers.remove(name);
        if (timer != null) {
            timer.cancel();
        }
        compactQueueIfNeeded();
    }

    @Override
    public void cancelTimers() {
        timers.values().forEach(TestTimer::cancel);
        timers.clear();
        queue.clear();
    }

    /** Cancels every timer, removes the named callbacks and sets the time back to 0. */
    @Override
    public void reset() {
        timeNs = 0;
        timers.clear();
        queue = new PriorityQueue<>(QUEUE_ORDER);
        callbacks.clear();
    }

    private void replaceExisting(String name) {
        TestTimer timer = timers.remove(name);
        if (timer != null && !timer.isExpired()) {
            timer.cancel();
        }
        compactQueueIfNeeded();
    }

    private void insert(TestTimer timer) {
        queue.add(new Entry(timer.nextTimeNs(), timer.name()));
        timers.put(timer.name(), timer);
        compactQueueIfNeeded();
    }

    private void compactQueueIfNeeded() {
        if (queue.size() > timers.size() * 2L) {
            PriorityQueue<Entry> compacted = new PriorityQueue<>(QUEUE_ORDER);
            timers.values().forEach(t -> compacted.add(new Entry(t.nextTimeNs(), t.name())));
            queue = compacted;
        }
    }
}
