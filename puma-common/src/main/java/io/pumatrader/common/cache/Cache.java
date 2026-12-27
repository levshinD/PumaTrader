// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/mod.rs @ 3bc9d273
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
import io.pumatrader.core.Check;
import io.pumatrader.model.types.FixedPoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The in-memory cache of instruments, currencies, the general store and market data histories
 * ({@code Cache}). Orders and positions join in step 5b. See {@code docs/specs/cache.md}.
 *
 * <p>Owned by the engine thread: the cache binds to the first thread that uses it, and an
 * assertion checks every call after that. Components read it through {@link CacheView}.
 *
 * <p>Maps here are read by key only. Every list query sorts its result, so no hash order reaches
 * a caller.
 */
public final class Cache implements CacheView {

    /** The general store's key prefix reserved for position OMS metadata. */
    static final String POSITION_OMS_KEY_PREFIX = "position_oms:";

    private final CacheConfig config;
    private final Map<String, byte[]> general = new HashMap<>();
    private final Map<String, Currency> currencies = new HashMap<>();
    private final Map<InstrumentId, Instrument> instruments = new HashMap<>();
    private final Map<InstrumentId, BoundedDeque<QuoteTick>> quotes = new HashMap<>();
    private final Map<InstrumentId, BoundedDeque<TradeTick>> trades = new HashMap<>();
    private final Map<InstrumentId, BoundedDeque<MarkPriceUpdate>> markPrices = new HashMap<>();
    private final Map<InstrumentId, BoundedDeque<IndexPriceUpdate>> indexPrices = new HashMap<>();
    private final Map<InstrumentId, BoundedDeque<FundingRateUpdate>> fundingRates =
            new HashMap<>();
    private final Map<BarType, BoundedDeque<Bar>> bars = new HashMap<>();
    private @Nullable Thread owner;

    /** A cache with the {@linkplain CacheConfig#defaults() default configuration}. */
    public Cache() {
        this(CacheConfig.defaults());
    }

    public Cache(CacheConfig config) {
        this.config = config;
    }

    public CacheConfig config() {
        return config;
    }

    // -- Lifecycle -------------------------------------------------------------------------------

    /**
     * Clears the general store and all market data, and with
     * {@link CacheConfig#dropInstrumentsOnReset} also currencies and instruments.
     */
    public void reset() {
        checkThread();
        general.clear();
        quotes.clear();
        trades.clear();
        markPrices.clear();
        indexPrices.clear();
        fundingRates.clear();
        bars.clear();
        if (config.dropInstrumentsOnReset()) {
            currencies.clear();
            instruments.clear();
        }
    }

    /** Resets the cache. With a database (phase 6) this also closes it. */
    public void dispose() {
        reset();
    }

    // -- General store ---------------------------------------------------------------------------

    /**
     * Stores a copy of {@code value} under {@code key}.
     *
     * @throws IllegalArgumentException if the key is not a valid string, the value is empty, or
     *     the key has the reserved prefix {@value #POSITION_OMS_KEY_PREFIX}
     */
    public void add(String key, byte[] value) {
        checkThread();
        Check.validStringUtf8(key, "key");
        Check.predicateFalse(value.length == 0, "value");
        if (key.startsWith(POSITION_OMS_KEY_PREFIX)) {
            throw new IllegalArgumentException("Cache key prefix " + POSITION_OMS_KEY_PREFIX
                    + " is reserved for position OMS metadata");
        }
        general.put(key, value.clone());
    }

    @Override
    public byte @Nullable [] get(String key) {
        checkThread();
        Check.validStringUtf8(key, "key");
        byte[] value = general.get(key);
        return value == null ? null : value.clone();
    }

    @Override
    public List<String> generalKeys() {
        checkThread();
        return sorted(general.keySet(), Comparator.naturalOrder());
    }

    // -- Currencies and instruments --------------------------------------------------------------

    /** Adds a currency; a code already cached keeps its first definition. */
    public void addCurrency(Currency currency) {
        checkThread();
        currencies.putIfAbsent(currency.code(), currency);
    }

