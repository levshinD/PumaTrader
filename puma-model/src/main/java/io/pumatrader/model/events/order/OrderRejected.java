// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/rejected.rs @ 3bc9d273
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
import org.jspecify.annotations.Nullable;

/**
 * An order was rejected by the trading venue.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param accountId the account ID associated with the event
 * @param reason the reason the order was rejected
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param reconciliation if the event was generated during reconciliation
 * @param duePostOnly if the rejection was because a post-only order would have taken liquidity
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderRejected(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        AccountId accountId,
        String reason,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        boolean reconciliation,
        boolean duePostOnly,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    @Override
    public OrderEventType kind() {
        return OrderEventType.REJECTED;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderRejected(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", account_id=" + accountId
                + ", reason=" + "'" + reason + "'"
                + ", due_post_only=" + duePostOnly
                + ", ts_event=" + tsEvent
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderRejected(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", account_id=" + accountId
                + ", reason=" + "'" + reason + "'"
                + ", event_id=" + eventId
                + ", ts_event=" + tsEvent
                + ", ts_init=" + tsInit
                + ")";
    }
}
