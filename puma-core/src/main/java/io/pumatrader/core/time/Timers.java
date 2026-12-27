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

import io.pumatrader.core.Check;
import io.pumatrader.core.UnixNanos;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Timer arithmetic and the validation both clocks share: {@code validate_and_prepare_time_alert},
 * {@code validate_and_prepare_timer}, {@code create_valid_interval} and the fixed interval's
 * {@code next_time_after} ({@code timer.rs}).
 */
final class Timers {

    /** No time: the overflow result of {@link #nextTimeAfter}. Timestamps are never negative. */
    static final long NONE = -1;

    private Timers() { }

    /** A validated timer request. */
    record Prepared(String name, long startTimeNs, @Nullable Long stopTimeNs,
            boolean fireImmediately) { }

    /** Upstream's {@code create_valid_interval}: a zero interval becomes 1. */
    static long validInterval(long intervalNs) {
        return Math.max(intervalNs, 1);
    }

    /**
     * The first multiple of the interval after {@code timeNs}, counted from the start ({@code
     * TimerInterval::Fixed::next_time_after}), or {@link #NONE} if it is past the timestamp range.
     */
    static long nextTimeAfter(long startTimeNs, long timeNs, long intervalNs) {
        long index = UnixNanos.saturatingDurationSince(timeNs, startTimeNs) / intervalNs + 1;
        long offset = intervalNs * index;
        if (Math.multiplyHigh(intervalNs, index) != 0 || offset < 0) {
            return NONE;
        }
        long next = startTimeNs + offset;
        return next < 0 ? NONE : next;
    }

    /**
     * Validates an alert, moving a past alert time to now when {@code allowPast}.
     *
     * @return the alert time to use
     * @throws IllegalArgumentException with upstream's message if it is refused
     */
    static long prepareTimeAlert(String name, long alertTimeNs, boolean allowPast, long nowNs) {
        Check.validStringUtf8(name, "name");
        if (alertTimeNs < nowNs) {
            if (!allowPast) {
                throw new IllegalArgumentException("Timer '" + name + "' alert time "
                        + UnixNanos.toRfc3339(alertTimeNs) + " was in the past (current time is "
                        + nowNs + ")");
            }
            return nowNs;
        }
        return alertTimeNs;
    }

    /**
     * Validates a repeating timer ({@code validate_and_prepare_timer}). A start time of 0 means
     * now.
     *
     * @throws IllegalArgumentException with upstream's message if it is refused
     */
    static Prepared prepareTimer(String name, long intervalNs, long startTimeNs,
            @Nullable Long stopTimeNs, boolean allowPast, boolean fireImmediately, long nowNs) {
        Check.positive(intervalNs, "interval_ns");
        Check.validStringUtf8(name, "name");
        long start = startTimeNs == 0 ? nowNs : startTimeNs;
        long nextEventTime = fireImmediately ? start : nextTimeAfter(start, start, intervalNs);
        if (nextEventTime == NONE) {
            throw new IllegalArgumentException(
                    "Timer '" + name + "' first event time exceeds UnixNanos range");
        }
        if (!allowPast && nextEventTime < nowNs) {
            throw new IllegalArgumentException("Timer '" + name + "' next event time "
                    + UnixNanos.toRfc3339(nextEventTime)
                    + " would be in the past (current time is " + nowNs + ")");
        }
        if (stopTimeNs != null) {
            if (stopTimeNs <= start) {
                throw new IllegalArgumentException("Timer '" + name + "' stop time "
                        + UnixNanos.toRfc3339(stopTimeNs) + " must be after start time "
                        + UnixNanos.toRfc3339(start));
            }
            if (!allowPast && stopTimeNs <= nowNs) {
                throw new IllegalArgumentException("Timer '" + name + "' stop time "
                        + UnixNanos.toRfc3339(stopTimeNs) + " is in the past (current time is "
                        + nowNs + ")");
            }
        }
        return new Prepared(name, start, stopTimeNs, fireImmediately);
    }

    /** Checks that a callback can be found ({@code "No callbacks provided"}). */
    static void checkCallback(@Nullable TimeEventCallback callback, CallbackRegistry callbacks,
            String name) {
        Check.predicateTrue(callback != null || callbacks.hasAnyCallback(name),
                "No callbacks provided");
    }

    /**
     * Upstream's {@code try_datetime_to_unix_nanos}.
     *
     * @throws IllegalArgumentException if the instant is before the epoch or past the range
     */
    static long toUnixNanos(Instant instant) {
        BigInteger nanos = BigInteger.valueOf(instant.getEpochSecond())
                .multiply(BigInteger.valueOf(UnixNanos.NANOS_PER_SECOND))
                .add(BigInteger.valueOf(instant.getNano()));
        if (nanos.signum() < 0) {
            throw new IllegalArgumentException("DateTime timestamp cannot be negative: " + nanos);
        }
        if (nanos.bitLength() > 63) {
            throw new IllegalArgumentException(
                    "DateTime timestamp out of range for UnixNanos: " + nanos);
        }
        return nanos.longValue();
    }

    /**
     * Upstream's {@code duration_to_nanos}. Timestamps here are signed longs, so the limit is
     * {@code i64} nanoseconds, not {@code u64}.
     *
     * @throws IllegalArgumentException if the interval does not fit
     */
    static long toNanos(Duration interval) {
        try {
            return interval.toNanos();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Interval exceeds i64 nanoseconds", e);
        }
    }
}
