// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/trade.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;

/**
 * A single trade in a market.
 *
 * @param instrumentId the trade's instrument
 * @param price the traded price
 * @param size the traded size, positive
 * @param aggressorSide the side of the aggressing order
 * @param tradeId the venue's trade match ID
 * @param tsEvent UNIX timestamp (nanoseconds) when the trade event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the instance was initialized
 */
public record TradeTick(InstrumentId instrumentId, Price price, Quantity size,
        AggressorSide aggressorSide, TradeId tradeId, long tsEvent, long tsInit) implements Data {

    /**
     * Checks the size ({@code new_checked}).
     *
     * @throws IllegalArgumentException with upstream's message if the size is not positive
     */
    public TradeTick {
        Quantity.checkPositive(size, "size");
    }

    /** Upstream's {@code Display}: instrument, price, size, aggressor, trade ID, event time. */
    @Override
    public String toString() {
        return instrumentId + "," + price + "," + size + "," + aggressorSide + "," + tradeId + ","
                + Long.toUnsignedString(tsEvent);
    }
}
