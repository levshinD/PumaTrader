// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/bar.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import java.time.Duration;

/**
 * How a bar is aggregated: a step, an aggregation method and the price type it is built from.
 *
 * <p>{@code step} is upstream's {@code usize}, held as an unsigned {@code long}: it is non-zero,
 * and compares and prints as unsigned. Time steps must be periodic (a millisecond step divides
 * 1000, a second or minute step 60, an hour step 24, a month step 12, and none equals the next
 * unit except 12 months), and the interval must fit {@code u64} nanoseconds.
 *
 * @param step the number of aggregation units per bar, unsigned and non-zero
 * @param aggregation the aggregation method
 * @param priceType the price type the bar is built from
 */
public record BarSpecification(long step, BarAggregation aggregation, PriceType priceType)
        implements Comparable<BarSpecification> {

    /**
     * Seconds in {@code u64::MAX} nanoseconds, and the nanoseconds left over. Declared before the
     * constants below, which are validated as they are built: static fields initialize in order.
     */
    private static final long U64_NANOS_MAX_SECONDS = Long.divideUnsigned(-1L, 1_000_000_000L);
    private static final long U64_NANOS_MAX_REMAINDER = Long.remainderUnsigned(-1L, 1_000_000_000L);

    /** The 6-month bar of last prices ({@code BAR_SPEC_6_MONTH_LAST}). */
    public static final BarSpecification SIX_MONTH_LAST =
            new BarSpecification(6, BarAggregation.MONTH, PriceType.LAST);

    /** The 12-month bar of last prices ({@code BAR_SPEC_12_MONTH_LAST}). */
    public static final BarSpecification TWELVE_MONTH_LAST =
            new BarSpecification(12, BarAggregation.MONTH, PriceType.LAST);

    /**
     * Checks the step ({@code new_checked}).
     *
     * @throws IllegalArgumentException with upstream's message if the step is zero, not periodic,
     *     or gives an interval that does not fit {@code u64} nanoseconds
     */
    public BarSpecification {
        if (step == 0) {
            throw new IllegalArgumentException("Invalid step: 0 (must be non-zero)");
        }
        validateStep(step, aggregation);
    }

    private static void validateStep(long step, BarAggregation aggregation) {
        switch (aggregation) {
            case MILLISECOND -> validatePeriodicStep(step, aggregation, 1000, false);
            case SECOND, MINUTE -> validatePeriodicStep(step, aggregation, 60, false);
            case HOUR -> validatePeriodicStep(step, aggregation, 24, false);
            // 12-MONTH is allowed: upstream's BAR_SPEC_12_MONTH_LAST and yearly candles need it.
            case MONTH -> validatePeriodicStep(step, aggregation, 12, true);
            case DAY, WEEK, YEAR -> { }
            default -> {
                return;
            }
        }
        tryTimeInterval(step, aggregation);
    }

    private static void validatePeriodicStep(long step, BarAggregation aggregation, long subunits,
            boolean allowEqual) {
        String prefix = "Invalid step in bar_type.spec.step: " + Long.toUnsignedString(step)
                + " for aggregation=" + aggregation + ". ";
        if (Long.remainderUnsigned(subunits, step) != 0) {
            throw new IllegalArgumentException(prefix + "step must evenly divide " + subunits
                    + " (so it is periodic).");
        }
        if (!allowEqual && subunits == step) {
            throw new IllegalArgumentException(prefix + "step must not be " + subunits
                    + ". Use higher aggregation unit instead.");
        }
    }

    /**
     * The interval of a time aggregation ({@code try_time_interval}), checked to fit {@code u64}
     * nanoseconds.
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    static Duration tryTimeInterval(long step, BarAggregation aggregation) {
        if (step < 0) {
            throw invalidIntervalStep(step, aggregation, "step exceeds i64 range");
        }
        Duration duration = switch (aggregation) {
            case MILLISECOND -> Duration.ofMillis(step);
            case SECOND -> Duration.ofSeconds(step);
            case MINUTE -> Duration.ofSeconds(scaled(step, 60, aggregation,
                    "step exceeds signed duration range"));
            case HOUR -> Duration.ofSeconds(scaled(step, 3600, aggregation,
                    "step exceeds signed duration range"));
            case DAY -> scaledDays(step, aggregation, 1);
            case WEEK -> scaledDays(step, aggregation, 7);
            case MONTH -> scaledDays(step, aggregation, 30);
            case YEAR -> scaledDays(step, aggregation, 365);
            default -> throw new IllegalArgumentException(
                    "Timedelta not supported for aggregation type: " + debugName(aggregation));
        };
        long seconds = duration.getSeconds();
        if (Long.compareUnsigned(seconds, U64_NANOS_MAX_SECONDS) > 0
                || (seconds == U64_NANOS_MAX_SECONDS
                        && duration.getNano() > U64_NANOS_MAX_REMAINDER)) {
            throw invalidIntervalStep(step, aggregation, "interval overflows nanoseconds");
        }
        return duration;
    }

    private static long scaled(long step, long factor, BarAggregation aggregation, String reason) {
        try {
            return Math.multiplyExact(step, factor);
        } catch (ArithmeticException e) {
            throw invalidIntervalStep(step, aggregation, reason);
        }
    }

    private static Duration scaledDays(long step, BarAggregation aggregation, long multiplier) {
        long days = scaled(step, multiplier, aggregation, "step overflows i64 days");
        try {
            return tryDurationDays(days);
        } catch (IllegalArgumentException e) {
            throw invalidIntervalStep(step, aggregation, String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@code days} as a duration, through hours as upstream ({@code try_duration_days}).
     *
     * @throws IllegalArgumentException with upstream's message if it does not fit
     */
    static Duration tryDurationDays(long days) {
        long hours;
        try {
            hours = Math.multiplyExact(days, 24);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("days overflow i64 hours", e);
        }
        try {
            return Duration.ofSeconds(Math.multiplyExact(hours, 3600));
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("days exceed signed duration range", e);
        }
    }

    private static IllegalArgumentException invalidIntervalStep(long step,
            BarAggregation aggregation, String reason) {
        return new IllegalArgumentException("Invalid step in bar_type.spec.step: "
                + Long.toUnsignedString(step) + " for aggregation=" + aggregation + ". " + reason);
    }

    /** Rust's {@code Debug} name of the aggregation: {@code TICK_IMBALANCE} is {@code TickImbalance}. */
    static String debugName(BarAggregation aggregation) {
        StringBuilder name = new StringBuilder();
        for (String word : aggregation.name().split("_", -1)) {
            name.append(word.charAt(0)).append(word.substring(1).toLowerCase(java.util.Locale.ROOT));
        }
        return name.toString();
    }

    /**
     * The bar's length ({@code timedelta}). Months count 30 days and years 365, as proxies for
     * comparing bar lengths.
     *
     * @throws IllegalStateException if the aggregation is not time based
     */
    public Duration timedelta() {
        if (!isTimeAggregated()) {
            throw new IllegalStateException(
                    "Timedelta not supported for aggregation type: " + debugName(aggregation));
        }
        return tryTimeInterval(step, aggregation);
    }

    /** Whether the bar is aggregated by time. */
    public boolean isTimeAggregated() {
        return switch (aggregation) {
            case MILLISECOND, SECOND, MINUTE, HOUR, DAY, WEEK, MONTH, YEAR -> true;
            default -> false;
        };
    }

    /** Whether the bar is aggregated by a threshold of ticks, volume or value. */
    public boolean isThresholdAggregated() {
        return switch (aggregation) {
            case TICK, TICK_IMBALANCE, VOLUME, VOLUME_IMBALANCE, VALUE, VALUE_IMBALANCE -> true;
            default -> false;
        };
    }

    /** Whether the bar is aggregated by runs of ticks, volume or value. */
    public boolean isInformationAggregated() {
        return switch (aggregation) {
            case TICK_RUNS, VOLUME_RUNS, VALUE_RUNS -> true;
            default -> false;
        };
    }

    /** Upstream's derived order: step, aggregation, price type. */
    @Override
    public int compareTo(BarSpecification other) {
        int c = Long.compareUnsigned(step, other.step);
        if (c == 0) {
            c = aggregation.compareTo(other.aggregation);
        }
        return c != 0 ? c : priceType.compareTo(other.priceType);
    }

    /** Upstream's {@code Display}: {@code {step}-{AGGREGATION}-{PRICE_TYPE}}. */
    @Override
    public String toString() {
        return Long.toUnsignedString(step) + "-" + aggregation + "-" + priceType;
    }
}
