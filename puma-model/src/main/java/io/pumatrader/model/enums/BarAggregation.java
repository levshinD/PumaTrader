// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import java.util.Optional;

/**
 * The method or data used to aggregate a bar.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum BarAggregation {
    /** Based on a number of ticks. */
    TICK(1),
    /** Based on the buy/sell imbalance of ticks. */
    TICK_IMBALANCE(2),
    /** Based on sequential buy/sell runs of ticks. */
    TICK_RUNS(3),
    /** Based on traded volume. */
    VOLUME(4),
    /** Based on the buy/sell imbalance of traded volume. */
    VOLUME_IMBALANCE(5),
    /** Based on sequential runs of buy/sell traded volume. */
    VOLUME_RUNS(6),
    /** Based on the 'notional' value of the instrument. */
    VALUE(7),
    /** Based on the buy/sell imbalance of trading by notional value. */
    VALUE_IMBALANCE(8),
    /** Based on sequential buy/sell runs of trading by notional value. */
    VALUE_RUNS(9),
    /** Based on time intervals with millisecond granularity. */
    MILLISECOND(10),
    /** Based on time intervals with second granularity. */
    SECOND(11),
    /** Based on time intervals with minute granularity. */
    MINUTE(12),
    /** Based on time intervals with hour granularity. */
    HOUR(13),
    /** Based on time intervals with day granularity. */
    DAY(14),
    /** Based on time intervals with week granularity. */
    WEEK(15),
    /** Based on time intervals with month granularity. */
    MONTH(16),
    /** Based on time intervals with year granularity. */
    YEAR(17),
    /** Based on fixed price movements (brick size). */
    RENKO(18);

    private final int value;

    BarAggregation(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<BarAggregation> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, BarAggregation::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static BarAggregation parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
