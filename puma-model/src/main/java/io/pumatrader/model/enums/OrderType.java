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
 * The type of order.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum OrderType {
    /** A market order to buy or sell at the best available price in the current market. */
    MARKET(1),
    /** A limit order to buy or sell at a specific price or better. */
    LIMIT(2),
    /**
     * A stop market order to buy or sell once the price reaches the specified stop/trigger price.
     * When the stop price is reached, the order effectively becomes a market order.
     */
    STOP_MARKET(3),
    /**
     * A stop limit order to buy or sell which combines the features of a stop order and a limit
     * order. Once the stop/trigger price is reached, a stop-limit order effectively becomes a limit
     * order.
     */
    STOP_LIMIT(4),
    /**
     * A market-to-limit order is a market order that is to be executed as a limit order at the
     * current best market price after reaching the market.
     */
    MARKET_TO_LIMIT(5),
    /**
     * A market-if-touched order effectively becomes a market order when the specified trigger price
     * is reached.
     */
    MARKET_IF_TOUCHED(6),
    /**
     * A limit-if-touched order effectively becomes a limit order when the specified trigger price
     * is reached.
     */
    LIMIT_IF_TOUCHED(7),
    /**
     * A trailing stop market order sets the stop/trigger price at a fixed "trailing offset" amount
     * from the market.
     */
    TRAILING_STOP_MARKET(8),
    /**
     * A trailing stop limit order combines the features of a trailing stop order with those of a
     * limit order.
     */
    TRAILING_STOP_LIMIT(9);

    private final int value;

    OrderType(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<OrderType> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, OrderType::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static OrderType parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
