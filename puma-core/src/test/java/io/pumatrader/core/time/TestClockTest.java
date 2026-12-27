// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/clock/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UnixNanos;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Upstream's {@code clock/tests.rs}, against {@link TestClock}. Skipped: the zoned and deadline
 * schedule tests (phase 8), the {@code ClockApi} tests (a {@code RefCell} wrapper with no Java
 * equivalent) and the Python callback test (step 8). See {@code docs/specs/clock.md}.
 */
class TestClockTest {

    private TestClock clock;

    /** Upstream's {@code test_clock} fixture: a clock with a default handler. */
    @BeforeEach
    void setUp() {
        clock = new TestClock(42);
        clock.registerDefaultHandler(event -> { });
    }

    private static List<Long> times(List<TimeEvent> events) {
        return events.stream().map(TimeEvent::tsEvent).toList();
    }

    private static List<String> names(List<TimeEvent> events) {
        return events.stream().map(TimeEvent::name).toList();
    }

    private static void runAll(List<TimeEventHandler> handlers) {
        handlers.forEach(TimeEventHandler::run);
    }

    @Test
    void timeMonotonicity() {
        long initial = clock.timestampNs();
        clock.advanceTime(initial + 1000, true);
        assertThat(clock.timestampNs()).isGreaterThan(initial);
    }

    @Test
    void advanceBackwardsThrows() {
        clock.setTime(100);
        assertThatThrownBy(() -> clock.advanceTime(99, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Invariant: time must be non-decreasing, `to_time_ns` 99"
                        + " < `from_time_ns` 100");
    }

    @Test
    void timerRegistration() {
        clock.setTimeAlertNs("test_timer", clock.timestampNs() + 1000);

        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.timerNames()).containsExactly("test_timer");
    }

    @Test
    void timerExpiration() {
        long alertTime = clock.timestampNs() + 1000;
        clock.setTimeAlertNs("test_timer", alertTime);

        List<TimeEvent> events = clock.advanceTime(alertTime, true);

        assertThat(names(events)).containsExactly("test_timer");
    }

