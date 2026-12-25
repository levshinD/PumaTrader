// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/modify_denied.rs @ 3bc9d273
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
import org.jspecify.annotations.Nullable;

/**
 * A modify command was denied by the system before it reached a venue.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param reason the reason the command was denied
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param venueOrderId the venue order ID, or null
 * @param accountId the account ID, or null
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderModifyDenied(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        String reason,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        @Nullable VenueOrderId venueOrderId,
        @Nullable AccountId accountId,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    @Override
    public OrderEventType kind() {
        return OrderEventType.MODIFY_DENIED;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderModifyDenied(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", reason=" + "'" + reason + "'"
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderModifyDenied(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", reason=" + "'" + reason + "'"
                + ", event_id=" + eventId
                + ", ts_init=" + tsInit
                + ")";
    }
}
