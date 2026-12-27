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

import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.From;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Timer and clock properties. {@link #advanceOperations} and {@link #batchingIsConsistent} are
 * upstream's {@code prop_timer_advance_operations} and {@code
 * prop_timer_advance_batching_is_consistent}; the others are this port's (clock.md).
 */
class ClockPropertiesTest {

    /** An operation on a timer: advance by {@code delta}, or cancel when {@code delta < 0}. */
    @Provide
    Arbitrary<Long> operations() {
        return Arbitraries.frequencyOf(
                net.jqwik.api.Tuple.of(9, Arbitraries.longs().between(0, 1_000)),
                net.jqwik.api.Tuple.of(1, Arbitraries.just(-1L)));
    }

    /** Upstream's {@code expected_event_times}: the model a timer must follow. */
    private static final class Model {
        long next;
        boolean expired;

        List<Long> advance(long toTime, long interval, @Nullable Long stop) {
            List<Long> events = new ArrayList<>();
            while (!expired && next <= toTime) {
                if (stop != null && next > stop) {
                    expired = true;
                    break;
                }
                long eventTime = next;
                events.add(eventTime);
                next = eventTime + interval;
                if (stop != null && eventTime == stop) {
                    expired = true;
                    break;
                }
            }
            return events;
        }
    }

    private static List<Long> times(List<TimeEvent> events) {
        return events.stream().map(TimeEvent::tsEvent).toList();
    }

    @Property(tries = 500)
    void advanceOperations(@ForAll @LongRange(min = 1, max = 1_000) long interval,
            @ForAll @LongRange(min = 0, max = 1_000_000) long start,
            @ForAll @LongRange(min = 1, max = 20_000) long stopOffset, @ForAll boolean bounded,
            @ForAll boolean fireImmediately,
            @ForAll @Size(min = 5, max = 75) List<@From("operations") Long> operations) {
        Long stop = bounded ? start + stopOffset : null;
        TestTimer timer = new TestTimer("PROP_TEST_TIMER", interval, start, stop, fireImmediately,
                new EventIds(1));
        Model model = new Model();
        model.next = fireImmediately ? start : start + interval;
        long now = start;
        for (long operation : operations) {
            if (operation < 0) {
                timer.cancel();
                model.expired = true;
            } else {
                now += operation;
                List<TimeEvent> actual = timer.advance(now);
                assertThat(times(actual)).isEqualTo(model.advance(now, interval, stop));
                assertThat(actual).allSatisfy(e -> {
                    assertThat(e.name()).isEqualTo("PROP_TEST_TIMER");
                    assertThat(e.tsInit()).isEqualTo(e.tsEvent());
                });
            }
            assertThat(timer.isExpired()).isEqualTo(model.expired);
            assertThat(timer.nextTimeNs()).isEqualTo(model.next);
        }
        if (!model.expired && stop != null) {
            long to = stop + interval;
            assertThat(times(timer.advance(to))).isEqualTo(model.advance(to, interval, stop));
            assertThat(model.expired).isTrue();
            assertThat(timer.isExpired()).isTrue();
            assertThat(timer.nextTimeNs()).isEqualTo(model.next);
        }
    }

    @Property(tries = 500)
    void batchingIsConsistent(@ForAll @LongRange(min = 1, max = 1_000) long interval,
            @ForAll @LongRange(min = 0, max = 1_000_000) long start,
            @ForAll boolean fireImmediately, @ForAll @IntRange(min = 1, max = 20) int count) {
        TestTimer batched = new TestTimer("CONSISTENCY_TEST", interval, start, null,
                fireImmediately, new EventIds(1));
        TestTimer stepped = new TestTimer("CONSISTENCY_TEST", interval, start, null,
                fireImmediately, new EventIds(1));
        long first = fireImmediately ? start : start + interval;
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            expected.add(first + interval * i);
        }

        List<TimeEvent> batchedEvents = batched.advance(expected.getLast());
        List<TimeEvent> steppedEvents = new ArrayList<>();
        expected.forEach(t -> steppedEvents.addAll(stepped.advance(t)));

        assertThat(times(batchedEvents)).isEqualTo(expected);
        assertThat(steppedEvents).isEqualTo(batchedEvents);
        assertThat(stepped.nextTimeNs()).isEqualTo(batched.nextTimeNs());
        assertThat(stepped.isExpired()).isEqualTo(batched.isExpired());
    }

    /** Upstream's {@code prop_timer_terminal_time_does_not_require_following_time}. */
    @Property(tries = 500)
    void terminalTimeNeedsNoFollowingTime(
            @ForAll @LongRange(min = 1, max = 1_000_000_000) long interval,
            @ForAll @LongRange(min = 0, max = 999_999_999) long headroomSeed,
            @ForAll boolean fireImmediately, @ForAll boolean bounded) {
        long headroom = headroomSeed % interval;
        long eventTime = Long.MAX_VALUE - headroom;
        long start = fireImmediately ? eventTime : eventTime - interval;
        TestTimer timer = new TestTimer("TERMINAL_STOP_TEST", interval, start,
                bounded ? Long.MAX_VALUE : null, fireImmediately, new EventIds(1));

        List<TimeEvent> events = timer.advance(Long.MAX_VALUE);

        assertThat(times(events)).containsExactly(eventTime);
        assertThat(events.getFirst().tsInit()).isEqualTo(eventTime);
        assertThat(timer.isExpired()).isTrue();
        assertThat(timer.nextTimeNs()).isEqualTo(eventTime);
    }

    /** After a timer is cancelled or replaced, nothing more fires under its old interval. */
    @Property(tries = 500)
    void cancelOrReplaceStopsTheOldTimer(@ForAll @LongRange(min = 1, max = 500) long interval,
            @ForAll @LongRange(min = 1, max = 500) long newInterval,
            @ForAll @LongRange(min = 0, max = 5_000) long switchAt, @ForAll boolean replace) {
        TestClock clock = new TestClock(11);
        clock.registerDefaultHandler(e -> { });
        clock.setTimerNs("t", interval);
        List<TimeEvent> before = clock.advanceTime(switchAt, true);
        assertThat(times(before)).allSatisfy(t -> assertThat(t % interval).isZero());

        if (replace) {
            clock.setTimerNs("t", newInterval);
        } else {
            clock.cancelTimer("t");
        }
        List<TimeEvent> after = clock.advanceTime(switchAt + 5_000, true);

        if (replace) {
            assertThat(times(after)).allSatisfy(
                    t -> assertThat((t - switchAt) % newInterval).isZero());
            assertThat(after).hasSize((int) (5_000 / newInterval));
        } else {
            assertThat(after).isEmpty();
        }
    }

    /** The same seed and calls give identical events, event IDs included. */
    @Property(tries = 200)
    void sameSeedSameEvents(@ForAll long seed,
            @ForAll @Size(min = 1, max = 10) List<@LongRange(min = 1, max = 300) Long>
                    intervals) {
        assertThat(run(seed, intervals)).isEqualTo(run(seed, intervals));
    }

    private static List<TimeEvent> run(long seed, List<Long> intervals) {
        TestClock clock = new TestClock(seed);
        clock.registerDefaultHandler(e -> { });
        for (int i = 0; i < intervals.size(); i++) {
            clock.setTimerNs("t" + i, intervals.get(i));
        }
        List<TimeEvent> events = new ArrayList<>(clock.advanceTime(500, true));
        events.addAll(clock.advanceTime(1_000, true));
        return events;
    }
}
