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
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A response with historical funding rates ({@code FundingRatesResponse}).
 *
 * @param correlationId the ID of the request this answers
 * @param clientId the client that answered
 * @param instrumentId the instrument
 * @param data the rows, copied
 * @param start the window's start, UNIX nanoseconds, or {@code null} for unbounded
 * @param end the window's end, UNIX nanoseconds, or {@code null} for unbounded
 * @param tsInit UNIX timestamp (nanoseconds) when the response was created
 * @param params adapter parameters, if any
 */
public record FundingRatesResponse(
        UUID4 correlationId,
        ClientId clientId,
        InstrumentId instrumentId,
        List<FundingRateUpdate> data,
        @Nullable Long start,
        @Nullable Long end,
        long tsInit,
        @Nullable Params params)
        implements DataResponse {

    /** Copies the rows and checks the required fields. */
    public FundingRatesResponse {
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(instrumentId, "instrumentId");
        data = List.copyOf(data);
    }

    /** Returns this response with other rows. */
    FundingRatesResponse withData(List<FundingRateUpdate> rows) {
        if (rows.equals(data)) {
            return this;
        }
        return new FundingRatesResponse(
                correlationId, clientId, instrumentId, rows, start, end, tsInit, params);
    }
}