    /**
     * Adds an instrument and its base, quote, settlement and strike currencies, replacing any
     * instrument with the same ID.
     */
    public void addInstrument(Instrument instrument) {
        checkThread();
        instrument.baseCurrency().ifPresent(this::addCurrency);
        addCurrency(instrument.quoteCurrency());
        addCurrency(instrument.settlementCurrency());
        instrument.strikeCurrency().ifPresent(this::addCurrency);
        instruments.put(instrument.id(), instrument);
    }

    @Override
    public @Nullable Currency currency(String code) {
        checkThread();
        return currencies.get(code);
    }

    @Override
    public Currency tryCurrency(String code) {
        Currency currency = currency(code);
        if (currency == null) {
            throw new IllegalStateException("currency not found in cache: " + code);
        }
        return currency;
    }

    @Override
    public List<Currency> currencies() {
        checkThread();
        return sorted(currencies.values(), Comparator.comparing(Currency::code));
    }

    @Override
    public @Nullable Instrument instrument(InstrumentId instrumentId) {
        checkThread();
        return instruments.get(instrumentId);
    }

    @Override
    public Instrument tryInstrument(InstrumentId instrumentId) {
        Instrument instrument = instrument(instrumentId);
        if (instrument == null) {
            throw new IllegalStateException("instrument not found in cache: " + instrumentId);
        }
        return instrument;
    }

    @Override
    public List<InstrumentId> instrumentIds(@Nullable Venue venue) {
        checkThread();
        List<InstrumentId> ids = new ArrayList<>();
        for (InstrumentId id : instruments.keySet()) {
            if (venue == null || id.venue().equals(venue)) {
                ids.add(id);
            }
        }
        ids.sort(Comparator.naturalOrder());
        return Collections.unmodifiableList(ids);
    }

    @Override
    public List<Instrument> instruments(Venue venue, @Nullable String underlying) {
        checkThread();
        Optional<String> wanted = Optional.ofNullable(underlying);
        return instrumentsWhere(i -> i.id().venue().equals(venue)
                && (wanted.isEmpty() || i.underlying().equals(wanted)));
    }

    @Override
    public List<Instrument> instrumentsByParent(Venue venue, String root,
            InstrumentClass instrumentClass) {
        checkThread();
        Optional<String> wanted = Optional.of(root);
        return instrumentsWhere(i -> i.id().venue().equals(venue)
                && i.underlying().equals(wanted) && i.instrumentClass() == instrumentClass);
    }

    private List<Instrument> instrumentsWhere(Predicate<Instrument> predicate) {
        List<Instrument> found = new ArrayList<>();
        for (Instrument instrument : instruments.values()) {
            if (predicate.test(instrument)) {
                found.add(instrument);
            }
        }
        found.sort(Comparator.comparing(Instrument::id));
        return Collections.unmodifiableList(found);
    }

    // -- Market data: adding ---------------------------------------------------------------------

    /** Adds the newest quote for its instrument, with no timestamp check. */
    public void addQuote(QuoteTick quote) {
        checkThread();
        history(quotes, quote.instrumentId(), config.dataCapacity()).pushFront(quote);
    }

    /**
     * Adds quotes in order.
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public void addQuotes(List<QuoteTick> quotes) {
        checkNotEmpty(quotes, "quotes");
        for (QuoteTick quote : quotes) {
            addQuote(quote);
        }
    }

    /** Adds the newest trade for its instrument, with no timestamp check. */
    public void addTrade(TradeTick trade) {
        checkThread();
        history(trades, trade.instrumentId(), config.dataCapacity()).pushFront(trade);
    }

