// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/unsubscribe.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.Venue;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A release of a subscription to every instrument definition of a venue
 * ({@code UnsubscribeInstruments}).
 *
 * @param clientId the data client, or {@code null} to route by venue
 * @param venue the venue
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param correlationId the ID of a related message, if any
 * @param params adapter parameters, if any
 */
public record UnsubscribeInstruments(
        @Nullable ClientId clientId,
        Venue venue,
        UUID4 commandId,
        long tsInit,
        @Nullable UUID4 correlationId,
        @Nullable Params params)
        implements UnsubscribeCommand {

    /** Checks the required fields. */
    public UnsubscribeInstruments {
        Objects.requireNonNull(venue, "venue");
        Objects.requireNonNull(commandId, "commandId");
    }
}
