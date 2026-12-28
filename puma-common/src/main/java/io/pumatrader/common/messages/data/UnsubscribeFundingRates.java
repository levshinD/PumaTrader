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
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A release of a subscription to funding rates for one or more instruments
 * ({@code UnsubscribeFundingRates}).
 *
 * @param instrumentIds the instruments, deduplicated in first-occurrence order; non-empty
 * @param clientId the data client, or {@code null} to route by venue
 * @param venue the venue, or {@code null} to route by client
 * @param commandId the command ID
 * @param tsInit UNIX timestamp (nanoseconds) when the command was created
 * @param correlationId the ID of a related message, if any
 * @param params adapter parameters, if any
 */
public record UnsubscribeFundingRates(
        List<InstrumentId> instrumentIds,
        @Nullable ClientId clientId,
        @Nullable Venue venue,
        UUID4 commandId,
        long tsInit,
        @Nullable UUID4 correlationId,
        @Nullable Params params)
        implements UnsubscribeCommand, InstrumentListCommand<UnsubscribeFundingRates> {

    /**
     * Normalizes the instrument list and checks there is a route.
     *
     * @throws IllegalArgumentException if the list is empty, or both {@code clientId} and {@code
     *     venue} are {@code null}
     */
    public UnsubscribeFundingRates {
        instrumentIds = IdentifierLists.instrumentIds(instrumentIds);
        IdentifierLists.checkClientIdOrVenue(clientId, venue);
        Objects.requireNonNull(commandId, "commandId");
    }

    /** Creates the command for one instrument. */
    public UnsubscribeFundingRates(
            InstrumentId instrumentId,
            @Nullable ClientId clientId,
            @Nullable Venue venue,
            UUID4 commandId,
            long tsInit,
            @Nullable UUID4 correlationId,
            @Nullable Params params) {
        this(List.of(instrumentId), clientId, venue, commandId, tsInit, correlationId, params);
    }

    @Override
    public UnsubscribeFundingRates withInstrumentIds(List<InstrumentId> instrumentIds) {
        return new UnsubscribeFundingRates(
                instrumentIds, clientId, venue, commandId, tsInit, correlationId, params);
    }
}