    /**
     * Adds trades in order.
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public void addTrades(List<TradeTick> trades) {
        checkNotEmpty(trades, "trades");
        for (TradeTick trade : trades) {
            addTrade(trade);
        }
    }

    public void addMarkPrice(MarkPriceUpdate markPrice) {
        checkThread();
        history(markPrices, markPrice.instrumentId(), config.dataCapacity()).pushFront(markPrice);
    }

    public void addIndexPrice(IndexPriceUpdate indexPrice) {
        checkThread();
        history(indexPrices, indexPrice.instrumentId(), config.dataCapacity())
                .pushFront(indexPrice);
    }

    public void addFundingRate(FundingRateUpdate fundingRate) {
        checkThread();
        history(fundingRates, fundingRate.instrumentId(), config.dataCapacity())
                .pushFront(fundingRate);
    }

    /**
     * Adds funding rates in order.
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public void addFundingRates(List<FundingRateUpdate> fundingRates) {
        checkNotEmpty(fundingRates, "funding_rates");
        for (FundingRateUpdate fundingRate : fundingRates) {
            addFundingRate(fundingRate);
        }
    }

    /**
     * Adds a bar: a bar newer than the latest (by {@code ts_event}) is pushed, an older one is
     * skipped, and one with the same {@code ts_event} replaces the latest for a time bar and is
     * pushed for any other aggregation ({@code insert_bar}).
     */
    public void addBar(Bar bar) {
        checkThread();
        BoundedDeque<Bar> history = history(bars, bar.barType(), config.barCapacity());
        Bar front = history.front();
        if (front == null || bar.tsEvent() > front.tsEvent()) {
            history.pushFront(bar);
        } else if (bar.tsEvent() == front.tsEvent()) {
            if (bar.barType().spec().isTimeAggregated()) {
                history.replaceFront(bar);
            } else {
                history.pushFront(bar);
            }
        }
    }

    /**
     * Adds bars in order, as {@link #addBar}.
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public void addBars(List<Bar> bars) {
        checkNotEmpty(bars, "bars");
        for (Bar bar : bars) {
            addBar(bar);
        }
    }

    /**
     * Adds a historical bar at its place by {@code ts_event}, so older history fills in behind
     * the latest; a time bar with the same {@code ts_event} as a cached one replaces it
     * ({@code insert_bar_historical}).
     */
    public void addBarHistorical(Bar bar) {
        checkThread();
        BoundedDeque<Bar> history = history(bars, bar.barType(), config.barCapacity());
        int index = history.partitionPoint(cached -> cached.tsEvent() > bar.tsEvent());
        Bar atIndex = history.peek(index);
        if (bar.barType().spec().isTimeAggregated() && atIndex != null
                && atIndex.tsEvent() == bar.tsEvent()) {
            history.replace(index, bar);
        } else {
            history.insert(index, bar);
        }
    }

    // -- Market data: queries --------------------------------------------------------------------

    @Override
    public @Nullable Price price(InstrumentId instrumentId, PriceType priceType) {
        return switch (priceType) {
            case BID -> {
                QuoteTick quote = quote(instrumentId);
                yield quote == null ? null : quote.bidPrice();
            }
            case ASK -> {
                QuoteTick quote = quote(instrumentId);
                yield quote == null ? null : quote.askPrice();
            }
            case MID -> {
                QuoteTick quote = quote(instrumentId);
                yield quote == null ? null : mid(quote.bidPrice(), quote.askPrice());
            }
            case LAST -> {
                TradeTick trade = trade(instrumentId);
                yield trade == null ? null : trade.price();
            }
            case MARK -> {
                MarkPriceUpdate mark = markPrice(instrumentId);
                yield mark == null ? null : mark.value();
            }
            case INDEX -> {
                IndexPriceUpdate index = indexPrice(instrumentId);
                yield index == null ? null : index.value();
            }
        };
    }

