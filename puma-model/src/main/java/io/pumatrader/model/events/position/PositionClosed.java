// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/position/closed.rs @ 3bc9d273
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
 * A position was closed: its quantity reached zero.
 *
 * @param traderId the trader
 * @param strategyId the strategy
 * @param instrumentId the instrument
 * @param positionId the position
 * @param accountId the account
 * @param openingOrderId the order that opened the position
 * @param closingOrderId the order that closed the position, or null
 * @param entry the entry order side
 * @param side the position side
 * @param signedQty the signed quantity
 * @param quantity the open quantity
 * @param peakQuantity the largest quantity of the cycle
 * @param lastQty the fill's quantity
 * @param lastPx the fill's price
 * @param currency the instrument's quote currency
 * @param avgPxOpen the average open price
 * @param avgPxClose the average close price, or null
 * @param realizedReturn the realized return, a reporting ratio
 * @param realizedPnl the realized PnL of the cycle, in the settlement currency, or null
 * @param unrealizedPnl the unrealized PnL; {@code create} sets zero in the quote currency, as
 *     upstream
 * @param durationNs nanoseconds from opening to closing
 * @param eventId the event ID
 * @param tsOpened when the position opened, in nanoseconds
 * @param tsClosed when the position closed, in nanoseconds, or null
 * @param tsEvent when the fill happened, in nanoseconds
 * @param tsInit when the event was created, in nanoseconds
 */
public record PositionClosed(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        PositionId positionId,
        AccountId accountId,
        ClientOrderId openingOrderId,
        @Nullable ClientOrderId closingOrderId,
        OrderSide entry,
        PositionSide side,
        Decimal signedQty,
        Quantity quantity,
        Quantity peakQuantity,
        Quantity lastQty,
        Price lastPx,
        Currency currency,
        Decimal avgPxOpen,
        @Nullable Decimal avgPxClose,
        double realizedReturn,
        @Nullable Money realizedPnl,
        Money unrealizedPnl,
        long durationNs,
        UUID4 eventId,
        long tsOpened,
        @Nullable Long tsClosed,
        long tsEvent,
        long tsInit)
        implements PositionEvent {

    /** The event for {@code position} after {@code fill} closed it ({@code create}). */
    public static PositionClosed create(Position position, OrderFilled fill, UUID4 eventId,
            long tsInit) {
        return new PositionClosed(position.traderId(), position.strategyId(),
                position.instrumentId(), position.id(), position.accountId(),
                position.openingOrderId(), position.closingOrderId(), position.entry(),
                position.side(), position.signedQty(), position.quantity(), position.peakQty(),
                fill.lastQty(), fill.lastPx(), position.quoteCurrency(), position.avgPxOpen(),
                position.avgPxClose(), position.realizedReturn(), position.realizedPnl(),
                Money.zero(position.quoteCurrency()), position.durationNs(), eventId,
                position.tsOpened(), position.tsClosed(), fill.tsEvent(), tsInit);
    }
}
