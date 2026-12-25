// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/updated.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;

/**
 * An order was updated at the trading venue.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param venueOrderId the venue order ID, or null
 * @param accountId the account ID, or null
 * @param quantity the updated order quantity
 * @param price the updated order price, or null
 * @param triggerPrice the updated trigger price, or null
 * @param protectionPrice the updated protection price for stop-market orders, or null
 * @param isQuoteQuantity if the quantity is denominated in the quote currency
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param reconciliation if the event was generated during reconciliation
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderUpdated(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        @Nullable VenueOrderId venueOrderId,
        @Nullable AccountId accountId,
        Quantity quantity,
        @Nullable Price price,
        @Nullable Price triggerPrice,
        @Nullable Price protectionPrice,
        boolean isQuoteQuantity,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        boolean reconciliation,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    @Override
    public OrderEventType kind() {
        return OrderEventType.UPDATED;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderUpdated(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + EventStrings.option(venueOrderId)
                + ", account_id=" + EventStrings.option(accountId)
                + ", quantity=" + quantity.toFormattedString()
                + ", price=" + EventStrings.formatted(price)
                + ", trigger_price=" + EventStrings.formatted(triggerPrice)
                + ", protection_price=" + EventStrings.formatted(protectionPrice)
                + ", ts_event=" + tsEvent
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderUpdated(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", venue_order_id=" + EventStrings.option(venueOrderId)
                + ", account_id=" + EventStrings.option(accountId)
                + ", quantity=" + quantity
                + ", price=" + EventStrings.formatted(price)
                + ", trigger_price=" + EventStrings.formatted(triggerPrice)
                + ", protection_price=" + EventStrings.formatted(protectionPrice)
                + ", event_id=" + eventId
                + ", ts_event=" + tsEvent
                + ", ts_init=" + tsInit
                + ")";
    }
}
