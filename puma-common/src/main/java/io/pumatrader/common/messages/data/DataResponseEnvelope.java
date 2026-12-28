// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
package io.pumatrader.common.messages.data;

import io.pumatrader.core.UUID4;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A response as delivered to the requester ({@code DataResponseEnvelope}).
 *
 * <p>A terminal envelope may carry no payload, as when a request fails before returning data. A
 * failure reason always completes the request.
 *
 * @param correlationId the root request ID
 * @param response the payload, or {@code null}
 * @param completed whether this is the request's last envelope
 * @param subCorrelationId the source child request, if any; the root ID is unchanged
 * @param failureReason why the request failed, or {@code null}
 */
public record DataResponseEnvelope(
        UUID4 correlationId,
        @Nullable DataResponse response,
        boolean completed,
        @Nullable UUID4 subCorrelationId,
        @Nullable String failureReason) {

    /**
     * Completes a request with a failure reason, and checks a payload-free envelope completes.
     *
     * @throws IllegalArgumentException if there is no payload and the request is not complete
     */
    public DataResponseEnvelope {
        Objects.requireNonNull(correlationId, "correlationId");
        completed = completed || failureReason != null;
        if (response == null && !completed) {
            throw new IllegalArgumentException(
                    "a payload-free response must complete its request");
        }
    }

    /** Wraps a payload; the root ID is the payload's correlation ID. */
    public static DataResponseEnvelope of(DataResponse response, boolean completed,
            @Nullable UUID4 subCorrelationId) {
        return new DataResponseEnvelope(response.correlationId(), response, completed,
                subCorrelationId, null);
    }

    /** Completes a request without a payload; a reason marks it failed. */
    public static DataResponseEnvelope terminal(UUID4 correlationId,
            @Nullable String failureReason) {
        return new DataResponseEnvelope(correlationId, null, true, null, failureReason);
    }

    /** Returns this envelope with another root ID, keeping the payload's correlation ID. */
    public DataResponseEnvelope withCorrelationId(UUID4 correlationId) {
        return new DataResponseEnvelope(correlationId, response, completed, subCorrelationId,
                failureReason);
    }

    /** Returns this envelope completed as failed, keeping the payload. */
    public DataResponseEnvelope withFailure(String reason) {
        return new DataResponseEnvelope(correlationId, response, true, subCorrelationId,
                Objects.requireNonNull(reason, "reason"));
    }
}
