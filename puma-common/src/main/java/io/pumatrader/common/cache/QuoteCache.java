// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/quote.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The last quote per instrument, for adapters whose venue sends partial quote updates
 * ({@code QuoteCache}). {@link #process} merges an update with the cached quote.
 */
public final class QuoteCache {

    private final Map<InstrumentId, QuoteTick> quotes = new HashMap<>();

    /** The cached quote for {@code instrumentId}, or null. */
    public @Nullable QuoteTick get(InstrumentId instrumentId) {
        return quotes.get(instrumentId);
    }

    /** Caches a quote, returning the one it replaces, or null. */
    public @Nullable QuoteTick insert(InstrumentId instrumentId, QuoteTick quote) {
        return quotes.put(instrumentId, quote);
    }

    /** Removes the cached quote, returning it, or null. */
    public @Nullable QuoteTick remove(InstrumentId instrumentId) {
        return quotes.remove(instrumentId);
    }

    public boolean contains(InstrumentId instrumentId) {
        return quotes.containsKey(instrumentId);
    }

    public int size() {
        return quotes.size();
    }

    public boolean isEmpty() {
        return quotes.isEmpty();
    }

    public void clear() {
        quotes.clear();
    }

    /**
     * Builds a quote from an update, taking each missing field (null) from the cached quote, then
     * caches it.
     *
     * @throws IllegalStateException "Cannot process partial quote for {id}: missing {field} and
     *     no cached value" when a field is missing and nothing is cached
     */
    public QuoteTick process(InstrumentId instrumentId, @Nullable Price bidPrice,
            @Nullable Price askPrice, @Nullable Quantity bidSize, @Nullable Quantity askSize,
            long tsEvent, long tsInit) {
        QuoteTick cached = quotes.get(instrumentId);
        QuoteTick quote = new QuoteTick(instrumentId,
                resolve(bidPrice, cached == null ? null : cached.bidPrice(), instrumentId,
                        "bid_price"),
                resolve(askPrice, cached == null ? null : cached.askPrice(), instrumentId,
                        "ask_price"),
                resolve(bidSize, cached == null ? null : cached.bidSize(), instrumentId,
                        "bid_size"),
                resolve(askSize, cached == null ? null : cached.askSize(), instrumentId,
                        "ask_size"),
                tsEvent, tsInit);
        quotes.put(instrumentId, quote);
        return quote;
    }

    private static <T> T resolve(@Nullable T value, @Nullable T cached, InstrumentId instrumentId,
            String field) {
        if (value != null) {
            return value;
        }
        if (cached != null) {
            return cached;
        }
        throw new IllegalStateException("Cannot process partial quote for " + instrumentId
                + ": missing " + field + " and no cached value");
    }
}
