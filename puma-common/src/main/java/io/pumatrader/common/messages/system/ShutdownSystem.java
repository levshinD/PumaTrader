// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/system/shutdown.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.system;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A command to shut the system down ({@code ShutdownSystem}), published on
 * {@code commands.system.shutdown}.
 *
 * @param traderId the trader the command is for
 * @param componentId the component that sent it
 * @param reason why, if given
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param correlationId the ID of a related command or request, if any
 */
public record ShutdownSystem(
        TraderId traderId,
        ComponentId componentId,
        @Nullable String reason,
        UUID4 commandId,
        long tsInit,
        @Nullable UUID4 correlationId) {

    public ShutdownSystem {
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(componentId, "componentId");
        Objects.requireNonNull(commandId, "commandId");
    }
}
