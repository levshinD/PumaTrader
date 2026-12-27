// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A {@link TimerScheduler} stepped by hand on a wall time the test controls, so live timers run
 * deterministically on the test thread. It also collects what the timers send.
 */
final class ManualScheduler implements TimerScheduler, TimeEventSender {

    private static final class Pending {
        final long dueNs;
        final long sequence;
        final Runnable task;
        boolean cancelled;

        Pending(long dueNs, long sequence, Runnable task) {
            this.dueNs = dueNs;
            this.sequence = sequence;
            this.task = task;
        }
    }

    final AtomicLong wallNs;
    final MonotonicTime time;
    final List<TimeEventHandler> sent = new ArrayList<>();
    private final PriorityQueue<Pending> pending = new PriorityQueue<>(
            Comparator.<Pending>comparingLong(p -> p.dueNs).thenComparingLong(p -> p.sequence));
    private long sequence;

    ManualScheduler(long startNs) {
        this.wallNs = new AtomicLong(startNs);
        this.time = new MonotonicTime(wallNs::get);
    }

    @Override
    public Scheduled schedule(long delayNs, Runnable task) {
        Pending p = new Pending(wallNs.get() + delayNs, sequence++, task);
        pending.add(p);
        return () -> p.cancelled = true;
    }

    @Override
    public void send(TimeEventHandler handler) {
        sent.add(handler);
    }

    /** Moves the wall time to {@code toNs}, running every task due on the way, in order. */
    void advanceTo(long toNs) {
        Pending next;
        while ((next = pending.peek()) != null && next.dueNs <= toNs) {
            pending.poll();
            wallNs.set(Math.max(wallNs.get(), next.dueNs));
            if (!next.cancelled) {
                next.task.run();
            }
        }
        wallNs.set(Math.max(wallNs.get(), toNs));
    }

    /** Tasks waiting to run, cancelled ones excluded. */
    long pendingCount() {
        return pending.stream().filter(p -> !p.cancelled).count();
    }

    List<Long> sentTimes() {
        return sent.stream().map(h -> h.event().tsEvent()).toList();
    }
}
