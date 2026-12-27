// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/api.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/cache/view.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The cache as components read it: every query, and nothing that changes it. The kernel hands
 * components this view of the {@link Cache} it owns ({@code CacheApi}, {@code CacheView}).
 *
 * <p>Lookups return null when there is nothing cached. Lists are unmodifiable copies; histories
 * are newest first, and every other list is sorted.
 */
public interface CacheView {

    // -- General -------------------------------------------------------------------------------

    /**
     * A copy of the bytes stored under {@code key}, or null.
     *
     * @throws IllegalArgumentException if the key is not a valid string
     */
    byte @Nullable [] get(String key);

    /** The general store's keys, sorted. */
    List<String> generalKeys();

    // -- Currencies and instruments ------------------------------------------------------------

    @Nullable Currency currency(String code);

    /**
     * The currency for {@code code}.
     *
     * @throws IllegalStateException "currency not found in cache: {code}" if absent
     */
    Currency tryCurrency(String code);

    /** Every cached currency, sorted by code. */
    List<Currency> currencies();

    @Nullable Instrument instrument(InstrumentId instrumentId);

    /**
     * The instrument for {@code instrumentId}.
     *
     * @throws IllegalStateException "instrument not found in cache: {id}" if absent
     */
    Instrument tryInstrument(InstrumentId instrumentId);

    /** The cached instrument IDs, for {@code venue} or all when null, sorted. */
    List<InstrumentId> instrumentIds(@Nullable Venue venue);

    /** The instruments of {@code venue}, with {@code underlying} when not null, sorted by ID. */
    List<Instrument> instruments(Venue venue, @Nullable String underlying);

    /**
     * The instruments of {@code venue} whose underlying is {@code root} and whose class is
     * {@code instrumentClass}, sorted by ID: the leaves of a parent-symbol subscription.
     */
    List<Instrument> instrumentsByParent(Venue venue, String root,
            InstrumentClass instrumentClass);

    // -- Market data -----------------------------------------------------------------------------

    /**
     * The price of {@code priceType}: the latest quote's bid, ask or mid, the latest trade's
     * price ({@code LAST}), or the latest mark or index price; null when nothing is cached. A mid
     * of a quote with a sentinel side is null. See {@code docs/specs/cache.md} for the midpoint's
     * precision.
     */
    @Nullable Price price(InstrumentId instrumentId, PriceType priceType);

    @Nullable QuoteTick quote(InstrumentId instrumentId);

    /** The quote {@code index} places from the newest (0 is the latest), or null. */
    @Nullable QuoteTick quoteAtIndex(InstrumentId instrumentId, int index);

    /** The quote history, newest first, or null when none is cached. */
    @Nullable List<QuoteTick> quotes(InstrumentId instrumentId);

    int quoteCount(InstrumentId instrumentId);

    boolean hasQuotes(InstrumentId instrumentId);

    @Nullable TradeTick trade(InstrumentId instrumentId);

    @Nullable TradeTick tradeAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<TradeTick> trades(InstrumentId instrumentId);

    int tradeCount(InstrumentId instrumentId);

    boolean hasTrades(InstrumentId instrumentId);

    @Nullable Bar bar(BarType barType);

    /** The bar {@code index} places from the newest by {@code ts_event}, or null. */
    @Nullable Bar barAtIndex(BarType barType, int index);

    @Nullable List<Bar> bars(BarType barType);

    int barCount(BarType barType);

    boolean hasBars(BarType barType);

    /**
     * The cached bar types with {@code aggregationSource}, for {@code instrumentId} and
     * {@code priceType} when not null, sorted.
     */
    List<BarType> barTypes(@Nullable InstrumentId instrumentId, @Nullable PriceType priceType,
            AggregationSource aggregationSource);

    @Nullable MarkPriceUpdate markPrice(InstrumentId instrumentId);

    @Nullable MarkPriceUpdate markPriceAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<MarkPriceUpdate> markPrices(InstrumentId instrumentId);

    int markPriceCount(InstrumentId instrumentId);

    boolean hasMarkPrices(InstrumentId instrumentId);

    @Nullable IndexPriceUpdate indexPrice(InstrumentId instrumentId);

    @Nullable IndexPriceUpdate indexPriceAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<IndexPriceUpdate> indexPrices(InstrumentId instrumentId);

    int indexPriceCount(InstrumentId instrumentId);

    boolean hasIndexPrices(InstrumentId instrumentId);

    @Nullable FundingRateUpdate fundingRate(InstrumentId instrumentId);

    @Nullable FundingRateUpdate fundingRateAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<FundingRateUpdate> fundingRates(InstrumentId instrumentId);

    int fundingRateCount(InstrumentId instrumentId);

    boolean hasFundingRates(InstrumentId instrumentId);

    /**
     * The instruments with any market data cached, with or without an instrument definition,
     * sorted.
     */
    List<InstrumentId> marketDataInstrumentIds();
}
