// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/timer.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UUID4;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's {@code timer.rs} tests. Skipped: the calendar test (phase 8), the two Python
 * callback tests (step 8), and the bus tap test, which waits for the message bus (step 4).
 */
class TestTimerTest {

    private static final EventIds IDS = new EventIds(1);

    private static TestTimer timer(long interval, long start, Long stop, boolean immediately) {
        return new TestTimer("TEST_TIMER", interval, start, stop, immediately, IDS);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 1", "25, 25"})
    void createValidInterval(long intervalNs, long expected) {
        assertThat(Timers.validInterval(intervalNs)).isEqualTo(expected);
    }

    /**
     * Upstream also checks the occurrence index, which only deadline schedules use (phase 8).
     * Its {@code u64::MAX - 5} case is {@code Long.MAX_VALUE - 5} here.
     */
    @ParameterizedTest
    @CsvSource({"100, 100, 110", "100, 135, 140", "100, 140, 150",
        "9223372036854775802, 9223372036854775802, -1"})
    void fixedNextTimeAfter(long start, long time, long expected) {
        assertThat(Timers.nextTimeAfter(start, time, 10)).isEqualTo(expected);
    }

    @Test
    void advanceWithinNextTimeNs() {
        TestTimer timer = timer(5, 0, null, false);
        timer.advance(1);
        timer.advance(2);
        timer.advance(3);

        assertThat(timer.advance(4)).isEmpty();
        assertThat(timer.nextTimeNs()).isEqualTo(5);
        assertThat(timer.isExpired()).isFalse();
    }

    @Test
    void advanceUpToNextTimeNs() {
        TestTimer timer = timer(1, 0, null, false);

        assertThat(timer.advance(1)).hasSize(1);
        assertThat(timer.isExpired()).isFalse();
    }

    @Test
    void advanceUpToNextTimeNsWithStopTime() {
        TestTimer timer = timer(1, 0, 2L, false);

        assertThat(timer.advance(2)).hasSize(2);
        assertThat(timer.isExpired()).isTrue();
    }

    @Test
    void advanceBeyondNextTimeNs() {
        TestTimer timer = timer(1, 0, 5L, false);

        assertThat(timer.advance(5)).hasSize(5);
        assertThat(timer.isExpired()).isTrue();
    }

    @Test
    void advanceBeyondStopTime() {
        TestTimer timer = timer(1, 0, 5L, false);

        assertThat(timer.advance(10)).hasSize(5);
        assertThat(timer.isExpired()).isTrue();
    }

    @Test
    void advanceExactBoundary() {
        TestTimer timer = timer(5, 0, null, false);

        assertThat(timer.advance(5)).as("one event at the 5 ns boundary").hasSize(1);
        assertThat(timer.advance(10)).as("one event at the 10 ns boundary").hasSize(1);
    }

    @Test
    void fireImmediatelyTrue() {
        TestTimer timer = timer(5, 10, null, true);
        assertThat(timer.nextTimeNs()).isEqualTo(10);

        List<TimeEvent> events = timer.advance(10);

        assertThat(events).extracting(TimeEvent::tsEvent).containsExactly(10L);
        assertThat(timer.nextTimeNs()).isEqualTo(15);
    }

    @Test
    void fireImmediatelyFalse() {
        TestTimer timer = timer(5, 10, null, false);
        assertThat(timer.nextTimeNs()).isEqualTo(15);
        assertThat(timer.advance(10)).isEmpty();

        assertThat(timer.advance(15)).extracting(TimeEvent::tsEvent).containsExactly(15L);
    }

    @Test
    void invalidTimerThrows() {
        assertThatThrownBy(() -> timer(0, 0, null, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TestTimer(" ", 1, 0, null, false, IDS))
                .hasMessage("invalid string for 'name', was all whitespace");
        assertThatThrownBy(() -> timer(10, Long.MAX_VALUE - 5, null, false))
                .hasMessage("first timer event should be within the UnixNanos range");
    }

    @Test
    void timeEventDisplay() {
        TimeEvent event = new TimeEvent("TEST_TIMER",
                UUID4.parse("2d89666b-1a1e-4a75-b193-4eb3b454c757"), 5, 6);

        assertThat(event).hasToString("TimeEvent(name=TEST_TIMER,"
                + " event_id=2d89666b-1a1e-4a75-b193-4eb3b454c757, ts_event=5, ts_init=6)");
    }

    private static TimeEvent event(String name, String id, long tsEvent, long tsInit) {
        return new TimeEvent(name, UUID4.parse(id), tsEvent, tsInit);
    }

    @Test
    void timeEventHandlerOrderingUsesTieBreakers() {
        TimeEventCallback callback = e -> { };
        TimeEventHandler laterName = new TimeEventHandler(event(
                "TIME_BAR_ESM4-2-MINUTE-ASK-INTERNAL", "00000000-0000-4000-8000-000000000003",
                100, 100), callback);
        TimeEventHandler earlierName = new TimeEventHandler(event("SPREAD_QUOTE_ESM4",
                "00000000-0000-4000-8000-000000000002", 100, 100), callback);
        TimeEventHandler laterInit = new TimeEventHandler(event("SPREAD_QUOTE_ESM4",
                "00000000-0000-4000-8000-000000000004", 100, 101), callback);
        TimeEventHandler laterId = new TimeEventHandler(event("SPREAD_QUOTE_ESM4",
                "00000000-0000-4000-8000-000000000005", 100, 100), callback);

        assertThat(earlierName).isLessThan(laterName).isLessThan(laterInit).isLessThan(laterId);
        assertThat(earlierName).isNotEqualTo(laterId);
    }

    /** Upstream's {@code test_scheduled_time_event_ordering_laws}, on {@link TimeEvent#ORDER}. */
    @Test
    void orderingLaws() {
        TimeEvent base = event("ALPHA", "00000000-0000-4000-8000-000000000001", 100, 10);
        List<TimeEvent> variants = List.of(base,
                new TimeEvent("BETA", base.eventId(), base.tsEvent(), base.tsInit()),
                event("ALPHA", "00000000-0000-4000-8000-000000000002", 100, 10),
                new TimeEvent(base.name(), base.eventId(), 101, base.tsInit()),
                new TimeEvent(base.name(), base.eventId(), base.tsEvent(), 11));
        for (TimeEvent a : variants) {
            for (TimeEvent b : variants) {
                int ab = TimeEvent.ORDER.compare(a, b);
                assertThat(a.equals(b)).isEqualTo(ab == 0);
                assertThat(Integer.signum(ab))
                        .isEqualTo(-Integer.signum(TimeEvent.ORDER.compare(b, a)));
            }
        }
    }

    /** Upstream's {@code test_scheduled_time_event_heap_ordering}: a min-queue pops in order. */
    @Test
    void queueOrdering() {
        List<TimeEvent> expected = List.of(
                event("ALPHA", "00000000-0000-4000-8000-000000000001", 100, 10),
                event("ALPHA", "00000000-0000-4000-8000-000000000002", 100, 10),
                event("ALPHA", "00000000-0000-4000-8000-000000000003", 100, 11),
                event("BETA", "00000000-0000-4000-8000-000000000004", 100, 10),
                event("ALPHA", "00000000-0000-4000-8000-000000000005", 101, 10));
        PriorityQueue<TimeEvent> queue = new PriorityQueue<>(TimeEvent.ORDER);
        Stream.of(4, 1, 3, 0, 2).forEach(i -> queue.add(expected.get(i)));

        List<TimeEvent> popped = new ArrayList<>();
        while (!queue.isEmpty()) {
            popped.add(queue.poll());
        }

        assertThat(popped).isEqualTo(expected);
    }
}
