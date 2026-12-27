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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's {@code live/timer.rs} tests of timer arithmetic, task retirement and expiry. The
 * tokio and DST runtime tests, the Rust-local owner-thread tests and the deadline schedule tests
 * are skipped; the senderless-start panic cannot happen, as a sender is required.
 */
class LiveTimerTest {

    private static final long START = 1_000_000_000_000L;

    private static @Nullable Long stop(String value) {
        return value.equals("-") ? null : Long.valueOf(value);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"unbounded, 100, -, true, false", "past_stop, 110, 100, false, false",
        "before_stop, 90, 100, true, false", "at_stop, 100, 100, true, true"})
    void stopBound(String name, long next, String stop, boolean shouldFire, boolean expires) {
        assertThat(LiveTimer.shouldFireScheduledTime(next, stop(stop))).isEqualTo(shouldFire);
        assertThat(LiveTimer.expiresAfterScheduledTime(next, stop(stop))).isEqualTo(expires);
    }

    /** The fixed-interval cases; the scheduled ones wait for deadline schedules (phase 8). */
    @ParameterizedTest(name = "{0}")
    @CsvSource({"fixed_stop_boundary, 100, 110, 100, false",
        "fixed_before_stop, 90, 110, 120, true"})
    void pastDueAdjustment(String name, long observedNext, long now, long stop, boolean expected) {
        assertThat(LiveTimer.shouldAdjustPastDueTime(observedNext, now, stop)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"past_due, 1234567, 2345678, -, 2345000", "future, 3456789, 2345678, -, 3456000",
        "stop_boundary, 1234567, 2345678, 1234567, 1234567"})
    void startTimeNormalization(String name, long observedNext, long now, String stop,
            long expected) {
        assertThat(LiveTimer.normalizeStartTimeNs(observedNext, now, stop(stop)))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"full, 12000000, 10000000, 2000000", "sub_millisecond, 10500000, 10000000, 500000",
        "past, 9000000, 10000000, 0"})
    void startDelay(String name, long next, long now, long expected) {
        assertThat(LiveTimer.timerStartDelay(next, now)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"200", "-1"})
    void taskRetirementPreventsALateFire(long following) {
        LiveTimer.TaskState state = new LiveTimer.TaskState(100);

        LiveTimer.Retirement retirement = state.retire();
        boolean reserved = state.reserveFire(following);

        assertThat(retirement).isEqualTo(new LiveTimer.Retirement(100, false));
        assertThat(reserved).isFalse();
        assertThat(state.nextTimeNs()).isEqualTo(100);
    }

    @Test
    void taskRetirementPreservesAReservedFire() {
        LiveTimer.TaskState state = new LiveTimer.TaskState(100);

        boolean reserved = state.reserveFire(200);
        LiveTimer.Retirement retirement = state.retire();

        assertThat(reserved).isTrue();
        assertThat(retirement).isEqualTo(new LiveTimer.Retirement(200, false));
        assertThat(state.nextTimeNs()).isEqualTo(200);
    }

    @Test
    void taskRetirementPreservesExhaustion() {
        LiveTimer.TaskState state = new LiveTimer.TaskState(100);

        boolean reserved = state.reserveFire(Timers.NONE);
        LiveTimer.Retirement retirement = state.retire();

        assertThat(reserved).isTrue();
        assertThat(retirement).isEqualTo(new LiveTimer.Retirement(100, true));
        assertThat(state.nextTimeNs()).isEqualTo(100);
    }

    private static LiveTimer timer(ManualScheduler scheduler, long interval, long start,
            @Nullable Long stop, boolean immediately) {
        return new LiveTimer("TEST_TIMER", interval, start, stop, e -> { }, immediately,
                scheduler, scheduler, scheduler.time, new EventIds(1));
    }

    @ParameterizedTest
    @CsvSource({"true, 100", "false, 1100"})
    void fireImmediately(boolean fireImmediately, long expectedNext) {
        LiveTimer timer = timer(new ManualScheduler(START), 1000, 100, null, fireImmediately);

        assertThat(timer.fireImmediately()).isEqualTo(fireImmediately);
        assertThat(timer.nextTimeNs()).isEqualTo(expectedNext);
    }

    @Test
    void expiresAfterTerminalEvent() {
        ManualScheduler scheduler = new ManualScheduler(START);
        long now = scheduler.time.nowNs();
        LiveTimer timer = timer(scheduler, Long.MAX_VALUE, now, null, true);
        timer.start();
        long scheduled = timer.nextTimeNs();

        scheduler.advanceTo(START + 1_000);

        assertThat(scheduler.sentTimes()).containsExactly(scheduled);
        assertThat(timer.nextTimeNs()).isEqualTo(scheduled);
        assertThat(timer.isExpired()).isTrue();
        timer.start();
        scheduler.advanceTo(START + 2_000);
        assertThat(scheduler.sent).hasSize(1);
        assertThat(timer.nextTimeNs()).isEqualTo(scheduled);
        assertThat(timer.isExpired()).isTrue();
    }

    /** Upstream's {@code test_live_timer_start_while_active_restarts_and_keeps_dispatching}. */
    @Test
    void startWhileActiveRestartsAndKeepsDispatching() {
        ManualScheduler scheduler = new ManualScheduler(START);
        int[] calls = {0};
        LiveTimer timer = new LiveTimer("DOUBLE_START_TIMER", 1_000_000, START, null,
                e -> calls[0]++, true, scheduler, scheduler, scheduler.time, new EventIds(1));
        timer.start();
        scheduler.advanceTo(START);
        assertThat(scheduler.sent).hasSize(1);

        timer.start();
        scheduler.advanceTo(START + 1_000_000);
        timer.cancel();

        assertThat(scheduler.sentTimes()).containsExactly(START, START + 1_000_000);
        assertThat(scheduler.pendingCount()).isZero();
        scheduler.sent.forEach(TimeEventHandler::run);
        assertThat(calls[0]).isEqualTo(2);
    }

    /** Upstream's {@code test_live_timer_cancel_preserves_queued_direct_callback}. */
    @Test
    void cancelPreservesQueuedCallback() {
        ManualScheduler scheduler = new ManualScheduler(START);
        int[] calls = {0};
        LiveTimer timer = new LiveTimer("CANCEL_QUEUED_DIRECT", 1_000_000, START, null,
                e -> calls[0]++, true, scheduler, scheduler, scheduler.time, new EventIds(1));
        timer.start();
        scheduler.advanceTo(START);

        timer.cancel();
        scheduler.sent.getFirst().run();

        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    void repeatsAtTheIntervalAndSendsTheFireTime() {
        ManualScheduler scheduler = new ManualScheduler(START);
        LiveTimer timer = timer(scheduler, 1_000, START, null, false);
        timer.start();

        scheduler.advanceTo(START + 3_500);

        assertThat(scheduler.sentTimes()).containsExactly(START + 1_000, START + 2_000,
                START + 3_000);
        List<Long> inits = scheduler.sent.stream().map(h -> h.event().tsInit()).toList();
        assertThat(inits).allSatisfy(init -> assertThat(init).isGreaterThanOrEqualTo(START));
        assertThat(timer.nextTimeNs()).isEqualTo(START + 4_000);
        assertThat(timer.isExpired()).isFalse();
    }

    @Test
    void stopTimeIsInclusive() {
        ManualScheduler scheduler = new ManualScheduler(START);
        LiveTimer timer = timer(scheduler, 1_000, START, START + 2_000, false);
        timer.start();

        scheduler.advanceTo(START + 5_000);

        assertThat(scheduler.sentTimes()).containsExactly(START + 1_000, START + 2_000);
        assertThat(timer.isExpired()).isTrue();
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    void cancelStopsTheTask() {
        ManualScheduler scheduler = new ManualScheduler(START);
        LiveTimer timer = timer(scheduler, 1_000, START, null, false);
        timer.start();
        scheduler.advanceTo(START + 1_000);

        timer.cancel();
        scheduler.advanceTo(START + 5_000);

        assertThat(scheduler.sentTimes()).containsExactly(START + 1_000);
        assertThat(timer.isExpired()).isTrue();
    }

    /** A start after the first event time fires at once, from now floored to the microsecond. */
    @Test
    void pastDueStartFiresAtOnce() {
        ManualScheduler scheduler = new ManualScheduler(START + 5_500);
        LiveTimer timer = timer(scheduler, 1_000, START, null, false);
        timer.start();

        scheduler.advanceTo(START + 5_500);

        assertThat(scheduler.sentTimes()).containsExactly(START + 5_000);
        assertThat(timer.nextTimeNs()).isEqualTo(START + 6_000);
    }
}
