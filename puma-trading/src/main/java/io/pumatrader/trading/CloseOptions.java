// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.core.Params;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.ClientId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * How {@link Strategy#closePosition} and {@link Strategy#closeAllPositions} send their market
 * orders.
 *
 * @param clientId the execution client, or null to route by venue
 * @param tags the orders' tags, or null
 * @param timeInForce the orders' time in force
 * @param reduceOnly whether the orders may only reduce the position
 * @param quoteQuantity whether the quantity is in the quote currency
 * @param params adapter parameters, or null
 */
public record CloseOptions(@Nullable ClientId clientId, @Nullable List<String> tags,
        TimeInForce timeInForce, boolean reduceOnly, boolean quoteQuantity,
        @Nullable Params params) {

    /** The defaults: GTC and reduce-only. */
    public static final CloseOptions DEFAULT =
            new CloseOptions(null, null, TimeInForce.GTC, true, false, null);

    /** Checks the required field and copies the tags. */
    public CloseOptions {
        Objects.requireNonNull(timeInForce, "timeInForce");
        tags = tags == null ? null : List.copyOf(tags);
    }

    /** These options with another client. */
    public CloseOptions withClientId(@Nullable ClientId value) {
        return new CloseOptions(value, tags, timeInForce, reduceOnly, quoteQuantity, params);
    }

    /** These options with other tags. */
    public CloseOptions withTags(@Nullable List<String> value) {
        return new CloseOptions(clientId, value, timeInForce, reduceOnly, quoteQuantity, params);
    }

    /** These options with another time in force. */
    public CloseOptions withTimeInForce(TimeInForce value) {
        return new CloseOptions(clientId, tags, value, reduceOnly, quoteQuantity, params);
    }

    /** These options with another reduce-only flag. */
    public CloseOptions withReduceOnly(boolean value) {
        return new CloseOptions(clientId, tags, timeInForce, value, quoteQuantity, params);
    }

    /** These options with another quote-quantity flag. */
    public CloseOptions withQuoteQuantity(boolean value) {
        return new CloseOptions(clientId, tags, timeInForce, reduceOnly, value, params);
    }

    /** These options with other adapter parameters. */
    public CloseOptions withParams(@Nullable Params value) {
        return new CloseOptions(clientId, tags, timeInForce, reduceOnly, quoteQuantity, value);
    }
}
