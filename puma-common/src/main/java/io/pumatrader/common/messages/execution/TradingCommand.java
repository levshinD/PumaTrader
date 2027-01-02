// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import org.jspecify.annotations.Nullable;

/**
 * A command to the risk engine, execution engine or an execution client
 * ({@code TradingCommand}).
 */
public sealed interface TradingCommand
        permits SubmitOrder,
                SubmitOrderList,
                ModifyOrder,
                BatchModifyOrders,
                CancelOrder,
                BatchCancelOrders,
                CancelAllOrders,
                QueryOrder,
                QueryAccount {

    /**
     * The params key that makes a conditional order close the whole position when it triggers
     * ({@code PARAMS_CLOSE_POSITION}).
     */
    String PARAMS_CLOSE_POSITION = "close_position";

    /** The trader. */
    TraderId traderId();

    /** The execution client, or {@code null} to route by venue. */
    @Nullable ClientId clientId();

    /** The strategy that sent the command, or {@code null} for {@link QueryAccount}. */
    @Nullable StrategyId strategyId();

    /**
     * The instrument.
     *
     * @throws UnsupportedOperationException for {@link QueryAccount}, which has none
     */
    InstrumentId instrumentId();

    /** The command ID. */
    UUID4 commandId();

    /** UNIX timestamp (nanoseconds) when the command was created. */
    long tsInit();

    /** Adapter parameters, if any. */
    @Nullable Params params();

    /** The ID of a related message, if any. */
    @Nullable UUID4 correlationId();

    /** The ID of the message that caused this one, if any. */
    @Nullable UUID4 causationId();
}
