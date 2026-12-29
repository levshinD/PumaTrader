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
import io.pumatrader.model.orders.Order;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request to submit one order ({@code SubmitOrder}). It carries the order's definition, so the
 * receiver can build the order.
 *
 * @param traderId the trader
 * @param clientId the execution client, or {@code null} to route by venue
 * @param strategyId the strategy that sent the command
 * @param instrumentId the instrument
 * @param clientOrderId the order
 * @param orderInit the order's definition
 * @param execAlgorithmId the execution algorithm, if any
 * @param positionId the position the fills belong to, if chosen
 * @param params adapter parameters, if any
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param correlationId the ID of a related message, if any
 * @param causationId the ID of the message that caused this one, if any
 */
public record SubmitOrder(
        TraderId traderId,
        @Nullable ClientId clientId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        OrderInitialized orderInit,
        @Nullable ExecAlgorithmId execAlgorithmId,
        @Nullable PositionId positionId,
        @Nullable Params params,
        UUID4 commandId,
        long tsInit,
        @Nullable UUID4 correlationId,
        @Nullable UUID4 causationId)
        implements TradingCommand {

    /** Checks the required fields. */
    public SubmitOrder {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(strategyId, "strategyId");
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(clientOrderId, "clientOrderId");
        Objects.requireNonNull(orderInit, "orderInit");
        Objects.requireNonNull(commandId, "commandId");
    }

    /** Creates the command with no causation ID, as upstream's {@code new}. */
    public SubmitOrder(
            TraderId traderId,
            @Nullable ClientId clientId,
            StrategyId strategyId,
            InstrumentId instrumentId,
            ClientOrderId clientOrderId,
            OrderInitialized orderInit,
            @Nullable ExecAlgorithmId execAlgorithmId,
            @Nullable PositionId positionId,
            @Nullable Params params,
            UUID4 commandId,
            long tsInit,
            @Nullable UUID4 correlationId) {
        this(
                traderId, clientId, strategyId, instrumentId, clientOrderId, orderInit,
                execAlgorithmId, positionId, params, commandId, tsInit, correlationId, null);
    }

    /**
     * Creates the command from an order, with its definition taken from the order's current fields
     * ({@code from_order}). It has no params, correlation ID or causation ID.
     */
    public static SubmitOrder fromOrder(
            Order order,
            TraderId traderId,
            @Nullable ClientId clientId,
            @Nullable PositionId positionId,
            UUID4 commandId,
            long tsInit) {
        return new SubmitOrder(
                traderId, clientId, order.strategyId(), order.instrumentId(),
                order.clientOrderId(), order.toInitEvent(), order.execAlgorithmId(), positionId,
                null, commandId, tsInit, null);
    }

    /** Returns upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "SubmitOrder(instrument_id=" + instrumentId + ", client_order_id=" + clientOrderId
                + ", position_id=" + (positionId == null ? "None" : positionId) + ")";
    }
}