    /**
     * The midpoint of a quote ({@code Cache::price} for {@code Mid}): null for a sentinel side;
     * below precision 9, the exact midpoint at one more decimal; at precision 9, the midpoint at
     * precision 9 rounded half to even.
     */
    static @Nullable Price mid(Price bid, Price ask) {
        if (bid.isUndefined() || bid.isError() || ask.isUndefined() || ask.isError()) {
            return null;
        }
        int precision = bid.precision();
        long bidRaw = bid.raw();
        long askRaw = ask.raw();
        // sum = bid + ask = 2 * half + rem, computed so that no long overflows
        int rem = (int) ((bidRaw & 1) + (askRaw & 1));
        long half = (bidRaw >> 1) + (askRaw >> 1) + (rem >> 1);
        if (precision < FixedPoint.FIXED_PRECISION) {
            // Both raws are multiples of 10 here, so the sum is even and the half exact.
            return Price.fromRaw(half, precision + 1);
        }
        long raw = half;
        if (rem == 1) {
            // An odd sum: Rust's sum / 2 truncates toward zero, then rounds half to even.
            boolean negative = half < 0;
            long truncated = negative ? half + 1 : half;
            raw = (truncated & 1) == 0 ? truncated : truncated + (negative ? -1 : 1);
        }
        if (raw < Price.RAW_MIN || raw > Price.RAW_MAX) {
            return null;
        }
        return Price.fromRaw(raw, precision);
    }

    @Override
    public @Nullable QuoteTick quote(InstrumentId instrumentId) {
        return front(quotes.get(instrumentId));
    }

    @Override
    public @Nullable QuoteTick quoteAtIndex(InstrumentId instrumentId, int index) {
        return at(quotes.get(instrumentId), index);
    }

    @Override
    public @Nullable List<QuoteTick> quotes(InstrumentId instrumentId) {
        return list(quotes.get(instrumentId));
    }

    @Override
    public int quoteCount(InstrumentId instrumentId) {
        return count(quotes.get(instrumentId));
    }

    @Override
    public boolean hasQuotes(InstrumentId instrumentId) {
        return quoteCount(instrumentId) > 0;
    }

    @Override
    public @Nullable TradeTick trade(InstrumentId instrumentId) {
        return front(trades.get(instrumentId));
    }

    @Override
    public @Nullable TradeTick tradeAtIndex(InstrumentId instrumentId, int index) {
        return at(trades.get(instrumentId), index);
    }

    @Override
    public @Nullable List<TradeTick> trades(InstrumentId instrumentId) {
        return list(trades.get(instrumentId));
    }

    @Override
    public int tradeCount(InstrumentId instrumentId) {
        return count(trades.get(instrumentId));
    }

    @Override
    public boolean hasTrades(InstrumentId instrumentId) {
        return tradeCount(instrumentId) > 0;
    }

    @Override
    public @Nullable Bar bar(BarType barType) {
        return front(bars.get(barType));
    }

    @Override
    public @Nullable Bar barAtIndex(BarType barType, int index) {
        return at(bars.get(barType), index);
    }

    @Override
    public @Nullable List<Bar> bars(BarType barType) {
        return list(bars.get(barType));
    }

    @Override
    public int barCount(BarType barType) {
        return count(bars.get(barType));
    }

    @Override
    public boolean hasBars(BarType barType) {
        return barCount(barType) > 0;
    }

    @Override
    public List<BarType> barTypes(@Nullable InstrumentId instrumentId,
            @Nullable PriceType priceType, AggregationSource aggregationSource) {
        checkThread();
        List<BarType> found = new ArrayList<>();
        for (BarType barType : bars.keySet()) {
            if (barType.aggregationSource() == aggregationSource
                    && (instrumentId == null || barType.instrumentId().equals(instrumentId))
                    && (priceType == null || barType.spec().priceType() == priceType)) {
                found.add(barType);
            }
        }
        found.sort(Comparator.naturalOrder());
        return Collections.unmodifiableList(found);
    }

    @Override
    public @Nullable MarkPriceUpdate markPrice(InstrumentId instrumentId) {
        return front(markPrices.get(instrumentId));
    }

    @Override
    public @Nullable MarkPriceUpdate markPriceAtIndex(InstrumentId instrumentId, int index) {
        return at(markPrices.get(instrumentId), index);
    }

    @Override
    public @Nullable List<MarkPriceUpdate> markPrices(InstrumentId instrumentId) {
        return list(markPrices.get(instrumentId));
    }

    @Override
    public int markPriceCount(InstrumentId instrumentId) {
        return count(markPrices.get(instrumentId));
    }

