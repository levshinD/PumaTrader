// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/funding.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * An update of a perpetual's funding rate. Equality and hash use the instrument, rate, interval
 * and next funding time, not the timestamps, as upstream.
 *
 * @param instrumentId the instrument
 * @param rate the funding rate
 * @param interval the funding interval in minutes ({@code u16}), or null
 * @param nextFundingNs UNIX timestamp (nanoseconds) of the next funding, or null
 * @param tsEvent UNIX timestamp (nanoseconds) when the update occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the instance was initialized
 */
public record FundingRateUpdate(InstrumentId instrumentId, Decimal rate, @Nullable Integer interval,
        @Nullable Long nextFundingNs, long tsEvent, long tsInit) implements Data {

    /**
     * Checks that the interval fits upstream's {@code u16}.
     *
     * @throws IllegalArgumentException if the interval is outside 0 to 65535
     */
    public FundingRateUpdate {
        if (interval != null && (interval < 0 || interval > 0xFFFF)) {
            throw new IllegalArgumentException("interval must fit a u16, was " + interval);
        }
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o instanceof FundingRateUpdate other && instrumentId.equals(other.instrumentId)
                && rate.equals(other.rate) && Objects.equals(interval, other.interval)
                && Objects.equals(nextFundingNs, other.nextFundingNs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(instrumentId, rate, interval, nextFundingNs);
    }

    /**
     * Upstream's {@code Display}: instrument, rate, interval and next funding time in Rust's
     * {@code Option} debug form ({@code Some(480)} or {@code None}), event time, init time.
     */
    @Override
    public String toString() {
        return instrumentId + "," + rate + "," + option(interval == null ? null : interval.toString())
                + "," + option(nextFundingNs == null ? null : Long.toUnsignedString(nextFundingNs))
                + "," + Long.toUnsignedString(tsEvent) + "," + Long.toUnsignedString(tsInit);
    }

    private static String option(@Nullable String value) {
        return value == null ? "None" : "Some(" + value + ")";
    }
}
