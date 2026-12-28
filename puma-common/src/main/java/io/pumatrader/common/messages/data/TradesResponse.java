// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/response.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
package io.pumatrader.common.messages.data;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A response with historical trades ({@code TradesResponse}).
 *
 * @param correlationId the ID of the request this answers
 * @param clientId the client that answered
 * @param instrumentIds the instruments, deduplicated in first-occurrence order; non-empty
 * @param data the rows, copied
 * @param start the window's start, UNIX nanoseconds, or {@code null} for unbounded
 * @param end the window's end, UNIX nanoseconds, or {@code null} for unbounded
 * @param tsInit UNIX timestamp (nanoseconds) when the response was created
 * @param params adapter parameters, if any
 */
public record TradesResponse(
        UUID4 correlationId,
        ClientId clientId,
        List<InstrumentId> instrumentIds,
        List<TradeTick> data,
        @Nullable Long start,
        @Nullable Long end,
        long tsInit,
        @Nullable Params params)
        implements DataResponse {

    /** Copies the rows and checks the required fields. */
    public TradesResponse {
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(clientId, "clientId");
        instrumentIds = IdentifierLists.instrumentIds(instrumentIds);
        data = List.copyOf(data);
    }

    /** Creates the response for one instrument. */
    public TradesResponse(
            UUID4 correlationId,
            ClientId clientId,
            InstrumentId instrumentId,
            List<TradeTick> data,
            @Nullable Long start,
            @Nullable Long end,
            long tsInit,
            @Nullable Params params) {
        this(correlationId, clientId, List.of(instrumentId), data, start, end, tsInit,
                params);
    }

    /**
     * The one instrument ({@code single_instrument_id}).
     *
     * @throws IdentifierCountException if the list holds more than one
     */
    public InstrumentId singleInstrumentId() {
        return IdentifierLists.single(instrumentIds, "response", "instrument ID");
    }

    /** Returns this response with other rows. */
    TradesResponse withData(List<TradeTick> rows) {
        if (rows.equals(data)) {
            return this;
        }
        return new TradesResponse(
                correlationId, clientId, instrumentIds, rows, start, end, tsInit, params);
    }
}
