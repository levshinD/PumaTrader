// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/filled.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * An order was filled, in full or in part, at the trading venue.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param venueOrderId the venue order ID associated with the event
 * @param accountId the account ID associated with the event
 * @param tradeId the trade match ID (assigned by the venue)
 * @param orderSide the order side
 * @param orderType the order type
 * @param lastQty the fill quantity for this execution
 * @param lastPx the fill price for this execution
 * @param currency the currency of the fill price
 * @param liquiditySide the liquidity side of the execution
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param reconciliation if the event was generated during reconciliation
 * @param positionId the position ID associated with the fill, or null
 * @param commission the commission generated from the fill, or null
 * @param info venue-specific fill metadata in insertion order, or null
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderFilled(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        VenueOrderId venueOrderId,
        AccountId accountId,
        TradeId tradeId,
        OrderSide orderSide,
        OrderType orderType,
        Quantity lastQty,
        Price lastPx,
        Currency currency,
        LiquiditySide liquiditySide,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        boolean reconciliation,
        @Nullable PositionId positionId,
        @Nullable Money commission,
        @Nullable Map<String, String> info,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    /** Copies {@code info} into an unmodifiable insertion-ordered map. */
    public OrderFilled {
        info = EventStrings.copy(info);
    }

    @Override
    public OrderEventType kind() {
        return OrderEventType.FILLED;
    }

    /** Whether the fill was on the buy side. */
    public boolean isBuy() {
        return orderSide == OrderSide.BUY;
    }

    /** Whether the fill was on the sell side. */
    public boolean isSell() {
        return orderSide == OrderSide.SELL;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderFilled(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + venueOrderId
                + ", account_id=" + accountId
                + ", trade_id=" + tradeId
                + ", position_id=" + EventStrings.option(positionId)
                + ", order_side=" + orderSide
                + ", order_type=" + orderType
                + ", last_qty=" + lastQty.toFormattedString()
                + ", last_px=" + lastPx.toFormattedString() + " " + currency
                + ", commission=" + EventStrings.option(commission)
                + ", liquidity_side=" + liquiditySide
                + ", ts_event=" + tsEvent
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderFilled(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + venueOrderId
                + ", account_id=" + accountId
                + ", trade_id=" + tradeId
                + ", position_id=" + EventStrings.option(positionId)
                + ", order_side=" + orderSide
                + ", order_type=" + orderType
                + ", last_qty=" + lastQty.toFormattedString()
                + ", last_px=" + lastPx.toFormattedString() + " " + currency
                + ", commission=" + EventStrings.option(commission)
                + ", liquidity_side=" + liquiditySide
                + ", event_id=" + eventId
                + ", ts_event=" + tsEvent
                + ", ts_init=" + tsInit
                + ")";
    }
}
