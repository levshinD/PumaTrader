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
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.Venue;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request for historical bars ({@code RequestBars}).
 *
 * @param barTypes the bar types, deduplicated in first-occurrence order; non-empty
 * @param start the window's start, UNIX nanoseconds, or {@code null} for unbounded
 * @param end the window's end, UNIX nanoseconds, or {@code null} for unbounded
 * @param limit the most rows to return, or {@code null} for no limit; positive
 * @param clientId the data client, or {@code null} to route by venue
 * @param requestId the request ID
 * @param tsInit UNIX timestamp (nanoseconds) when the request was created
 * @param params adapter parameters, if any
 */
public record RequestBars(List<BarType> barTypes, @Nullable Long start, @Nullable Long end,
        @Nullable Integer limit, @Nullable ClientId clientId, UUID4 requestId, long tsInit,
        @Nullable Params params) implements RequestCommand {

    /**
     * Normalizes the bar type list and checks the limit.
     *
     * @throws IllegalArgumentException if the list is empty, or the limit is not positive
     */
    public RequestBars {
        barTypes = IdentifierLists.barTypes(barTypes);
        RequestCommand.checkLimit(limit);
        Objects.requireNonNull(requestId, "requestId");
    }

    /** Creates the request for one bar type. */
    public RequestBars(BarType barType, @Nullable Long start, @Nullable Long end,
            @Nullable Integer limit, @Nullable ClientId clientId, UUID4 requestId, long tsInit,
            @Nullable Params params) {
        this(List.of(barType), start, end, limit, clientId, requestId, tsInit, params);
    }

    /** The venue of the first bar type's instrument, standard or composite. */
    @Override
    public Venue venue() {
        return barTypes.getFirst().instrumentId().venue();
    }

    /**
     * The one bar type ({@code single_bar_type}).
     *
     * @throws IdentifierCountException if the list holds more than one
     */
    public BarType singleBarType() {
        return IdentifierLists.single(barTypes, "request", "bar type");
    }
}
