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
 * The side for the aggressing order of a trade in a market.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case and also accepts
 * {@code BUYER} and {@code SELLER}, as upstream's {@code strum} serializations.
 */
public enum AggressorSide {
    /** There was no specific aggressor for the trade. */
    NO_AGGRESSOR(0),
    /** The BUY order was the aggressor for the trade. */
    BUY(1),
    /** The SELL order was the aggressor for the trade. */
    SELL(2);

    private final int value;

    AggressorSide(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<AggressorSide> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, AggressorSide::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static AggressorSide parse(String value) {
        if (EnumStrings.equalsIgnoreAsciiCase("BUYER", value)) {
            return BUY;
        }
        if (EnumStrings.equalsIgnoreAsciiCase("SELLER", value)) {
            return SELL;
        }
        return EnumStrings.parse(values(), value);
    }
}
