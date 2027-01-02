// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/cancel.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request to cancel a strategy's open orders for an instrument
 * ({@code CancelAllOrders}).
 *
 * @param traderId the trader
 * @param clientId the execution client, or {@code null} to route by venue
 * @param strategyId the strategy that sent the command
 * @param instrumentId the instrument
 * @param orderSide the side to cancel, or {@code null} for both
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param params adapter parameters, if any
 * @param correlationId the ID of a related message, if any
 * @param causationId the ID of the message that caused this one, if any
 */
public record CancelAllOrders(
        TraderId traderId,
        @Nullable ClientId clientId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        @Nullable OrderSide orderSide,
        UUID4 commandId,
        long tsInit,
        @Nullable Params params,
        @Nullable UUID4 correlationId,
        @Nullable UUID4 causationId)
        implements TradingCommand {

    /** Checks the required fields. */
    public CancelAllOrders {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(strategyId, "strategyId");
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(commandId, "commandId");
    }

    /** Creates the command with no causation ID, as upstream's {@code new}. */
    public CancelAllOrders(
            TraderId traderId,
            @Nullable ClientId clientId,
            StrategyId strategyId,
            InstrumentId instrumentId,
            @Nullable OrderSide orderSide,
            UUID4 commandId,
            long tsInit,
            @Nullable Params params,
            @Nullable UUID4 correlationId) {
        this(
                traderId, clientId, strategyId, instrumentId, orderSide, commandId, tsInit,
                params, correlationId, null);
    }

    /** Returns upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "CancelAllOrders(instrument_id=" + instrumentId + ", order_side="
                + (orderSide == null ? "NO_ORDER_SIDE" : orderSide) + ")";
    }
}
