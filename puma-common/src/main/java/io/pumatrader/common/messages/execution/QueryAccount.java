// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/query.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import io.pumatrader.core.Params;
import io.pumatrader.core.RustDebug;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request for the current state of an account ({@code QueryAccount}). It belongs to no strategy
 * and no instrument.
 *
 * @param traderId the trader
 * @param clientId the execution client, or {@code null} to route by venue
 * @param accountId the account to query
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param params adapter parameters, if any
 * @param correlationId the ID of a related message, if any
 * @param causationId the ID of the message that caused this one, if any
 */
public record QueryAccount(
        TraderId traderId,
        @Nullable ClientId clientId,
        AccountId accountId,
        UUID4 commandId,
        long tsInit,
        @Nullable Params params,
        @Nullable UUID4 correlationId,
        @Nullable UUID4 causationId)
        implements TradingCommand {

    /** Checks the required fields. */
    public QueryAccount {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(commandId, "commandId");
    }

    /** Creates the command with no causation ID, as upstream's {@code new}. */
    public QueryAccount(
            TraderId traderId,
            @Nullable ClientId clientId,
            AccountId accountId,
            UUID4 commandId,
            long tsInit,
            @Nullable Params params,
            @Nullable UUID4 correlationId) {
        this(
                traderId, clientId, accountId, commandId, tsInit, params, correlationId, null);
    }

    /** Always {@code null}: an account query comes from no strategy. */
    @Override
    public @Nullable StrategyId strategyId() {
        return null;
    }

    /**
     * Not supported: an account query has no instrument.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public InstrumentId instrumentId() {
        throw new UnsupportedOperationException("No instrument ID for command");
    }

    /** Returns upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "QueryAccount(client_id="
                + RustDebug.optionId(clientId == null ? null : clientId.value())
                + ", account_id=" + accountId + ")";
    }
}