    @Override
    public boolean hasMarkPrices(InstrumentId instrumentId) {
        return markPriceCount(instrumentId) > 0;
    }

    @Override
    public @Nullable IndexPriceUpdate indexPrice(InstrumentId instrumentId) {
        return front(indexPrices.get(instrumentId));
    }

    @Override
    public @Nullable IndexPriceUpdate indexPriceAtIndex(InstrumentId instrumentId, int index) {
        return at(indexPrices.get(instrumentId), index);
    }

    @Override
    public @Nullable List<IndexPriceUpdate> indexPrices(InstrumentId instrumentId) {
        return list(indexPrices.get(instrumentId));
    }

    @Override
    public int indexPriceCount(InstrumentId instrumentId) {
        return count(indexPrices.get(instrumentId));
    }

    @Override
    public boolean hasIndexPrices(InstrumentId instrumentId) {
        return indexPriceCount(instrumentId) > 0;
    }

    @Override
    public @Nullable FundingRateUpdate fundingRate(InstrumentId instrumentId) {
        return front(fundingRates.get(instrumentId));
    }

    @Override
    public @Nullable FundingRateUpdate fundingRateAtIndex(InstrumentId instrumentId, int index) {
        return at(fundingRates.get(instrumentId), index);
    }

    @Override
    public @Nullable List<FundingRateUpdate> fundingRates(InstrumentId instrumentId) {
        return list(fundingRates.get(instrumentId));
    }

    @Override
    public int fundingRateCount(InstrumentId instrumentId) {
        return count(fundingRates.get(instrumentId));
    }

    @Override
    public boolean hasFundingRates(InstrumentId instrumentId) {
        return fundingRateCount(instrumentId) > 0;
    }

    @Override
    public List<InstrumentId> marketDataInstrumentIds() {
        checkThread();
        TreeSet<InstrumentId> ids = new TreeSet<>();
        ids.addAll(quotes.keySet());
        ids.addAll(trades.keySet());
        ids.addAll(markPrices.keySet());
        ids.addAll(indexPrices.keySet());
        ids.addAll(fundingRates.keySet());
        for (BarType barType : bars.keySet()) {
            ids.add(barType.instrumentId());
        }
        return List.copyOf(ids);
    }

    @Override
    public String toString() {
        return "Cache(instruments=" + instruments.size() + ", currencies=" + currencies.size()
                + ")";
    }

    // -- Helpers ---------------------------------------------------------------------------------

    private static <K, V> BoundedDeque<V> history(Map<K, BoundedDeque<V>> map, K key,
            int capacity) {
        BoundedDeque<V> history = map.get(key);
        if (history == null) {
            history = new BoundedDeque<>(capacity);
            map.put(key, history);
        }
        return history;
    }

    private <V> @Nullable V front(@Nullable BoundedDeque<V> history) {
        checkThread();
        return history == null ? null : history.front();
    }

    private <V> @Nullable V at(@Nullable BoundedDeque<V> history, int index) {
        checkThread();
        return history == null ? null : history.peek(index);
    }

    private <V> @Nullable List<V> list(@Nullable BoundedDeque<V> history) {
        checkThread();
        return history == null ? null : history.toList();
    }

    private int count(@Nullable BoundedDeque<?> history) {
        checkThread();
        return history == null ? 0 : history.size();
    }

    private static void checkNotEmpty(List<?> list, String param) {
        if (list.isEmpty()) {
            throw new IllegalArgumentException("the '" + param + "' list was empty");
        }
    }

    private static <T> List<T> sorted(java.util.Collection<T> values,
            Comparator<? super T> order) {
        List<T> list = new ArrayList<>(values);
        list.sort(order);
        return Collections.unmodifiableList(list);
    }

    private void checkThread() {
        assert onOwnerThread() : "Cache is owned by " + owner + ", called from "
                + Thread.currentThread();
    }

    private boolean onOwnerThread() {
        Thread current = Thread.currentThread();
        if (owner == null) {
            owner = current;
        }
        return owner == current;
    }
}
