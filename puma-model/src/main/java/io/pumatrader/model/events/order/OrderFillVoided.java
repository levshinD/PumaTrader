// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/fill_voided.rs @ 3bc9d273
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
 * An earlier fill was voided by the venue, for example after a trade bust.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param venueOrderId the venue order ID associated with the event
 * @param accountId the account ID associated with the event
 * @param correctionId the venue's ID for the correction
 * @param tradeId the trade ID of the fill being voided
 * @param voidedQty the quantity of the voided fill
 * @param commissionVoided the commission of the voided fill, or null
 * @param orderSide the order side of the voided fill
 * @param orderType the order type of the voided fill
 * @param lastPx the price of the voided fill
 * @param currency the currency of the voided fill's price
 * @param liquiditySide the liquidity side of the voided fill
 * @param positionId the position ID of the voided fill, or null
 * @param reason the reason for the void, or null
 * @param info venue-specific metadata in insertion order, or null
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param reconciliation if the event was generated during reconciliation
 * @param isReopened if voiding the fill reopened the order
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderFillVoided(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        VenueOrderId venueOrderId,
        AccountId accountId,
        String correctionId,
        TradeId tradeId,
        Quantity voidedQty,
        @Nullable Money commissionVoided,
        OrderSide orderSide,
        OrderType orderType,
        Price lastPx,
        Currency currency,
        LiquiditySide liquiditySide,
        @Nullable PositionId positionId,
        @Nullable String reason,
        @Nullable Map<String, String> info,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        boolean reconciliation,
        boolean isReopened,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    /** Copies {@code info} into an unmodifiable insertion-ordered map. */
    public OrderFillVoided {
        info = EventStrings.copy(info);
    }

    @Override
    public OrderEventType kind() {
        return OrderEventType.FILL_VOIDED;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderFillVoided(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + venueOrderId
                + ", correction_id=" + correctionId
                + ", trade_id=" + tradeId
                + ", voided_qty=" + voidedQty
                + ", is_reopened=" + isReopened
                + ", reason=" + EventStrings.option(reason)
                + ", ts_event=" + tsEvent
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderFillVoided(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + venueOrderId
                + ", account_id=" + accountId
                + ", correction_id=" + correctionId
                + ", trade_id=" + tradeId
                + ", voided_qty=" + voidedQty
                + ", commission_voided=" + EventStrings.debugOption(commissionVoided)
                + ", is_reopened=" + isReopened
                + ", event_id=" + eventId
                + ", ts_event=" + tsEvent
                + ", ts_init=" + tsInit
                + ")";
    }
}
