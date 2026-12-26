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
 * The type of price for an instrument in a market.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum PriceType {
    /** The best quoted price at which buyers are willing to buy a quantity of an instrument. */
    BID(1),
    /** The best quoted price at which sellers are willing to sell a quantity of an instrument. */
    ASK(2),
    /** The arithmetic midpoint between the best bid and ask quotes. */
    MID(3),
    /** The price at which the last trade of an instrument was executed. */
    LAST(4),
    /** A reference price reflecting an instrument's fair value. */
    MARK(5),
    /** The reference price of the underlying index. */
    INDEX(6);

    private final int value;

    PriceType(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<PriceType> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, PriceType::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static PriceType parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
