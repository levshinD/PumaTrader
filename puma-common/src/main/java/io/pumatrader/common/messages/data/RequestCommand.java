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
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A request for historical data ({@code RequestCommand}). */
public sealed interface RequestCommand extends DataCommand
        permits RequestInstrument, RequestInstruments, RequestQuotes, RequestTrades,
                RequestFundingRates, RequestBars, RequestJoin {

    /** The request ID; responses carry it as their correlation ID. */
    UUID4 requestId();

    /**
     * Checks a request's optional limit ({@code NonZeroUsize}).
     *
     * @throws IllegalArgumentException if it is not positive
     */
    static void checkLimit(@Nullable Integer limit) {
        if (limit != null && limit <= 0) {
            throw new IllegalArgumentException("invalid `limit`, was " + limit
                    + ": must be positive");
        }
    }

    /** The venue of the first instrument ({@code first_venue}). */
    static Venue firstVenue(List<InstrumentId> instrumentIds) {
        return instrumentIds.getFirst().venue();
    }
}
