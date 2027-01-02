// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/modify.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import io.pumatrader.core.Params;
import io.pumatrader.core.RustDebug;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request to change the quantity, price or trigger price of one order
 * ({@code ModifyOrder}).
 *
 * @param traderId the trader
 * @param clientId the execution client, or {@code null} to route by venue
 * @param strategyId the strategy that sent the command
 * @param instrumentId the instrument
 * @param clientOrderId the order
 * @param venueOrderId the venue's ID for the order, if known
 * @param quantity the new quantity, or {@code null} to keep it
 * @param price the new price, or {@code null} to keep it
 * @param triggerPrice the new trigger price, or {@code null} to keep it
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param params adapter parameters, if any
 * @param correlationId the ID of a related message, if any
 * @param causationId the ID of the message that caused this one, if any
 */
public record ModifyOrder(
        TraderId traderId,
        @Nullable ClientId clientId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        @Nullable VenueOrderId venueOrderId,
        @Nullable Quantity quantity,
        @Nullable Price price,
        @Nullable Price triggerPrice,
        UUID4 commandId,
        long tsInit,
        @Nullable Params params,
        @Nullable UUID4 correlationId,
        @Nullable UUID4 causationId)
        implements TradingCommand {

    /** Checks the required fields. */
    public ModifyOrder {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(strategyId, "strategyId");
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(clientOrderId, "clientOrderId");
        Objects.requireNonNull(commandId, "commandId");
    }

    /** Creates the command with no causation ID, as upstream's {@code new}. */
    public ModifyOrder(
            TraderId traderId,
            @Nullable ClientId clientId,
            StrategyId strategyId,
            InstrumentId instrumentId,
            ClientOrderId clientOrderId,
            @Nullable VenueOrderId venueOrderId,
            @Nullable Quantity quantity,
            @Nullable Price price,
            @Nullable Price triggerPrice,
            UUID4 commandId,
            long tsInit,
            @Nullable Params params,
            @Nullable UUID4 correlationId) {
        this(
                traderId, clientId, strategyId, instrumentId, clientOrderId, venueOrderId,
                quantity, price, triggerPrice, commandId, tsInit, params, correlationId, null);
    }

    /** Returns upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "ModifyOrder(instrument_id=" + instrumentId + ", client_order_id=" + clientOrderId
                + ", venue_order_id="
                + RustDebug.optionId(venueOrderId == null ? null : venueOrderId.value())
                + ", quantity=" + (quantity == null ? "None" : quantity)
                + ", price=" + (price == null ? "None" : price)
                + ", trigger_price=" + (triggerPrice == null ? "None" : triggerPrice) + ")";
    }
}
