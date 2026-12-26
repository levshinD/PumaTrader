// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/position/opened.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.position;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;

/**
 * A position was opened.
 *
 * @param traderId the trader
 * @param strategyId the strategy
 * @param instrumentId the instrument
 * @param positionId the position
 * @param accountId the account
 * @param openingOrderId the order that opened the position
 * @param entry the entry order side
 * @param side the position side
 * @param signedQty the signed quantity: positive long, negative short
 * @param quantity the open quantity
 * @param lastQty the fill's quantity
 * @param lastPx the fill's price
 * @param currency the instrument's quote currency
 * @param avgPxOpen the average open price
 * @param realizedPnl the realized PnL of the cycle, in the settlement currency, or null
 * @param eventId the event ID
 * @param tsEvent when the fill happened, in nanoseconds
 * @param tsInit when the event was created, in nanoseconds
 */
public record PositionOpened(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        PositionId positionId,
        AccountId accountId,
        ClientOrderId openingOrderId,
        OrderSide entry,
        PositionSide side,
        Decimal signedQty,
        Quantity quantity,
        Quantity lastQty,
        Price lastPx,
        Currency currency,
        Decimal avgPxOpen,
        @Nullable Money realizedPnl,
        UUID4 eventId,
        long tsEvent,
        long tsInit)
        implements PositionEvent {

    /** The event for {@code position} after {@code fill} opened it ({@code create}). */
    public static PositionOpened create(Position position, OrderFilled fill, UUID4 eventId,
            long tsInit) {
        return new PositionOpened(position.traderId(), position.strategyId(),
                position.instrumentId(), position.id(), position.accountId(),
                position.openingOrderId(), position.entry(), position.side(),
                position.signedQty(), position.quantity(), fill.lastQty(), fill.lastPx(),
                position.quoteCurrency(), position.avgPxOpen(), position.realizedPnl(), eventId,
                fill.tsEvent(), tsInit);
    }
}
