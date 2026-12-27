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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's {@code live/clock.rs} tests, on a {@link ManualScheduler}. Upstream's tests that
 * pause a send on the timer thread to race a replacement are covered by the task retirement tests
 * in {@link LiveTimerTest}. Skipped: the global sender test and the deadline schedule test.
 */
class LiveClockTest {

    private static final long START = 1_000_000_000_000L;
    private static final long SECOND = 1_000_000_000L;

    private final ManualScheduler scheduler = new ManualScheduler(START);
    private final LiveClock clock = new LiveClock(scheduler.time, scheduler, scheduler, 5);

    /** Upstream's {@code test_live_clock_revokes_queued_callbacks}. */
    @ParameterizedTest(name = "recurring={0} named={1}")
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void revokesQueuedCallbacks(boolean recurring, boolean named) {
        AtomicInteger calls = new AtomicInteger();
        TimeEventCallback callback = e -> calls.incrementAndGet();
        clock.registerDefaultHandler(callback);
        for (boolean retire : new boolean[] {false, true}) {
            TimeEventCallback explicit = named ? callback : null;
            if (recurring) {
                clock.setTimerNs("queued", 60 * SECOND, 0, null, explicit, true, true);
            } else {
                clock.setTimeAlertNs("queued", clock.timestampNs(), explicit);
            }
            scheduler.advanceTo(scheduler.wallNs.get());
            TimeEventHandler message = scheduler.sent.removeLast();
            clock.cancelTimers();
            if (retire) {
                clock.cancelDefaultHandler();
                clock.cancelCallbacks();
            }
            message.run();
            assertThat(calls).hasValue(1);
        }
    }

    /** Replacing a timer cancels the old task; only the new interval fires afterwards. */
    @Test
    void timerReplacementCancelsPreviousTask() {
        clock.registerDefaultHandler(e -> { });
        clock.setTimerNs("replace", 10_000_000);
        scheduler.advanceTo(START + 10_000_000);
        scheduler.sent.clear();

        clock.setTimerNs("replace", 30_000_000);
        scheduler.advanceTo(START + 200_000_000);

        List<Long> times = scheduler.sentTimes();
        assertThat(times).hasSizeGreaterThanOrEqualTo(3);
        for (int i = 1; i < times.size(); i++) {
            assertThat(times.get(i) - times.get(i - 1)).isEqualTo(30_000_000);
        }
    }

    @Test
    void timeAlertPersistsCallback() {
        clock.registerDefaultHandler(e -> { });
        clock.setTimeAlertNs("alert-callback", clock.timestampNs() + 60 * SECOND);

        assertThat(clock.timerExists("alert-callback")).isTrue();
        assertThat(clock.nextTimeNs("alert-callback")).isPresent();
        clock.cancelTimers();
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void resetStopsActiveTimers() {
        clock.setTimerNs("reset-test", 15_000_000, 0, null, e -> { }, true, false);
        scheduler.advanceTo(START + 15_000_000);
        assertThat(scheduler.sent).hasSize(1);
        assertThat(clock.timerCount()).isEqualTo(1);

        clock.reset();
        scheduler.advanceTo(START + 100_000_000);

        assertThat(scheduler.sent).hasSize(1);
        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
        assertThatThrownBy(() -> clock.setTimerNs("reset-test", 15_000_000))
                .hasMessage("No callbacks provided");
    }

    @Test
    void timerExistsConsistentAfterExpiry() {
        clock.registerDefaultHandler(e -> { });
        long interval = 10_000_000;
        long stop = clock.timestampNs();
        clock.setTimerNs("expiring", interval, stop - interval, stop, null, true, false);

        scheduler.advanceTo(stop + interval);

        assertThat(scheduler.sentTimes()).containsExactly(stop);
        assertThat(clock.timerExists("expiring")).isFalse();
        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
        assertThat(clock.nextTimeNs("expiring")).isEmpty();
    }

    @Test
    void failedSetTimeAlertPreservesExistingTimer() {
        long alertTime = clock.timestampNs() + SECOND;
        clock.setTimeAlertNs("alert", alertTime, e -> { });
        assertThat(clock.nextTimeNs("alert")).hasValue(alertTime);
        clock.cancelCallbacks();

        assertThatThrownBy(() -> clock.setTimeAlertNs("alert", alertTime + SECOND))
                .hasMessage("No callbacks provided");
        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.nextTimeNs("alert")).hasValue(alertTime);
    }

    @Test
    void timeIsStrictlyIncreasing() {
        long first = clock.timestampNs();
        long second = clock.timestampNs();
        scheduler.wallNs.set(START - SECOND);

        assertThat(second).isGreaterThan(first);
        assertThat(clock.timestampNs()).isGreaterThan(second);
    }

    @Test
    void monotonicTimeFollowsTheWallClockForward() {
        AtomicLong wall = new AtomicLong(100);
        MonotonicTime time = new MonotonicTime(wall::get);

        assertThat(time.nowNs()).isEqualTo(100);
        assertThat(time.nowNs()).isEqualTo(101);
        wall.set(500);
        assertThat(time.nowNs()).isEqualTo(500);
        wall.set(50);
        assertThat(time.nowNs()).isEqualTo(501);
    }

    @Test
    void systemWallTimeIsNearTheSystemClock() {
        long before = System.currentTimeMillis();
        long ns = LiveClock.systemWallTime().nowNs();
        long after = System.currentTimeMillis();

        assertThat(ns / 1_000_000).isBetween(before - 1, after + 1);
    }

    /** The production scheduler, on its own thread: events arrive, and cancel stops them. */
    @Test
    void executorSchedulerFiresOnItsThread() throws InterruptedException {
        List<TimeEventHandler> received = new CopyOnWriteArrayList<>();
        List<String> threads = new CopyOnWriteArrayList<>();
        try (ExecutorTimerScheduler executor = new ExecutorTimerScheduler("timer-test")) {
            LiveClock live = new LiveClock(handler -> {
                threads.add(Thread.currentThread().getName());
                received.add(handler);
            }, executor, 9);
            live.setTimerNs("tick", 2_000_000, 0, null, e -> { }, true, true);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (received.size() < 3 && System.nanoTime() < deadline) {
                Thread.sleep(1);
            }
            live.cancelTimers();
        }

        assertThat(received).hasSizeGreaterThanOrEqualTo(3);
        assertThat(threads).containsOnly("timer-test");
        List<Long> times = received.stream().map(h -> h.event().tsEvent()).toList();
        for (int i = 1; i < 3; i++) {
            assertThat(times.get(i) - times.get(i - 1)).isEqualTo(2_000_000);
        }
    }
}
