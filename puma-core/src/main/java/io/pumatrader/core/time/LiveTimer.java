// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/live/timer.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import io.pumatrader.core.Check;
import io.pumatrader.core.UnixNanos;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

/**
 * A timer on wall-clock time ({@code LiveTimer}). Its task runs on the scheduler's thread and only
 * sends each event, with the timer's callback, through the {@link TimeEventSender}; the engine
 * thread runs the callback. {@link #start}, {@link #cancel} and the accessors are called from
 * the engine thread.
 *
 * <p>Each start makes a new task with its own state. Cancelling or restarting retires the old
 * task: once retired it can send nothing more, and a fire already reserved before retirement
 * keeps its effect on the next time ({@code TimerTaskState}).
 */
final class LiveTimer {

    private static final int ACTIVE = 0;
    private static final int FIRING = 1;
    private static final int EXHAUSTED = 2;
    private static final int RETIRED = 3;

    /** What retiring a task leaves: the next time, and whether the task had run out. */
    record Retirement(long nextTimeNs, boolean exhausted) { }

    /** A task's state, shared between the engine thread and the scheduler's thread. */
    static final class TaskState {
        private final AtomicInteger status = new AtomicInteger(ACTIVE);
        private final AtomicLong nextTimeNs;

        TaskState(long nextTimeNs) {
            this.nextTimeNs = new AtomicLong(nextTimeNs);
        }

        long nextTimeNs() {
            return nextTimeNs.get();
        }

        /**
         * Reserves a fire for an active task, recording the following time, or exhausting the
         * task when there is none ({@link Timers#NONE}). A retired task reserves nothing.
         */
        boolean reserveFire(long followingNextTimeNs) {
            if (!status.compareAndSet(ACTIVE, FIRING)) {
                return false;
            }
            if (followingNextTimeNs != Timers.NONE) {
                nextTimeNs.set(followingNextTimeNs);
                status.set(ACTIVE);
            } else {
                status.set(EXHAUSTED);
            }
            return true;
        }

        /** Retires the task, waiting out a fire in progress. */
        Retirement retire() {
            while (true) {
                if (status.compareAndSet(ACTIVE, RETIRED)) {
                    return new Retirement(nextTimeNs.get(), false);
                }
                int current = status.get();
                if (current == RETIRED) {
                    return new Retirement(nextTimeNs.get(), false);
                }
                if (current == EXHAUSTED) {
                    return new Retirement(nextTimeNs.get(), true);
                }
                Thread.onSpinWait();
            }
        }
    }

    private final String name;
    private final long intervalNs;
    private final long startTimeNs;
    private final @Nullable Long stopTimeNs;
    private final boolean fireImmediately;
    private final TimeEventCallback callback;
    private final TimeEventSender sender;
    private final TimerScheduler scheduler;
    private final MonotonicTime time;
    private final EventIds ids;
    private volatile AtomicLong nextTimeNs;
    private @Nullable Task task;
    private @Nullable TaskState taskState;
    private boolean exhausted;
    private boolean canceled;

    LiveTimer(String name, long intervalNs, long startTimeNs, @Nullable Long stopTimeNs,
            TimeEventCallback callback, boolean fireImmediately, TimeEventSender sender,
            TimerScheduler scheduler, MonotonicTime time, EventIds ids) {
        Check.validStringUtf8(name, "name");
        Check.positive(intervalNs, "interval_ns");
        this.name = name;
        this.intervalNs = intervalNs;
        this.startTimeNs = startTimeNs;
        this.stopTimeNs = stopTimeNs;
        this.fireImmediately = fireImmediately;
        this.callback = callback;
        this.sender = sender;
        this.scheduler = scheduler;
        this.time = time;
        this.ids = ids;
        long next = fireImmediately ? startTimeNs
                : Timers.nextTimeAfter(startTimeNs, startTimeNs, intervalNs);
        Check.predicateFalse(next == Timers.NONE,
                "first timer event should be within the UnixNanos range");
        this.nextTimeNs = new AtomicLong(next);
    }

    String name() {
        return name;
    }

    long startTimeNs() {
        return startTimeNs;
    }

    boolean fireImmediately() {
        return fireImmediately;
    }

    long nextTimeNs() {
        return nextTimeNs.get();
    }

    /** Cancelled, or its task has finished. */
    boolean isExpired() {
        Task current = task;
        return canceled || (current != null && current.finished.get());
    }