    @Test
    void timerCancellation() {
        clock.setTimeAlertNs("test_timer", clock.timestampNs() + 1000);
        assertThat(clock.timerCount()).isEqualTo(1);

        clock.cancelTimer("test_timer");

        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void nextEventTimeNs() {
        assertThat(clock.nextEventTimeNs()).isEmpty();
        clock.setTimeAlertNs("later", 21);
        clock.setTimeAlertNs("earlier", 11);
        assertThat(clock.nextEventTimeNs()).hasValue(11);
        assertThat(clock.timestampNs()).isZero();

        List<TimeEvent> events = clock.advanceTime(11, false);

        assertThat(events).hasSize(1);
        assertThat(events.getFirst().name()).isEqualTo("earlier");
        assertThat(events.getFirst().tsEvent()).isEqualTo(11);
        assertThat(events.getFirst().tsInit()).isEqualTo(11);
        assertThat(clock.nextEventTimeNs()).hasValue(21);
        assertThat(clock.timestampNs()).isZero();
        clock.cancelTimers();
        assertThat(clock.nextEventTimeNs()).isEmpty();
    }

    @Test
    void timeAdvancement() {
        long start = clock.timestampNs();
        clock.setTimerNs("test_timer", 1000, start, null);

        List<TimeEvent> events = clock.advanceTime(start + 2500, true);

        assertThat(times(events)).containsExactly(start + 1000, start + 2000);
    }

    @Test
    void defaultAndCustomCallbacks() {
        TestClock fresh = new TestClock(1);
        AtomicInteger defaultCalls = new AtomicInteger();
        AtomicInteger customCalls = new AtomicInteger();
        fresh.registerDefaultHandler(event -> defaultCalls.incrementAndGet());
        fresh.setTimeAlertNs("default_timer", fresh.timestampNs() + 1000);
        fresh.setTimeAlertNs("custom_timer", fresh.timestampNs() + 1000,
                event -> customCalls.incrementAndGet());

        runAll(fresh.matchHandlers(fresh.advanceTime(fresh.timestampNs() + 1000, true)));

        assertThat(defaultCalls).hasValue(1);
        assertThat(customCalls).hasValue(1);
    }

    /** Upstream's {@code test_timer_with_rust_local_callback}: a callback with local state. */
    @Test
    void timerWithLocalCallback() {
        TestClock fresh = new TestClock(1);
        int[] calls = {0};
        fresh.setTimeAlertNs("local_timer", fresh.timestampNs() + 1000, event -> calls[0]++);

        runAll(fresh.matchHandlers(fresh.advanceTime(fresh.timestampNs() + 1000, true)));

        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    void multipleTimers() {
        long start = clock.timestampNs();
        clock.setTimerNs("timer1", 1000, start, null);
        clock.setTimerNs("timer2", 2000, start, null);

        List<TimeEvent> events = clock.advanceTime(start + 2000, true);

        assertThat(names(events)).containsExactly("timer1", "timer1", "timer2");
    }

    @Test
    void allowPastTrue() {
        clock.setTime(2000);
        long now = clock.timestampNs();

        clock.setTimeAlertNs("past_timer", now - 1000, null, true);

        assertThat(clock.timerNames()).containsExactly("past_timer");
        assertThat(clock.nextTimeNs("past_timer").orElseThrow()).isGreaterThanOrEqualTo(now);
    }

    @Test
    void allowPastFalse() {
        clock.setTime(2000);

        assertThatThrownBy(() -> clock.setTimeAlertNs("past_timer", 1000, null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Timer 'past_timer' alert time 1970-01-01T00:00:00.000001+00:00 was in"
                        + " the past (current time is 2000)");
        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
    }

    @Test
    void invalidStopTimeValidation() {
        clock.setTime(2000);

        assertThatThrownBy(() -> clock.setTimerNs("invalid_timer", 100, 3000, 2500L))
                .hasMessage("Timer 'invalid_timer' stop time 1970-01-01T00:00:00.000002500+00:00"
                        + " must be after start time 1970-01-01T00:00:00.000003+00:00");
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void fireImmediatelyTrue() {
        long start = clock.timestampNs();
        clock.setTimerNs("fire_immediately_timer", 1000, start, null, null, true, true);

        List<TimeEvent> events = clock.advanceTime(start + 2500, true);

        assertThat(times(events)).containsExactly(start, start + 1000, start + 2000);
    }

    @Test
    void fireImmediatelyFalse() {
        long start = clock.timestampNs();
        clock.setTimerNs("normal_timer", 1000, start, null, null, true, false);

        List<TimeEvent> events = clock.advanceTime(start + 2500, true);

        assertThat(times(events)).containsExactly(start + 1000, start + 2000);
    }

    @Test
    void fireImmediatelyDefaultIsFalse() {
        long start = clock.timestampNs();
        clock.setTimerNs("default_timer", 1000, start, null);

        assertThat(times(clock.advanceTime(start + 1500, true))).containsExactly(start + 1000);
    }

    @Test
    void fireImmediatelyWithZeroStartTime() {
        clock.setTime(5000);
        clock.setTimerNs("zero_start_timer", 1000, 0, null, null, true, true);

        assertThat(times(clock.advanceTime(7000, true))).containsExactly(5000L, 6000L, 7000L);
    }

    @Test
    void multipleTimersDifferentFireImmediatelySettings() {
        long start = clock.timestampNs();
        clock.setTimerNs("immediate_timer", 1000, start, null, null, true, true);
        clock.setTimerNs("normal_timer", 1000, start, null, null, true, false);

        List<TimeEvent> events = clock.advanceTime(start + 1500, true);

        assertThat(times(events)).containsExactly(start, start + 1000, start + 1000);
        assertThat(names(events))
                .containsExactly("immediate_timer", "immediate_timer", "normal_timer");
    }

    @Test
    void timerNameCollisionOverwrites() {
        long start = clock.timestampNs();
        clock.setTimerNs("collision_timer", 1000, start, null);
        clock.setTimerNs("collision_timer", 2000, start, null);

        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.nextTimeNs("collision_timer")).hasValue(start + 2000);
    }

    @Test
    void timerZeroIntervalError() {
        assertThatThrownBy(() -> clock.setTimerNs("zero_interval", 0, clock.timestampNs(), null))
                .hasMessage("invalid long for 'interval_ns' not positive, was 0");
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void timerEmptyNameError() {
        assertThatThrownBy(() -> clock.setTimerNs("", 1000, clock.timestampNs(), null))
                .hasMessage("invalid string for 'name', was empty");
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void timerExists() {
        assertThat(clock.timerExists("exists_timer")).isFalse();
        clock.setTimeAlertNs("exists_timer", clock.timestampNs() + 1000);
        assertThat(clock.timerExists("exists_timer")).isTrue();
    }

    @Test
    void timerExistsConsistentWithNamesAndCountAfterExpiry() {
        long start = clock.timestampNs();
        clock.setTimerNs("expiring_timer", 1000, start, start + 2500);
        assertThat(clock.timerExists("expiring_timer")).isTrue();
        assertThat(clock.timerCount()).isEqualTo(1);

        clock.advanceTime(start + 10_000, true);

        assertThat(clock.timerExists("expiring_timer")).isFalse();
        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
    }

    @Test
    void timerRejectsPastStopTimeWhenNotAllowed() {
        clock.setTime(10_000);

        assertThatThrownBy(() -> clock.setTimerNs("past_stop", 10_000, 9_500, 9_900L, null,
                false, false))
                .hasMessageContaining("stop time").hasMessageContaining("in the past");
    }

    @Test
    void timerAcceptsFutureStopTime() {
        long now = clock.timestampNs();
        assertThatCode(() -> clock.setTimerNs("future_stop", 1000, now, now + 10_000, null,
                false, false)).doesNotThrowAnyException();
    }

    @Test
    void timerFireImmediatelyAtExactStopTime() {
        long start = clock.timestampNs();
        long stop = start + 1000;
        clock.setTimerNs("exact_stop", 1000, start, stop, null, true, true);

        assertThat(times(clock.advanceTime(stop, true))).containsExactly(start, stop);
    }

    @Test
    void timerAdvanceToExactNextTime() {
        clock.setTimerNs("exact_advance", 1000, clock.timestampNs(), null, null, true, false);
        long next = clock.nextTimeNs("exact_advance").orElseThrow();

        assertThat(times(clock.advanceTime(next, true))).containsExactly(next);
    }

    @Test
    void allowPastBarAggregationUseCase() {
        clock.setTime(100_500);

        clock.setTimerNs("bar_timer", 1000, 100_000, null, null, false, false);

        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.nextTimeNs("bar_timer")).hasValue(101_000);
    }

    @Test
    void allowPastFalseRejectsWhenNextEventInPast() {
        clock.setTime(102_000);

        assertThatThrownBy(() -> clock.setTimerNs("past_event_timer", 1000, 100_000, null, null,
                false, false))
                .hasMessage("Timer 'past_event_timer' next event time"
                        + " 1970-01-01T00:00:00.000101+00:00 would be in the past (current time"
                        + " is 102000)");
    }

    @Test
    void allowPastFalseWithFireImmediatelyTrue() {
        clock.setTime(100_500);

        assertThatThrownBy(() -> clock.setTimerNs("immediate_past_timer", 1000, 100_000, null,
                null, false, true))
                .hasMessageContaining("would be in the past");
    }

    @Test
    void cancelTimerDuringExecution() {
        long start = clock.timestampNs();
        clock.setTimerNs("cancel_test", 1000, start, null);
        assertThat(clock.timerCount()).isEqualTo(1);

        clock.cancelTimer("cancel_test");

        assertThat(clock.timerCount()).isZero();
        assertThat(clock.advanceTime(start + 2000, true)).isEmpty();
    }

    @Test
    void cancelledTimerQueueEntryIsSkipped() {
        long start = clock.timestampNs();
        clock.setTimeAlertNs("cancelled", start + 1000);
        clock.setTimeAlertNs("active", start + 2000);
        clock.cancelTimer("cancelled");
        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.queueSize()).isEqualTo(2);

        assertThat(clock.advanceTime(start + 1000, true)).isEmpty();
        assertThat(clock.timerNames()).containsExactly("active");
        assertThat(names(clock.advanceTime(start + 2000, true))).containsExactly("active");
    }

    @Test
    void timerQueueCompactsStaleEntries() {
        long start = clock.timestampNs();
        clock.setTimeAlertNs("active", start + 1000);
        clock.setTimeAlertNs("cancelled-1", start + 2000);
        clock.setTimeAlertNs("cancelled-2", start + 3000);

        clock.cancelTimer("cancelled-1");
        assertThat(clock.queueSize()).isEqualTo(3);
        clock.cancelTimer("cancelled-2");

        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.queueSize()).isEqualTo(1);
    }

    @Test
    void cancelAllTimers() {
        clock.setTimerNs("timer1", 1000);
        clock.setTimerNs("timer2", 1500);
        clock.setTimerNs("timer3", 2000);
        assertThat(clock.timerCount()).isEqualTo(3);

        clock.cancelTimers();

        assertThat(clock.timerCount()).isZero();
        assertThat(clock.advanceTime(5000, true)).isEmpty();
    }

    @Test
    void clockResetClearsTimers() {
        clock.setTimerNs("reset_test", 1000);
        assertThat(clock.timerCount()).isEqualTo(1);

        clock.reset();

        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timestampNs()).isZero();
    }

    @Test
    void cancelDefaultHandlerClearsDefault() {
        clock.cancelDefaultHandler();

        assertThatThrownBy(() -> clock.setTimeAlertNs("alert", clock.timestampNs() + 1000))
                .hasMessage("No callbacks provided");
    }

    @Test
    void cancelDefaultHandlerIsIdempotentOnEmptyRegistry() {
        TestClock fresh = new TestClock(1);
        assertThatCode(() -> {
            fresh.cancelDefaultHandler();
            fresh.cancelDefaultHandler();
        }).doesNotThrowAnyException();
    }

    @Test
    void cancelCallbacksClearsNamed() {
        long alertTime = clock.timestampNs() + 1000;
        clock.setTimeAlertNs("named_alert", alertTime, event -> { });
        clock.cancelTimer("named_alert");
        clock.cancelDefaultHandler();
        clock.cancelCallbacks();

        assertThatThrownBy(() -> clock.setTimeAlertNs("named_alert", alertTime))
                .hasMessage("No callbacks provided");
    }

    @Test
    void failedSetTimeAlertPreservesExistingTimer() {
        TestClock fresh = new TestClock(1);
        long alertTime = fresh.timestampNs() + 1000;
        fresh.setTimeAlertNs("alert", alertTime, event -> { });
        assertThat(fresh.nextTimeNs("alert")).hasValue(alertTime);
        fresh.cancelCallbacks();

        assertThatThrownBy(() -> fresh.setTimeAlertNs("alert", alertTime + 1000))
                .hasMessage("No callbacks provided");
        assertThat(fresh.timerCount()).isEqualTo(1);
        assertThat(fresh.nextTimeNs("alert")).hasValue(alertTime);
    }

    @Test
    void cancelDefaultHandlerPreservesNamedCallbacks() {
        long alertTime = clock.timestampNs() + 1000;
        clock.setTimeAlertNs("alert", alertTime, event -> { });
        clock.cancelTimer("alert");
        clock.cancelDefaultHandler();

        assertThatCode(() -> clock.setTimeAlertNs("alert", alertTime))
                .doesNotThrowAnyException();
    }

    @Test
    void cancelCallbacksPreservesDefaultHandler() {
        clock.cancelCallbacks();

        assertThatCode(() -> clock.setTimeAlertNs("alert", clock.timestampNs() + 1000))
                .doesNotThrowAnyException();
    }

    /** Upstream's {@code test_set_time_alert_default_impl}: the {@link Instant} overload. */
    @Test
    void setTimeAlertAtInstant() {
        Instant alertTime = clock.utcNow().plusSeconds(1);

        clock.setTimeAlert("alert_test", alertTime, null, true);

        assertThat(clock.timerNames()).containsExactly("alert_test");
        assertThat(clock.nextTimeNs("alert_test")).hasValue(UnixNanos.NANOS_PER_SECOND);
    }

    @Test
    void setTimerWithDuration() {
        Instant start = clock.utcNow().plusSeconds(1);
        long startNs = UnixNanos.NANOS_PER_SECOND;
        long intervalNs = 500 * UnixNanos.NANOS_PER_MILLI;

        clock.setTimer("timer_test", Duration.ofMillis(500), start, null, null, true, false);

        assertThat(clock.timerNames()).containsExactly("timer_test");
        assertThat(times(clock.advanceTime(startNs + intervalNs * 3, true))).containsExactly(
                startNs + intervalNs, startNs + intervalNs * 2, startNs + intervalNs * 3);
    }

    @Test
    void setTimerWithStopTimeInstant() {
        Instant now = clock.utcNow();
        long startNs = UnixNanos.NANOS_PER_SECOND;
        long stopNs = 3 * UnixNanos.NANOS_PER_SECOND;

        clock.setTimer("timer_with_stop", Duration.ofSeconds(1), now.plusSeconds(1),
                now.plusSeconds(3), null, true, false);

        assertThat(times(clock.advanceTime(stopNs + 1000, true)))
                .containsExactly(startNs + UnixNanos.NANOS_PER_SECOND, stopNs);
    }

    @Test
    void setTimerFireImmediatelyWithInstant() {
        long startNs = UnixNanos.NANOS_PER_SECOND;
        long intervalNs = 500 * UnixNanos.NANOS_PER_MILLI;

        clock.setTimer("immediate_timer", Duration.ofMillis(500), clock.utcNow().plusSeconds(1),
                null, null, true, true);

        assertThat(times(clock.advanceTime(startNs + intervalNs, true)))
                .containsExactly(startNs, startNs + intervalNs);
    }

    @Test
    void setTimeAlertWhenAlertTimeEqualsCurrentTime() {
        long now = clock.timestampNs();
        clock.setTimeAlertNs("alert_at_current_time", now);
        assertThat(clock.timerCount()).isEqualTo(1);

        List<TimeEvent> events = clock.advanceTime(now, true);

        assertThat(names(events)).containsExactly("alert_at_current_time");
        assertThat(times(events)).containsExactly(now);
    }

    @Test
    void cancelAndRescheduleSameName() {
        long start = clock.timestampNs();
        clock.setTimeAlertNs("timer", start + 1000);
        clock.cancelTimer("timer");
        assertThat(clock.timerCount()).isZero();
        clock.setTimeAlertNs("timer", start + 2000);
        assertThat(clock.timerCount()).isEqualTo(1);

        assertThat(clock.advanceTime(start + 1500, true)).isEmpty();
        assertThat(times(clock.advanceTime(start + 2000, true))).containsExactly(start + 2000);
    }

    @Test
    void multipleTimersSameTimestampAllFire() {
        long fireTime = clock.timestampNs() + 1000;
        for (int i = 0; i < 5; i++) {
            clock.setTimeAlertNs("timer_" + i, fireTime);
        }
        assertThat(clock.timerCount()).isEqualTo(5);

        List<TimeEvent> events = clock.advanceTime(fireTime, true);

        assertThat(times(events)).hasSize(5).containsOnly(fireTime);
    }

    @Test
    void eventsOrderedByTimestampAfterAdvance() {
        long start = clock.timestampNs();
        clock.setTimeAlertNs("third", start + 300);
        clock.setTimeAlertNs("first", start + 100);
        clock.setTimeAlertNs("second", start + 200);

        assertThat(names(clock.advanceTime(start + 400, true)))
                .containsExactly("first", "second", "third");
    }

    @Test
    void largeIntervalDoesNotOverflow() {
        long start = clock.timestampNs();
        long interval = 365 * UnixNanos.NANOS_PER_DAY;
        clock.setTimerNs("large_interval", interval, start, null);

        assertThat(times(clock.advanceTime(start + interval, true))).containsExactly(
                start + interval);
    }

    @Test
    void nearZeroIntervalFiresCorrectly() {
        long start = clock.timestampNs();
        clock.setTimerNs("tiny", 1, start, null);

        List<Long> times = times(clock.advanceTime(start + 10, true));

        assertThat(times).hasSize(10).isSorted();
    }

    @Test
    void repeatedAdvanceToSameTimeNoDoubleFire() {
        long fireTime = clock.timestampNs() + 1000;
        clock.setTimeAlertNs("once", fireTime);

        assertThat(clock.advanceTime(fireTime, true)).hasSize(1);
        assertThat(clock.advanceTime(fireTime, true)).isEmpty();
    }

    @Test
    void advanceWithNoTimers() {
        long start = clock.timestampNs();

        assertThat(clock.advanceTime(start + 1000, true)).isEmpty();
        assertThat(clock.timestampNs()).isEqualTo(start + 1000);
    }

    @Test
    void setTimeAlertRejectsUnconvertibleInstant() {
        assertThatThrownBy(() -> clock.setTimeAlert("pre_epoch_alert",
                Instant.ofEpochSecond(0, -1), null, true))
                .hasMessage("DateTime timestamp cannot be negative: -1");
        assertThatThrownBy(() -> clock.setTimeAlert("out_of_range_alert", Instant.MAX, null,
                true))
                .hasMessageContaining("out of range");
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void setTimerRejectsUnconvertibleInstant() {
        Instant preEpoch = Instant.ofEpochSecond(0, -1);
        Instant validStart = clock.utcNow().plusSeconds(1);

        assertThatThrownBy(() -> clock.setTimer("pre_epoch_start", Duration.ofSeconds(1),
                preEpoch, null, null, true, false)).hasMessageContaining("cannot be negative");
        assertThatThrownBy(() -> clock.setTimer("pre_epoch_stop", Duration.ofSeconds(1),
                validStart, preEpoch, null, true, false))
                .hasMessageContaining("cannot be negative");
        assertThat(clock.timerCount()).isZero();
    }

    /** Upstream's limit is {@code u64} nanoseconds; timestamps here are signed, so {@code i64}. */
    @Test
    void setTimerRejectsIntervalExceedingI64Nanos() {
        Duration interval = Duration.ofSeconds(Long.MAX_VALUE / UnixNanos.NANOS_PER_SECOND + 1);

        assertThatThrownBy(() -> clock.setTimer("overflow", interval, null, null, null, true,
                false)).hasMessage("Interval exceeds i64 nanoseconds");
        assertThat(clock.timerCount()).isZero();
    }

    @Test
    void setTimerRejectsUnrepresentableFirstEventWithoutReplacingTimer() {
        clock.setTime(1);
        clock.setTimerNs("overflow", 1);

        assertThatThrownBy(() -> clock.setTimerNs("overflow", Long.MAX_VALUE))
                .hasMessage("Timer 'overflow' first event time exceeds UnixNanos range");
        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.nextTimeNs("overflow")).hasValue(2);
    }

    /** Upstream's {@code test_clock_reset_revokes_queued_named_callbacks_only}. */
    @Test
    void resetRevokesQueuedNamedCallbacksOnly() {
        TestClock fresh = new TestClock(1);
        AtomicInteger defaultCalls = new AtomicInteger();
        AtomicInteger namedCalls = new AtomicInteger();
        fresh.registerDefaultHandler(event -> defaultCalls.incrementAndGet());
        fresh.setTimeAlertNs("default", 1);
        fresh.setTimeAlertNs("named", 1, event -> namedCalls.incrementAndGet());
        List<TimeEventHandler> handlers = fresh.matchHandlers(fresh.advanceTime(1, true));
        assertThat(handlers).hasSize(2);

        fresh.reset();
        runAll(handlers);

        assertThat(defaultCalls).hasValue(1);
        assertThat(namedCalls).hasValue(0);
        assertThat(fresh.timestampNs()).isZero();
        assertThat(fresh.timerCount()).isZero();
        fresh.setTimeAlertNs("after-reset", 1);
        List<TimeEventHandler> after = fresh.matchHandlers(fresh.advanceTime(1, true));
        assertThat(after).hasSize(1);
        runAll(after);
        assertThat(defaultCalls).hasValue(2);
        assertThat(namedCalls).hasValue(0);
    }

    @Test
    void matchHandlersWithoutCallbackThrows() {
        TestClock fresh = new TestClock(1);
        fresh.registerDefaultHandler(event -> { });
        fresh.setTimeAlertNs("alert", 5);
        List<TimeEvent> events = fresh.advanceTime(5, true);
        fresh.cancelDefaultHandler();

        assertThatThrownBy(() -> fresh.matchHandlers(events))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Event 'alert' should have associated handler");
    }

    @Test
    void timestampUnits() {
        clock.setTime(1_234_567_891L);

        assertThat(clock.timestampUs()).isEqualTo(1_234_567);
        assertThat(clock.timestampMs()).isEqualTo(1_234);
        assertThat(clock.timestamp()).isEqualTo(1.234567891);
        assertThat(clock.utcNow()).isEqualTo(Instant.ofEpochSecond(1, 234_567_891));
    }

    /** The same seed and calls give the same events, IDs included (determinism rules). */
    @Test
    void sameSeedGivesSameEventIds() {
        List<TimeEvent> first = scriptedRun(7);
        List<TimeEvent> second = scriptedRun(7);
        List<TimeEvent> other = scriptedRun(8);

        assertThat(first).isEqualTo(second).hasSize(4);
        assertThat(other).hasSize(4).isNotEqualTo(first);
        assertThat(first.stream().map(TimeEvent::eventId).distinct()).hasSize(4);
    }

    private static List<TimeEvent> scriptedRun(long seed) {
        TestClock c = new TestClock(seed);
        c.registerDefaultHandler(event -> { });
        c.setTimerNs("a", 10);
        c.setTimeAlertNs("b", 15);
        c.setTimerNs("a", 10);
        return c.advanceTime(30, true);
    }

    @Test
    void nextTimeNsOfUnknownTimerIsEmpty() {
        assertThat(clock.nextTimeNs("missing")).isEqualTo(OptionalLong.empty());
        assertThatCode(() -> clock.cancelTimer("missing")).doesNotThrowAnyException();
    }
}
