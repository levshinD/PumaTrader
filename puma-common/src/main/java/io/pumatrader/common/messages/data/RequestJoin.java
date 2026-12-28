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
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A request joining in-flight requests under one parent response ({@code RequestJoin}).
 *
 * @param requestIds the joined requests; non-empty
 * @param start the window's start, UNIX nanoseconds, or {@code null} for unbounded
 * @param end the window's end, UNIX nanoseconds, or {@code null} for unbounded
 * @param requestId the request ID
 * @param tsInit UNIX timestamp (nanoseconds) when the request was created
 * @param params adapter parameters, if any
 * @param correlationId the parent join's request ID, for a bootstrap leg
 */
public record RequestJoin(List<UUID4> requestIds, @Nullable Long start, @Nullable Long end,
        UUID4 requestId, long tsInit, @Nullable Params params, @Nullable UUID4 correlationId)
        implements RequestCommand {

    /**
     * Copies the request IDs.
     *
     * @throws IllegalArgumentException if there are none
     */
    public RequestJoin {
        if (requestIds.isEmpty()) {
            throw new IllegalArgumentException("request_ids must not be empty");
        }
        requestIds = List.copyOf(requestIds);
        Objects.requireNonNull(requestId, "requestId");
    }

    /**
     * Returns the combined date-range bootstrap leg ({@code with_dates}): the same request IDs
     * and params, the given window, and this request's ID as the correlation ID.
     *
     * @param requestId the leg's request ID, from the caller's seeded source (upstream mints a
     *     random one)
     */
    public RequestJoin withDates(@Nullable Long start, @Nullable Long end, long tsInit,
            UUID4 requestId) {
        return new RequestJoin(requestIds, start, end, requestId, tsInit, params, this.requestId);
    }

    /** A join has no client. */
    @Override
    public @Nullable ClientId clientId() {
        return null;
    }

    /** A join has no venue. */
    @Override
    public @Nullable Venue venue() {
        return null;
    }
}
