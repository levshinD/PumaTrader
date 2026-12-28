// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/request.rs @ 3bc9d273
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
 * A request for the instrument definitions of a venue ({@code RequestInstruments}).
 *
 * @param start the window's start, UNIX nanoseconds, or {@code null} for unbounded
 * @param end the window's end, UNIX nanoseconds, or {@code null} for unbounded
 * @param clientId the data client, or {@code null} to route by venue
 * @param venue the venue, or {@code null} to route by client
 * @param requestId the request ID
 * @param tsInit UNIX timestamp (nanoseconds) when the request was created
 * @param params adapter parameters, if any
 */
public record RequestInstruments(@Nullable Long start, @Nullable Long end,
        @Nullable ClientId clientId, @Nullable Venue venue, UUID4 requestId, long tsInit,
        @Nullable Params params) implements RequestCommand {

    /**
     * Checks there is a route.
     *
     * @throws IllegalArgumentException if both {@code clientId} and {@code venue} are {@code null}
     */
    public RequestInstruments {
        IdentifierLists.checkClientIdOrVenue(clientId, venue);
        Objects.requireNonNull(requestId, "requestId");
    }
}
