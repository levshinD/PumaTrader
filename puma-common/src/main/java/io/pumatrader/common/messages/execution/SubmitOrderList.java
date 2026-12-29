// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/submit.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import io.pumatrader.core.Check;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.orders.OrderList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request to submit a list of orders together ({@code SubmitOrderList}). Its instrument is the
 * list's.
 *
 * @param traderId the trader
 * @param clientId the execution client, or {@code null} to route by venue
 * @param strategyId the strategy that sent the command
 * @param orderList the list
 * @param orderInits the orders' definitions, in list order
 * @param execAlgorithmId the execution algorithm, if any
 * @param positionId the position the fills belong to, if chosen
 * @param params adapter parameters, if any
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param correlationId the ID of a related message, if any
 * @param causationId the ID of the message that caused this one, if any
 */
public record SubmitOrderList(
        TraderId traderId,
        @Nullable ClientId clientId,
        StrategyId strategyId,
        OrderList orderList,
        List<OrderInitialized> orderInits,
        @Nullable ExecAlgorithmId execAlgorithmId,
        @Nullable PositionId positionId,
        @Nullable Params params,
        UUID4 commandId,
        long tsInit,
        @Nullable UUID4 correlationId,
        @Nullable UUID4 causationId)
        implements TradingCommand {

    /**
     * Copies the definitions and checks them against the list.
     *
     * @throws IllegalArgumentException if the definitions do not match the list's client order
     *     IDs, in number and order
     */
    public SubmitOrderList {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(strategyId, "strategyId");
        Objects.requireNonNull(orderList, "orderList");
        orderInits = List.copyOf(orderInits);
        Objects.requireNonNull(commandId, "commandId");
        List<ClientOrderId> ids = orderList.clientOrderIds();
        Check.equal(orderInits.size(), ids.size(),
                "order_inits.len()", "order_list.client_order_ids.len()");
        for (int i = 0; i < ids.size(); i++) {
            Check.equal(orderInits.get(i).clientOrderId(), ids.get(i),
                    "order_init.client_order_id", "order_list.client_order_ids id");
        }
    }

    /** Creates the command with no causation ID, as upstream's {@code new}. */
    public SubmitOrderList(
            TraderId traderId,
            @Nullable ClientId clientId,
            StrategyId strategyId,
            OrderList orderList,
            List<OrderInitialized> orderInits,
            @Nullable ExecAlgorithmId execAlgorithmId,
            @Nullable PositionId positionId,
            @Nullable Params params,
            UUID4 commandId,
            long tsInit,
            @Nullable UUID4 correlationId) {
        this(
                traderId, clientId, strategyId, orderList, orderInits, execAlgorithmId,
                positionId, params, commandId, tsInit, correlationId, null);
    }

    /** The instrument that stands for the list. */
    @Override
    public InstrumentId instrumentId() {
        return orderList.instrumentId();
    }

    /** Returns upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "SubmitOrderList(instrument_id=" + instrumentId() + ", order_list=" + orderList.id()
                + ", position_id=" + (positionId == null ? "None" : positionId) + ")";
    }
}
