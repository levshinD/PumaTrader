// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/quote.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.core.Check;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;

/**
 * The top-of-book bid and ask for an instrument. The two prices share a precision, and so do the
 * two sizes; a bid above the ask is allowed, as upstream.
 *
 * @param instrumentId the quote's instrument
 * @param bidPrice the top-of-book bid price
 * @param askPrice the top-of-book ask price
 * @param bidSize the top-of-book bid size
 * @param askSize the top-of-book ask size
 * @param tsEvent UNIX timestamp (nanoseconds) when the quote event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the instance was initialized
 */
public record QuoteTick(InstrumentId instrumentId, Price bidPrice, Price askPrice, Quantity bidSize,
        Quantity askSize, long tsEvent, long tsInit) implements Data {

    /**
     * Checks the precisions ({@code new_checked}).
     *
     * @throws IllegalArgumentException with upstream's message if the bid and ask precisions differ
     */
    public QuoteTick {
        Check.equalU8(bidPrice.precision(), askPrice.precision(), "bid_price.precision",
                "ask_price.precision");
        Check.equalU8(bidSize.precision(), askSize.precision(), "bid_size.precision",
                "ask_size.precision");
    }

    /** Whether {@code other} has the same bid and ask prices and sizes. */
    public boolean hasSameBidAsk(QuoteTick other) {
        return bidPrice.equals(other.bidPrice) && askPrice.equals(other.askPrice)
                && bidSize.equals(other.bidSize) && askSize.equals(other.askSize);
    }

    /**
     * The bid, the ask, or their mid. The mid is the raw midpoint, rounded towards zero as Rust's
     * {@code i64::midpoint}, at one more decimal than the bid, up to 9.
     *
     * @throws IllegalArgumentException for any other price type
     */
    public Price extractPrice(PriceType priceType) {
        return switch (priceType) {
            case BID -> bidPrice;
            case ASK -> askPrice;
            case MID -> Price.fromRaw(midpoint(bidPrice.raw(), askPrice.raw()),
                    midpointPrecision(bidPrice.precision()));
            default -> throw new IllegalArgumentException(
                    "Cannot extract price from quote with price type " + priceType);
        };
    }

    /**
     * {@link #extractPrice} as a {@code double}, for indicators and display.
     *
     * @throws IllegalArgumentException for a price type other than bid, ask or mid
     */
    public double extractPriceAsDouble(PriceType priceType) {
        return extractPrice(priceType).asDouble();
    }

    /**
     * The bid size, the ask size, or their mid, as {@link #extractPrice}.
     *
     * @throws IllegalArgumentException for any other price type
     */
    public Quantity extractSize(PriceType priceType) {
        return switch (priceType) {
            case BID -> bidSize;
            case ASK -> askSize;
            case MID -> Quantity.fromRaw(midpoint(bidSize.raw(), askSize.raw()),
                    midpointPrecision(bidSize.precision()));
            default -> throw new IllegalArgumentException(
                    "Cannot extract size from quote with price type " + priceType);
        };
    }

    /** Rust's {@code i64::midpoint}: {@code (a + b) / 2} without overflow, rounded towards zero. */
    static long midpoint(long a, long b) {
        long floor = (a >> 1) + (b >> 1) + (a & b & 1);
        // floor is (a + b) / 2 rounded down; a negative odd sum rounds up towards zero.
        return floor < 0 && ((a ^ b) & 1) != 0 ? floor + 1 : floor;
    }

    private static int midpointPrecision(int precision) {
        return precision < FixedPoint.FIXED_PRECISION ? precision + 1 : precision;
    }

    /** Upstream's {@code Display}: instrument, bid, ask, bid size, ask size, event time. */
    @Override
    public String toString() {
        return instrumentId + "," + bidPrice + "," + askPrice + "," + bidSize + "," + askSize + ","
                + Long.toUnsignedString(tsEvent);
    }
}
