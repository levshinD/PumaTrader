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

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientId;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.ToLongFunction;
import org.jspecify.annotations.Nullable;

/** A response to a {@link RequestCommand} ({@code DataResponse}). */
public sealed interface DataResponse
        permits InstrumentResponse, InstrumentsResponse, QuotesResponse, TradesResponse,
                FundingRatesResponse, BarsResponse {

    /** The ID of the request this answers. */
    UUID4 correlationId();

    /** The client that answered. */
    ClientId clientId();

    /** The window's start, UNIX nanoseconds, or {@code null} for unbounded. */
    @Nullable Long start();

    /** The window's end, UNIX nanoseconds, or {@code null} for unbounded. */
    @Nullable Long end();

    /** UNIX timestamp (nanoseconds) when the response was created. */
    long tsInit();

    /** Adapter parameters, if any. */
    @Nullable Params params();

    /** The response kind, as upstream names it ({@code kind}). */
    default String kind() {
        return switch (this) {
            case InstrumentResponse r -> "Instrument";
            case InstrumentsResponse r -> "Instruments";
            case QuotesResponse r -> "Quotes";
            case TradesResponse r -> "Trades";
            case FundingRatesResponse r -> "FundingRates";
            case BarsResponse r -> "Bars";
        };
    }

    /** The number of rows, or empty for a single instrument ({@code record_count}). */
    default OptionalInt recordCount() {
        return switch (this) {
            case InstrumentResponse r -> OptionalInt.empty();
            case InstrumentsResponse r -> OptionalInt.of(r.data().size());
            case QuotesResponse r -> OptionalInt.of(r.data().size());
            case TradesResponse r -> OptionalInt.of(r.data().size());
            case FundingRatesResponse r -> OptionalInt.of(r.data().size());
            case BarsResponse r -> OptionalInt.of(r.data().size());
        };
    }

    /**
     * Returns this response with its rows trimmed to the window ({@code trim_to_bounds}): from the
     * first row with {@code tsInit >= start} to the last with {@code tsInit <= end}, without
     * sorting. Returns this response if nothing is trimmed.
     */
    default DataResponse trimToBounds() {
        return switch (this) {
            case InstrumentResponse r -> r;
            case InstrumentsResponse r -> r.withData(trim(r.data(), r.start(), r.end(),
                    i -> i.tsInit()));
            case QuotesResponse r -> r.withData(trim(r.data(), r.start(), r.end(),
                    q -> q.tsInit()));
            case TradesResponse r -> r.withData(trim(r.data(), r.start(), r.end(),
                    t -> t.tsInit()));
            case FundingRatesResponse r -> r.withData(trim(r.data(), r.start(), r.end(),
                    f -> f.tsInit()));
            case BarsResponse r -> r.withData(trim(r.data(), r.start(), r.end(),
                    b -> b.tsInit()));
        };
    }

    /**
     * Returns the rows in the window ({@code range_for_bounds}), or {@code rows} itself if all
     * are in it.
     */
    static <T> List<T> trim(List<T> rows, @Nullable Long start, @Nullable Long end,
            ToLongFunction<T> tsInit) {
        int first = 0;
        if (start != null) {
            first = rows.size();
            for (int i = 0; i < rows.size(); i++) {
                if (tsInit.applyAsLong(rows.get(i)) >= start) {
                    first = i;
                    break;
                }
            }
        }
        int last = rows.size();
        if (end != null) {
            last = 0;
            for (int i = rows.size() - 1; i >= 0; i--) {
                if (tsInit.applyAsLong(rows.get(i)) <= end) {
                    last = i + 1;
                    break;
                }
            }
        }
        last = Math.max(last, first);
        if (first == 0 && last == rows.size()) {
            return rows;
        }
        return List.copyOf(rows.subList(first, last));
    }
}
