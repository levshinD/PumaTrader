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
 * A broad financial market asset class.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum AssetClass {
    /** Foreign exchange (FOREX) assets. */
    FX(1),
    /** Equity / stock assets. */
    EQUITY(2),
    /** Commodity assets. */
    COMMODITY(3),
    /** Debt based assets. */
    DEBT(4),
    /** Index based assets (baskets). */
    INDEX(5),
    /** Cryptocurrency or crypto token assets. */
    CRYPTOCURRENCY(6),
    /** Alternative assets. */
    ALTERNATIVE(7);

    private final int value;

    AssetClass(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<AssetClass> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, AssetClass::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static AssetClass parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