    /** Starts, or restarts, the timer's task. A timer that has run out stays expired. */
    void start() {
        Retirement retired = retireTask();
        if (exhausted) {
            return;
        }
        long observedNext = retired != null ? retired.nextTimeNs() : nextTimeNs.get();
        if (task != null) {
            task.abort();
        }
        long nowNs = time.nowNs();
        if (shouldAdjustPastDueTime(observedNext, nowNs, stopTimeNs)) {
            observedNext = nowNs;
        }
        long next = normalizeStartTimeNs(observedNext, nowNs, stopTimeNs);
        AtomicLong nextAtomic = new AtomicLong(next);
        TaskState state = new TaskState(next);
        nextTimeNs = nextAtomic;
        taskState = state;
        Task started = new Task(state, nextAtomic, next);
        task = started;
        canceled = false;
        started.begin(timerStartDelay(next, time.nowNs()));
    }

    /** Cancels the timer: its task sends nothing more. */
    void cancel() {
        retireTask();
        if (task != null) {
            task.abort();
        }
        canceled = true;
    }

    private @Nullable Retirement retireTask() {
        TaskState state = taskState;
        if (state == null) {
            return null;
        }
        taskState = null;
        Retirement retirement = state.retire();
        exhausted |= retirement.exhausted();
        nextTimeNs.set(retirement.nextTimeNs());
        return retirement;
    }

    /** One run of the timer: a chain of scheduler ticks, one event each. */
    private final class Task {
        private final TaskState state;
        private final AtomicLong nextAtomic;
        private long next;
        private final AtomicBoolean finished = new AtomicBoolean();
        private volatile boolean aborted;
        private volatile TimerScheduler.@Nullable Scheduled scheduled;

        Task(TaskState state, AtomicLong nextAtomic, long next) {
            this.state = state;
            this.nextAtomic = nextAtomic;
            this.next = next;
        }

        void begin(long delayNs) {
            if (!shouldFireScheduledTime(next, stopTimeNs)) {
                finished.set(true);
                return;
            }
            scheduled = scheduler.schedule(delayNs, this::tick);
        }

        void abort() {
            aborted = true;
            TimerScheduler.Scheduled pending = scheduled;
            if (pending != null) {
                pending.cancel();
            }
        }

        private void tick() {
            if (aborted) {
                return;
            }
            long nowNs = time.nowNs();
            TimeEvent event = new TimeEvent(name, ids.next(), next, nowNs);
            long following = next > Long.MAX_VALUE - intervalNs ? Timers.NONE : next + intervalNs;
            boolean expiresAfterFire = expiresAfterScheduledTime(next, stopTimeNs)
                    || following == Timers.NONE;
            if (!state.reserveFire(following)) {
                finished.set(true);
                return;
            }
            if (following != Timers.NONE) {
                nextAtomic.set(following);
            }
            sender.send(new TimeEventHandler(event, callback));
            if (following != Timers.NONE) {
                next = following;
            }
            if (expiresAfterFire || !shouldFireScheduledTime(next, stopTimeNs)) {
                finished.set(true);
                return;
            }
            scheduled = scheduler.schedule(timerStartDelay(next, time.nowNs()), this::tick);
        }
    }

    /** Whether an event at {@code nextTimeNs} is within the inclusive stop time. */
    static boolean shouldFireScheduledTime(long nextTimeNs, @Nullable Long stopTimeNs) {
        return stopTimeNs == null || nextTimeNs <= stopTimeNs;
    }

    /** Whether the timer expires after firing at {@code nextTimeNs}: it is the stop time. */
    static boolean expiresAfterScheduledTime(long nextTimeNs, @Nullable Long stopTimeNs) {
        return stopTimeNs != null && stopTimeNs == nextTimeNs;
    }

    private static boolean isStopBoundary(long nextTimeNs, @Nullable Long stopTimeNs) {
        return stopTimeNs != null && stopTimeNs == nextTimeNs;
    }

    /** Whether a due or past next time moves to now; never the stop boundary. */
    static boolean shouldAdjustPastDueTime(long observedNext, long nowNs,
            @Nullable Long stopTimeNs) {
        return observedNext <= nowNs && !isStopBoundary(observedNext, stopTimeNs);
    }

    /**
     * The first fire time: the observed next time, or now if that has passed, floored to the
     * microsecond; the stop boundary is kept exactly.
     */
    static long normalizeStartTimeNs(long observedNext, long nowNs, @Nullable Long stopTimeNs) {
        if (isStopBoundary(observedNext, stopTimeNs)) {
            return observedNext;
        }
        long start = Math.max(observedNext, nowNs);
        return start - start % UnixNanos.NANOS_PER_MICRO;
    }

    /** The delay before the first fire: {@code max(next - now, 0)}. */
    static long timerStartDelay(long nextTimeNs, long nowNs) {
        return UnixNanos.saturatingDurationSince(nextTimeNs, nowNs);
    }
}
