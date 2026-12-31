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

import io.pumatrader.core.Check;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderException;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The in-memory cache of instruments, currencies, the general store, market data histories,
 * orders and positions, with the index the engines query ({@code Cache}). See
 * {@code docs/specs/cache.md}.
 *
 * <p>Owned by the engine thread: the cache binds to the first thread that uses it, and an
 * assertion checks every call after that. Components read it through {@link CacheView}.
 *
 * <p>Maps here are read by key only. Every list query sorts its result, so no hash order reaches
 * a caller. Orders and positions are returned as the cached instances; only the cache changes
 * them, through {@link #updateOrder} and {@link #updatePositionFromFill}.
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
    private final Map<ClientOrderId, MutableOrder> orders = new HashMap<>();
    private final Map<OrderListId, OrderList> orderLists = new HashMap<>();
    private final Map<PositionId, MutablePosition> positions = new HashMap<>();
    private final TreeSet<ClientId> externalDataClients = new TreeSet<>();
    /** Package-private so the tests can check it, as upstream's tests read {@code cache.index}. */
    final CacheIndex index = new CacheIndex();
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
     * Clears the general store, market data, orders, order lists, positions and the index, and
     * with {@link CacheConfig#dropInstrumentsOnReset} also currencies and instruments. External data
     * clients are kept, as upstream.
     */
    public void reset() {
        checkThread();
        general.clear();
        orders.clear();
        orderLists.clear();
        positions.clear();
        index.clear();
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

    // -- External data clients -------------------------------------------------------------------

    /**
     * Marks {@code clientId} as an external data client: one that routes identifier lists itself,
     * so the actor's routing checks let its lists through.
     */
    public void addExternalDataClient(ClientId clientId) {
        checkThread();
        externalDataClients.add(Objects.requireNonNull(clientId, "clientId"));
    }

    @Override
    public boolean isExternalDataClient(ClientId clientId) {
        checkThread();
        return externalDataClients.contains(clientId);
    }

    @Override
    public boolean hasExternalDataClients() {
        checkThread();
        return !externalDataClients.isEmpty();
    }

    @Override
    public List<ClientId> externalDataClients() {
        checkThread();
        return List.copyOf(externalDataClients);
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

    // -- Orders ----------------------------------------------------------------------------------

    /**
     * Adds an order and indexes it ({@code add_order}).
     *
     * <p>With {@code replaceExisting}, an order already cached under the same client order ID is
     * replaced: its index entries that the new state no longer has are removed first.
     *
     * @param positionId the position the order belongs to, or null
     * @param clientId the execution client that handles the order, or null
     * @throws IllegalArgumentException if the order is cached and {@code replaceExisting} is false
     * @throws VenueOrderIdOwnershipException if one of the order's venue order IDs belongs to
     *     another order; nothing changes
     */
    public void addOrder(MutableOrder order, @Nullable PositionId positionId,
            @Nullable ClientId clientId, boolean replaceExisting) {
        checkThread();
        ClientOrderId clientOrderId = order.clientOrderId();
        if (!replaceExisting && orders.containsKey(clientOrderId)) {
            throw new IllegalArgumentException("the 'client_order_id' key " + clientOrderId
                    + " was already in the 'orders' map");
        }
        InstrumentId instrumentId = order.instrumentId();
        Venue venue = instrumentId.venue();
        StrategyId strategyId = order.strategyId();
        Order old = orders.get(clientOrderId);

        indexOrderVenueIds(order, old != null);
        if (old != null) {
            clearReplacedOrderIndexes(old, order, positionId);
        }
        index.orders.add(clientOrderId);
        indexOrderStatus(order);
        index.orderStrategy.put(clientOrderId, strategyId);
        index.strategies.add(strategyId);
        CacheIndex.bucket(index.venueOrders, venue).add(clientOrderId);
        CacheIndex.bucket(index.instrumentOrders, instrumentId).add(clientOrderId);
        CacheIndex.bucket(index.strategyOrders, strategyId).add(clientOrderId);
        AccountId accountId = order.accountId();
        if (accountId != null) {
            CacheIndex.bucket(index.accountOrders, accountId).add(clientOrderId);
        }
        ExecAlgorithmId execAlgorithmId = order.execAlgorithmId();
        if (execAlgorithmId != null) {
            index.execAlgorithms.add(execAlgorithmId);
            CacheIndex.bucket(index.execAlgorithmOrders, execAlgorithmId).add(clientOrderId);
        }
        ClientOrderId execSpawnId = order.execSpawnId();
        if (execSpawnId != null) {
            CacheIndex.bucket(index.execSpawnOrders, execSpawnId).add(clientOrderId);
        }
        if (positionId != null) {
            indexPositionIdInMemory(positionId, venue, clientOrderId, strategyId);
        }
        if (clientId != null) {
            index.orderClient.put(clientOrderId, clientId);
        }
        orders.put(clientOrderId, order);
    }

    /**
     * Applies an order event to its cached order and refreshes the index ({@code update_order}).
     * The order is found by the event's client order ID or, failing that, by its venue order ID.
     *
     * @return the updated order
     * @throws OrderException if no cached order matches, or the order cannot apply the event; the
     *     order is then unchanged
     * @throws VenueOrderIdOwnershipException if the event would give the order a venue order ID
     *     another order owns; nothing changes
     */
    public MutableOrder updateOrder(OrderEvent event) {
        checkThread();
        ClientOrderId eventClientOrderId = event.clientOrderId();
        ClientOrderId clientOrderId = eventClientOrderId;
        if (!orders.containsKey(eventClientOrderId)) {
            VenueOrderId venueOrderId = event.venueOrderId();
            ClientOrderId owner = venueOrderId == null ? null
                    : index.venueOrderIds.get(venueOrderId);
            if (owner == null) {
                throw OrderException.notFound(eventClientOrderId);
            }
            clientOrderId = owner;
        }
        MutableOrder order = orders.get(clientOrderId);
        if (order == null) {
            throw OrderException.notFound(clientOrderId);
        }
        // Upstream applies the event to a copy, checks the copy's venue order ID, then commits. A
        // Java order applies in place and is unchanged when apply throws, so the ID the event
        // will leave on the order is checked first instead.
        VenueOrderId resulting = venueOrderIdAfter(order, event);
        if (resulting != null) {
            validateVenueOrderIdOwnership(clientOrderId, resulting);
        }
        order.apply(event);
        assert Objects.equals(order.venueOrderId(), resulting)
                : "venue order ID after " + event.typeName() + " was " + order.venueOrderId()
                        + ", expected " + resulting;
        // A fill void re-routes hedging position links upstream; hedging flips arrive with the
        // execution engine in phase 3, and without one there is nothing to re-route.
        refreshOrder(order);
        return order;
    }

    /**
     * Replaces the cached order with the same client order ID, keeping its index up to date
     * ({@code replace_order}). The order may be a new instance or the cached one, changed: a new
     * position ID moves the order's position link when that position is cached.
     *
     * @throws VenueOrderIdOwnershipException if the order's venue order ID belongs to another
     *     order; nothing changes
     */
    public void replaceOrder(MutableOrder order) {
        checkThread();
        ClientOrderId clientOrderId = order.clientOrderId();
        VenueOrderId venueOrderId = order.venueOrderId();
        if (venueOrderId != null) {
            validateVenueOrderIdOwnership(clientOrderId, venueOrderId);
        }
        Order prior = orders.put(clientOrderId, order);
        // Upstream compares with the replaced snapshot's position ID. A caller may pass back the
        // cached instance itself, already changed, so the index's link stands in for it then.
        PositionId priorPositionId = prior == null ? null
                : isSameInstance(prior, order) ? index.orderPosition.get(clientOrderId)
                : prior.positionId();
        Venue priorVenue = (prior == null ? order : prior).instrumentId().venue();
        // Upstream resolves a hedging flip's destination here (replacement_order_position_id);
        // without hedging flips (phase 3) that is the order's own position ID.
        PositionId positionId = order.positionId();
        if (positionId != null && !positionId.equals(priorPositionId)
                && positions.containsKey(positionId)) {
            PositionId indexed = index.orderPosition.get(clientOrderId);
            if (indexed != null && !indexed.equals(positionId)
                    && !positions.containsKey(indexed)) {
                removeReplacedOrderPositionMembership(clientOrderId, indexed, priorVenue);
            }
            indexOrderPosition(clientOrderId, positionId);
        }
        refreshOrder(order);
    }

    /**
     * Whether {@code a} is the instance {@code b}: an order equals another order with the same
     * client order ID, but the snapshot a replacement compares with is gone only when the caller
     * passed back the cached instance itself. The answer never depends on an identity hash.
     */
    @SuppressWarnings("ReferenceEquality")
    private static boolean isSameInstance(Order a, Order b) {
        return a == b;
    }

    /**
     * Maps a client order ID to a venue order ID and back ({@code add_venue_order_id}).
     *
     * @param overwrite whether the client order may move to a different venue order ID
     * @throws VenueOrderIdOwnershipException if another order owns the venue order ID
     * @throws IllegalArgumentException if the client order has a different venue order ID and
     *     {@code overwrite} is false
     */
    public void addVenueOrderId(ClientOrderId clientOrderId, VenueOrderId venueOrderId,
            boolean overwrite) {
        checkThread();
        validateVenueOrderIdOwnership(clientOrderId, venueOrderId);
        VenueOrderId existing = index.clientOrderIds.get(clientOrderId);
        if (existing != null && !overwrite && !existing.equals(venueOrderId)) {
            throw new IllegalArgumentException("Existing " + existing + " for " + clientOrderId
                    + " did not match the given " + venueOrderId);
        }
        index.clientOrderIds.put(clientOrderId, venueOrderId);
        index.venueOrderIds.put(venueOrderId, clientOrderId);
    }

    /**
     * Registers {@code venueOrderId} as an alias of the client order without moving its current
     * venue order ID ({@code index_venue_order_id}). Mass status reports use this to register
     * superseded venue order IDs; the current one is set only when the order has none.
     *
     * @throws VenueOrderIdOwnershipException if another order owns the venue order ID
     */
    public void indexVenueOrderId(ClientOrderId clientOrderId, VenueOrderId venueOrderId) {
        checkThread();
        validateVenueOrderIdOwnership(clientOrderId, venueOrderId);
        index.venueOrderIds.put(venueOrderId, clientOrderId);
        index.clientOrderIds.putIfAbsent(clientOrderId, venueOrderId);
    }

    /**
     * Marks an order as pending cancel locally ({@code update_order_pending_cancel_local}). The
     * mark clears when the order closes, or when its cancel is denied or rejected with no cancel
     * left pending.
     */
    public void updateOrderPendingCancelLocal(Order order) {
        checkThread();
        index.ordersPendingCancel.add(order.clientOrderId());
    }

    /** The venue order ID that {@code event} leaves on {@code order}, as upstream applies it. */
    private static @Nullable VenueOrderId venueOrderIdAfter(Order order, OrderEvent event) {
        VenueOrderId current = order.venueOrderId();
        return switch (event) {
            case OrderAccepted accepted -> accepted.venueOrderId();
            case OrderUpdated updated ->
                updated.venueOrderId() != null ? updated.venueOrderId() : current;
            case OrderFilled fill -> current != null && !current.equals(fill.venueOrderId())
                    && order.venueOrderIds().contains(fill.venueOrderId())
                            ? current : fill.venueOrderId();
            default -> current;
        };
    }

    private void validateVenueOrderIdOwnership(ClientOrderId clientOrderId,
            VenueOrderId venueOrderId) {
        ClientOrderId existing = index.venueOrderIds.get(venueOrderId);
        if (existing != null && !existing.equals(clientOrderId)) {
            throw new VenueOrderIdOwnershipException(venueOrderId, existing, clientOrderId);
        }
    }

    /**
     * Checks every venue order ID the order has carried, then registers its current one and its
     * history as aliases ({@code index_order_venue_ids}).
     */
    private void indexOrderVenueIds(Order order, boolean replacing) {
        ClientOrderId clientOrderId = order.clientOrderId();
        List<VenueOrderId> history = order.venueOrderIds();
        for (VenueOrderId venueOrderId : history) {
            validateVenueOrderIdOwnership(clientOrderId, venueOrderId);
        }
        VenueOrderId current = order.venueOrderId();
        if (current != null) {
            addVenueOrderId(clientOrderId, current, true);
        } else if (replacing) {
            index.clientOrderIds.remove(clientOrderId);
        }
        for (VenueOrderId venueOrderId : history) {
            index.venueOrderIds.put(venueOrderId, clientOrderId);
        }
    }

    /** Files a new order in its status buckets ({@code index_order_status}). */
    private void indexOrderStatus(Order order) {
        ClientOrderId clientOrderId = order.clientOrderId();
        if (order.isActiveLocal()) {
            index.ordersActiveLocal.add(clientOrderId);
        }
        if (order.isOpen()) {
            index.ordersOpen.add(clientOrderId);
        }
        if (order.isClosed()) {
            index.ordersClosed.add(clientOrderId);
        }
        if (order.emulationTrigger() != null && !order.isClosed()) {
            index.ordersEmulated.add(clientOrderId);
        }
        if (order.isInflight()) {
            index.ordersInflight.add(clientOrderId);
        }
    }

    /** Refiles an updated order ({@code refresh_order}). */
    private void refreshOrder(Order order) {
        ClientOrderId clientOrderId = order.clientOrderId();
        VenueOrderId venueOrderId = order.venueOrderId();
        if (venueOrderId != null) {
            boolean overwrite = order.lastEvent() instanceof OrderUpdated;
            try {
                addVenueOrderId(clientOrderId, venueOrderId, overwrite);
            } catch (IllegalArgumentException e) {
                // Upstream logs a forward mismatch and goes on; logging arrives in step 6.
            }
        }
        toggle(index.ordersActiveLocal, clientOrderId, order.isActiveLocal());
        toggle(index.ordersInflight, clientOrderId, order.isInflight());
        if (order.isOpen()) {
            index.ordersClosed.remove(clientOrderId);
            index.ordersOpen.add(clientOrderId);
        } else {
            index.ordersOpen.remove(clientOrderId);
        }
        if (order.isClosed()) {
            index.ordersPendingCancel.remove(clientOrderId);
            index.ordersClosed.add(clientOrderId);
        }
        OrderEvent last = order.lastEvent();
        if ((last instanceof OrderCancelDenied || last instanceof OrderCancelRejected)
                && !order.hasPendingCancelCommand()) {
            index.ordersPendingCancel.remove(clientOrderId);
        }
        toggle(index.ordersEmulated, clientOrderId,
                order.emulationTrigger() != null && !order.isClosed());
        AccountId accountId = order.accountId();
        if (accountId != null) {
            CacheIndex.bucket(index.accountOrders, accountId).add(clientOrderId);
        }
    }

    private static <T> void toggle(Set<T> set, T member, boolean present) {
        if (present) {
            set.add(member);
        } else {
            set.remove(member);
        }
    }

    /**
     * Removes a replaced order's index entries that the replacement no longer has
     * ({@code clear_replaced_order_indexes}).
     */
    private void clearReplacedOrderIndexes(Order old, Order order,
            @Nullable PositionId positionId) {
        ClientOrderId clientOrderId = order.clientOrderId();
        if (positionId != null) {
            removeReplacedOrderPositionMemberships(old, positionId);
        }
        removeReplacedOrderFilterMemberships(old, order);
        index.ordersActiveLocal.remove(clientOrderId);
        index.ordersOpen.remove(clientOrderId);
        index.ordersClosed.remove(clientOrderId);
        index.ordersEmulated.remove(clientOrderId);
        index.ordersInflight.remove(clientOrderId);
        if (order.isClosed()) {
            index.ordersPendingCancel.remove(clientOrderId);
        }
    }

    /** {@code remove_replaced_order_filter_memberships}. */
    private void removeReplacedOrderFilterMemberships(Order old, Order replacement) {
        ClientOrderId clientOrderId = old.clientOrderId();
        InstrumentId oldInstrumentId = old.instrumentId();
        InstrumentId newInstrumentId = replacement.instrumentId();
        Venue oldVenue = oldInstrumentId.venue();
        StrategyId oldStrategyId = old.strategyId();
        if (!oldVenue.equals(newInstrumentId.venue())
                && CacheIndex.removeFromBucket(index.venueOrders, oldVenue, clientOrderId)) {
            index.venueOrders.remove(oldVenue);
        }
        if (!oldInstrumentId.equals(newInstrumentId)) {
            boolean empty = CacheIndex.removeFromBucket(index.instrumentOrders, oldInstrumentId,
                    clientOrderId);
            if (empty && isEmpty(index.instrumentPositions.get(oldInstrumentId))) {
                index.instrumentOrders.remove(oldInstrumentId);
            }
        }
        if (!oldStrategyId.equals(replacement.strategyId())) {
            boolean empty = CacheIndex.removeFromBucket(index.strategyOrders, oldStrategyId,
                    clientOrderId);
            if (empty && isEmpty(index.strategyPositions.get(oldStrategyId))) {
                index.strategyOrders.remove(oldStrategyId);
                index.strategies.remove(oldStrategyId);
            }
        }
        AccountId accountId = old.accountId();
        if (accountId != null && !accountId.equals(replacement.accountId())
                && CacheIndex.removeFromBucket(index.accountOrders, accountId, clientOrderId)) {
            index.accountOrders.remove(accountId);
        }
        ExecAlgorithmId execAlgorithmId = old.execAlgorithmId();
        if (execAlgorithmId != null && !execAlgorithmId.equals(replacement.execAlgorithmId())
                && CacheIndex.removeFromBucket(index.execAlgorithmOrders, execAlgorithmId,
                        clientOrderId)) {
            index.execAlgorithmOrders.remove(execAlgorithmId);
            index.execAlgorithms.remove(execAlgorithmId);
        }
        ClientOrderId execSpawnId = old.execSpawnId();
        if (execSpawnId != null && !execSpawnId.equals(replacement.execSpawnId())
                && CacheIndex.removeFromBucket(index.execSpawnOrders, execSpawnId,
                        clientOrderId)) {
            index.execSpawnOrders.remove(execSpawnId);
        }
    }

    private static boolean isEmpty(@Nullable Set<?> set) {
        return set == null || set.isEmpty();
    }

    /** {@code remove_replaced_order_position_memberships}. */
    private void removeReplacedOrderPositionMemberships(Order old, PositionId newPositionId) {
        ClientOrderId clientOrderId = old.clientOrderId();
        PositionId removed = null;
        for (PositionId oldPositionId : nonNull(index.orderPosition.get(clientOrderId),
                old.positionId())) {
            if (oldPositionId.equals(newPositionId) || oldPositionId.equals(removed)) {
                continue;
            }
            removed = oldPositionId;
            removeReplacedOrderPositionMembership(clientOrderId, oldPositionId,
                    old.instrumentId().venue());
        }
    }

    private static List<PositionId> nonNull(@Nullable PositionId first,
            @Nullable PositionId second) {
        List<PositionId> ids = new ArrayList<>(2);
        if (first != null) {
            ids.add(first);
        }
        if (second != null) {
            ids.add(second);
        }
        return ids;
    }

    /**
     * Unlinks an order from a position it no longer belongs to, and drops the position's index
     * entries when no cached position or other order backs them
     * ({@code remove_replaced_order_position_membership}).
     */
    private void removeReplacedOrderPositionMembership(ClientOrderId clientOrderId,
            PositionId oldPositionId, Venue oldVenue) {
        Set<ClientOrderId> members = index.positionOrders.get(oldPositionId);
        boolean hasOtherOrders;
        if (members != null) {
            members.remove(clientOrderId);
            hasOtherOrders = !members.isEmpty();
        } else {
            hasOtherOrders = false;
            for (Map.Entry<ClientOrderId, PositionId> link : index.orderPosition.entrySet()) {
                if (!link.getKey().equals(clientOrderId) && link.getValue().equals(oldPositionId)) {
                    hasOtherOrders = true;
                    break;
                }
            }
        }
        if (positions.containsKey(oldPositionId) || hasOtherOrders) {
            return;
        }
        index.positionOrders.remove(oldPositionId);
        StrategyId strategyId = index.positionStrategy.remove(oldPositionId);
        if (strategyId != null
                && CacheIndex.removeFromBucket(index.strategyPositions, strategyId,
                        oldPositionId)) {
            index.strategyPositions.remove(strategyId);
        }
        if (CacheIndex.removeFromBucket(index.venuePositions, oldVenue, oldPositionId)) {
            index.venuePositions.remove(oldVenue);
        }
    }

    // -- Order queries ---------------------------------------------------------------------------

    @Override
    public @Nullable Order order(ClientOrderId clientOrderId) {
        checkThread();
        return orders.get(clientOrderId);
    }

    @Override
    public Order tryOrder(ClientOrderId clientOrderId) {
        Order order = order(clientOrderId);
        if (order == null) {
            throw new IllegalStateException("order not found in cache: " + clientOrderId);
        }
        return order;
    }

    @Override
    public boolean orderExists(ClientOrderId clientOrderId) {
        checkThread();
        return orders.containsKey(clientOrderId);
    }

    @Override
    public @Nullable ClientOrderId clientOrderId(VenueOrderId venueOrderId) {
        checkThread();
        return index.venueOrderIds.get(venueOrderId);
    }

    @Override
    public @Nullable VenueOrderId venueOrderId(ClientOrderId clientOrderId) {
        checkThread();
        return index.clientOrderIds.get(clientOrderId);
    }

    @Override
    public @Nullable ClientId clientId(ClientOrderId clientOrderId) {
        checkThread();
        return index.orderClient.get(clientOrderId);
    }

    @Override
    public @Nullable StrategyId strategyIdForOrder(ClientOrderId clientOrderId) {
        checkThread();
        return index.orderStrategy.get(clientOrderId);
    }

    @Override
    public List<StrategyId> strategyIds() {
        checkThread();
        return sorted(index.strategies, Comparator.naturalOrder());
    }

    @Override
    public List<ExecAlgorithmId> execAlgorithmIds() {
        checkThread();
        return sorted(index.execAlgorithms, Comparator.naturalOrder());
    }

    @Override
    public List<ClientOrderId> clientOrderIds(QueryFilter filter) {
        return orderIdsIn(index.orders, filter);
    }

    @Override
    public List<ClientOrderId> clientOrderIdsOpen(QueryFilter filter) {
        return orderIdsIn(index.ordersOpen, filter);
    }

    @Override
    public List<ClientOrderId> clientOrderIdsClosed(QueryFilter filter) {
        return orderIdsIn(index.ordersClosed, filter);
    }

    @Override
    public List<ClientOrderId> clientOrderIdsActiveLocal(QueryFilter filter) {
        return orderIdsIn(index.ordersActiveLocal, filter);
    }

    @Override
    public List<ClientOrderId> clientOrderIdsEmulated(QueryFilter filter) {
        return orderIdsIn(index.ordersEmulated, filter);
    }

    @Override
    public List<ClientOrderId> clientOrderIdsInflight(QueryFilter filter) {
        return orderIdsIn(index.ordersInflight, filter);
    }

    @Override
    public List<Order> orders(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.orders, filter, side);
    }

    @Override
    public List<Order> ordersOpen(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.ordersOpen, filter, side);
    }

    @Override
    public List<Order> ordersClosed(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.ordersClosed, filter, side);
    }

    @Override
    public List<Order> ordersActiveLocal(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.ordersActiveLocal, filter, side);
    }

    @Override
    public List<Order> ordersEmulated(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.ordersEmulated, filter, side);
    }

    @Override
    public List<Order> ordersInflight(QueryFilter filter, @Nullable OrderSide side) {
        return ordersIn(index.ordersInflight, filter, side);
    }

    @Override
    public List<Order> ordersForPosition(PositionId positionId) {
        checkThread();
        Set<ClientOrderId> ids = index.positionOrders.get(positionId);
        return ids == null ? List.of() : ordersFor(ids, null);
    }

    @Override
    public int ordersTotalCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.orders, filter, side);
    }

    @Override
    public int ordersOpenCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.ordersOpen, filter, side);
    }

    @Override
    public int ordersClosedCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.ordersClosed, filter, side);
    }

    @Override
    public int ordersActiveLocalCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.ordersActiveLocal, filter, side);
    }

    @Override
    public int ordersEmulatedCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.ordersEmulated, filter, side);
    }

    @Override
    public int ordersInflightCount(QueryFilter filter, @Nullable OrderSide side) {
        return countOrdersIn(index.ordersInflight, filter, side);
    }

    @Override
    public boolean isOrderOpen(ClientOrderId clientOrderId) {
        return inBucket(index.ordersOpen, clientOrderId);
    }

    @Override
    public boolean isOrderClosed(ClientOrderId clientOrderId) {
        return inBucket(index.ordersClosed, clientOrderId);
    }

    @Override
    public boolean isOrderActiveLocal(ClientOrderId clientOrderId) {
        return inBucket(index.ordersActiveLocal, clientOrderId);
    }

    @Override
    public boolean isOrderEmulated(ClientOrderId clientOrderId) {
        return inBucket(index.ordersEmulated, clientOrderId);
    }

    @Override
    public boolean isOrderInflight(ClientOrderId clientOrderId) {
        return inBucket(index.ordersInflight, clientOrderId);
    }

    @Override
    public boolean isOrderPendingCancelLocal(ClientOrderId clientOrderId) {
        return inBucket(index.ordersPendingCancel, clientOrderId);
    }

    @Override
    public List<Order> ordersForExecAlgorithm(ExecAlgorithmId execAlgorithmId,
            QueryFilter filter, @Nullable OrderSide side) {
        checkThread();
        Set<ClientOrderId> ids = index.execAlgorithmOrders.get(execAlgorithmId);
        return ids == null ? List.of() : ordersFor(index.orderIds(ids, filter), side);
    }

    @Override
    public List<Order> ordersForExecSpawn(ClientOrderId execSpawnId) {
        checkThread();
        Set<ClientOrderId> ids = index.execSpawnOrders.get(execSpawnId);
        return ids == null ? List.of() : ordersFor(ids, null);
    }

    @Override
    public @Nullable Quantity execSpawnTotalQuantity(ClientOrderId execSpawnId,
            boolean activeOnly) {
        return execSpawnTotal(execSpawnId, activeOnly, Order::quantity);
    }

    @Override
    public @Nullable Quantity execSpawnTotalFilledQty(ClientOrderId execSpawnId,
            boolean activeOnly) {
        return execSpawnTotal(execSpawnId, activeOnly, Order::filledQty);
    }

    @Override
    public @Nullable Quantity execSpawnTotalLeavesQty(ClientOrderId execSpawnId,
            boolean activeOnly) {
        return execSpawnTotal(execSpawnId, activeOnly, Order::leavesQty);
    }

    private @Nullable Quantity execSpawnTotal(ClientOrderId execSpawnId, boolean activeOnly,
            Function<Order, Quantity> quantity) {
        Quantity total = null;
        for (Order order : ordersForExecSpawn(execSpawnId)) {
            if (activeOnly && order.isClosed()) {
                continue;
            }
            Quantity value = quantity.apply(order);
            total = total == null ? value : total.add(value);
        }
        return total;
    }

    private List<ClientOrderId> orderIdsIn(Set<ClientOrderId> bucket, QueryFilter filter) {
        checkThread();
        List<ClientOrderId> ids = index.orderIds(bucket, filter);
        return sorted(ids, Comparator.naturalOrder());
    }

    private List<Order> ordersIn(Set<ClientOrderId> bucket, QueryFilter filter,
            @Nullable OrderSide side) {
        checkThread();
        return ordersFor(index.orderIds(bucket, filter), side);
    }

    private int countOrdersIn(Set<ClientOrderId> bucket, QueryFilter filter,
            @Nullable OrderSide side) {
        checkThread();
        if (side == null && filter.equals(QueryFilter.ALL)) {
            return bucket.size();
        }
        return index.countOrderIds(bucket, filter, id -> side == null || sideOf(id) == side);
    }

    private OrderSide sideOf(ClientOrderId clientOrderId) {
        Order order = orders.get(clientOrderId);
        if (order == null) {
            throw new IllegalStateException("Order " + clientOrderId + " not found");
        }
        return order.orderSide();
    }

    private boolean inBucket(Set<ClientOrderId> bucket, ClientOrderId clientOrderId) {
        checkThread();
        return bucket.contains(clientOrderId);
    }

    /** The orders for {@code ids} on {@code side}, sorted by client order ID. */
    private List<Order> ordersFor(Collection<ClientOrderId> ids,
            @Nullable OrderSide side) {
        List<Order> result = new ArrayList<>(ids.size());
        for (ClientOrderId id : ids) {
            Order order = orders.get(id);
            if (order == null) {
                throw new IllegalStateException("Order " + id + " not found");
            }
            if (side == null || order.orderSide() == side) {
                result.add(order);
            }
        }
        result.sort(Comparator.comparing(Order::clientOrderId));
        return Collections.unmodifiableList(result);
    }

    // -- Order lists ------------------------------------------------------------------------------

    /**
     * Adds an order list ({@code add_order_list}). Its orders are added on their own.
     *
     * @throws IllegalArgumentException if a list with the same ID is cached
     */
    public void addOrderList(OrderList orderList) {
        checkThread();
        OrderListId orderListId = orderList.id();
        if (orderLists.containsKey(orderListId)) {
            throw new IllegalArgumentException("the 'order_list_id' key " + orderListId
                    + " was already in the 'order_lists' map");
        }
        orderLists.put(orderListId, orderList);
    }

    @Override
    public @Nullable OrderList orderList(OrderListId orderListId) {
        checkThread();
        return orderLists.get(orderListId);
    }

    @Override
    public OrderList tryOrderList(OrderListId orderListId) {
        OrderList orderList = orderList(orderListId);
        if (orderList == null) {
            throw new IllegalStateException("order list not found in cache: " + orderListId);
        }
        return orderList;
    }

    @Override
    public boolean orderListExists(OrderListId orderListId) {
        checkThread();
        return orderLists.containsKey(orderListId);
    }

    @Override
    public List<OrderList> orderLists(QueryFilter filter) {
        checkThread();
        List<OrderList> matching = new ArrayList<>();
        for (OrderList list : orderLists.values()) {
            if (matches(list, filter)) {
                matching.add(list);
            }
        }
        return sorted(matching, Comparator.comparing(OrderList::id));
    }

    private boolean matches(OrderList list, QueryFilter filter) {
        InstrumentId instrumentId = list.instrumentId();
        AccountId accountId = filter.accountId();
        return (filter.venue() == null || filter.venue().equals(instrumentId.venue()))
                && (filter.instrumentId() == null || filter.instrumentId().equals(instrumentId))
                && (filter.strategyId() == null || filter.strategyId().equals(list.strategyId()))
                && (accountId == null || hasOrderOn(list, accountId));
    }

    private boolean hasOrderOn(OrderList list, AccountId accountId) {
        for (ClientOrderId clientOrderId : list.clientOrderIds()) {
            Order order = orders.get(clientOrderId);
            if (order != null && accountId.equals(order.accountId())) {
                return true;
            }
        }
        return false;
    }

    // -- Positions -------------------------------------------------------------------------------

    /**
     * Adds a position and indexes it ({@code add_position}). An {@code UNSPECIFIED} OMS type
     * resolves to {@code NETTING} for a netting position ID ({@code {instrument}-{strategy}}).
     * The OMS type is also written to the general store under {@code position_oms:{id}}.
     *
     * <p>A position already cached under the same ID is replaced (a netting reopen).
     *
     * @throws IllegalArgumentException if the OMS key is not a valid string
     */
    public void addPosition(MutablePosition position, OmsType omsType) {
        addPosition(position, omsType, true);
    }

    /**
     * Adds a position without linking its opening order to it
     * ({@code add_position_without_order}): for a position whose orders are indexed on their own,
     * such as one restored or moved by reconciliation.
     *
     * @throws IllegalArgumentException if the OMS key is not a valid string
     */
    public void addPositionWithoutOrder(MutablePosition position, OmsType omsType) {
        addPosition(position, omsType, false);
    }

    private void addPosition(MutablePosition position, OmsType omsType,
            boolean indexOrder) {
        checkThread();
        OmsType oms = resolvePositionOms(position, omsType);
        PositionId positionId = position.id();
        String key = POSITION_OMS_KEY_PREFIX + positionId;
        Check.validStringUtf8(key, "key");
        byte[] value = ("\"" + oms.name() + "\"").getBytes(StandardCharsets.UTF_8);
        StrategyId strategyId = position.strategyId();
        InstrumentId instrumentId = position.instrumentId();
        AccountId accountId = position.accountId();

        Position prior = positions.get(positionId);
        if (prior != null && !prior.accountId().equals(accountId)
                && CacheIndex.removeFromBucket(index.accountPositions, prior.accountId(),
                        positionId)) {
            index.accountPositions.remove(prior.accountId());
        }
        positions.put(positionId, position);
        index.positionOms.put(positionId, oms);
        index.positions.add(positionId);
        index.strategies.add(strategyId);
        CacheIndex.bucket(index.strategyOrders, strategyId);
        if (indexOrder) {
            indexPositionIdInMemory(positionId, instrumentId.venue(), position.openingOrderId(),
                    strategyId);
        } else {
            indexPosition(positionId, instrumentId.venue(), strategyId);
        }
        CacheIndex.bucket(index.instrumentPositions, instrumentId).add(positionId);
        CacheIndex.bucket(index.instrumentOrders, instrumentId);
        CacheIndex.bucket(index.accountPositions, accountId).add(positionId);
        refreshPositionIndexes(position);
        general.put(key, value);
    }

    /**
     * Replaces the cached position with the same ID and refiles it as open or closed
     * ({@code update_position}).
     *
     * @throws IllegalStateException if no position with its ID is cached
     */
    public void updatePosition(MutablePosition position) {
        checkThread();
        if (!positions.containsKey(position.id())) {
            throw new IllegalStateException("Cannot update position " + position.id()
                    + ": not found in cache");
        }
        positions.put(position.id(), position);
        refreshPositionIndexes(position);
    }

    /**
     * Applies a fill to the cached position ({@code update_position_from_fill}). A fill without a
     * position ID takes {@code positionId}. A fill the position already holds changes nothing.
     *
     * @return the cached position
     * @throws IllegalStateException if no position with the ID is cached
     * @throws IllegalArgumentException if the position cannot apply the fill; it is then unchanged
     */
    public MutablePosition updatePositionFromFill(PositionId positionId, OrderFilled fill) {
        checkThread();
        MutablePosition position = positions.get(positionId);
        if (position == null) {
            throw new IllegalStateException("Cannot update position " + positionId
                    + ": not found in cache");
        }
        OrderFilled resolved = fill.positionId() == null ? withPositionId(fill, positionId) : fill;
        if (position.apply(resolved) == MutablePosition.FillOutcome.APPLIED) {
            refreshPositionIndexes(position);
        }
        return position;
    }

    private static OrderFilled withPositionId(OrderFilled fill, PositionId positionId) {
        return new OrderFilled(fill.traderId(), fill.strategyId(), fill.instrumentId(),
                fill.clientOrderId(), fill.venueOrderId(), fill.accountId(), fill.tradeId(),
                fill.orderSide(), fill.orderType(), fill.lastQty(), fill.lastPx(),
                fill.currency(), fill.liquiditySide(), fill.eventId(), fill.tsEvent(),
                fill.tsInit(), fill.reconciliation(), positionId, fill.commission(), fill.info(),
                fill.causationId());
    }

    /**
     * {@code resolve_position_oms}: an unspecified OMS type is netting for a netting position ID.
     * Upstream also resolves external strategies' netting IDs, which arrive with external order
     * claims in phase 3.
     */
    private static OmsType resolvePositionOms(Position position, OmsType omsType) {
        if (omsType == OmsType.UNSPECIFIED && position.id().value()
                .equals(position.instrumentId() + "-" + position.strategyId())) {
            return OmsType.NETTING;
        }
        return omsType;
    }

    private void refreshPositionIndexes(Position position) {
        PositionId positionId = position.id();
        if (position.isOpen()) {
            index.positionsOpen.add(positionId);
            index.positionsClosed.remove(positionId);
        } else {
            index.positionsClosed.add(positionId);
            index.positionsOpen.remove(positionId);
        }
    }

    private void indexPositionIdInMemory(PositionId positionId, Venue venue,
            ClientOrderId clientOrderId, StrategyId strategyId) {
        indexPosition(positionId, venue, strategyId);
        indexOrderPosition(clientOrderId, positionId);
    }

    /**
     * Files a position under its strategy and venue ({@code index_position}). A cached position
     * owned by an external strategy keeps that owner.
     */
    private void indexPosition(PositionId positionId, Venue venue, StrategyId strategyId) {
        Position position = positions.get(positionId);
        StrategyId owner = position != null && position.strategyId().isExternal()
                ? position.strategyId() : strategyId;
        index.positionStrategy.put(positionId, owner);
        CacheIndex.bucket(index.positionOrders, positionId);
        CacheIndex.bucket(index.strategyPositions, owner).add(positionId);
        CacheIndex.bucket(index.venuePositions, venue).add(positionId);
    }

    /**
     * Links an order to a position ({@code index_order_position}). The order leaves its previous
     * position's order set unless one of that position's fills is the order's.
     */
    private void indexOrderPosition(ClientOrderId clientOrderId, PositionId positionId) {
        PositionId old = index.orderPosition.put(clientOrderId, positionId);
        if (old != null && !old.equals(positionId)) {
            Set<ClientOrderId> members = index.positionOrders.get(old);
            if (members != null && !hasFillFrom(positions.get(old), clientOrderId)) {
                members.remove(clientOrderId);
            }
        }
        CacheIndex.bucket(index.positionOrders, positionId).add(clientOrderId);
    }

    private static boolean hasFillFrom(@Nullable Position position, ClientOrderId clientOrderId) {
        if (position == null) {
            return false;
        }
        for (OrderFilled fill : position.events()) {
            if (fill.clientOrderId().equals(clientOrderId)) {
                return true;
            }
        }
        return false;
    }

    // -- Position queries ------------------------------------------------------------------------

    @Override
    public @Nullable Position position(PositionId positionId) {
        checkThread();
        return positions.get(positionId);
    }

    @Override
    public Position tryPosition(PositionId positionId) {
        Position position = position(positionId);
        if (position == null) {
            throw new IllegalStateException("position not found in cache: " + positionId);
        }
        return position;
    }

    @Override
    public boolean positionExists(PositionId positionId) {
        checkThread();
        return positions.containsKey(positionId);
    }

    @Override
    public @Nullable PositionId positionId(ClientOrderId clientOrderId) {
        checkThread();
        return index.orderPosition.get(clientOrderId);
    }

    @Override
    public @Nullable Position positionForOrder(ClientOrderId clientOrderId) {
        PositionId positionId = positionId(clientOrderId);
        return positionId == null ? null : positions.get(positionId);
    }

    @Override
    public @Nullable StrategyId strategyIdForPosition(PositionId positionId) {
        checkThread();
        return index.positionStrategy.get(positionId);
    }

    @Override
    public @Nullable OmsType omsType(PositionId positionId) {
        checkThread();
        return index.positionOms.get(positionId);
    }

    @Override
    public boolean isPositionOpen(PositionId positionId) {
        checkThread();
        return index.positionsOpen.contains(positionId);
    }

    @Override
    public boolean isPositionClosed(PositionId positionId) {
        checkThread();
        return index.positionsClosed.contains(positionId);
    }

    @Override
    public List<PositionId> positionIds(QueryFilter filter) {
        return positionIdsIn(index.positions, filter);
    }

    @Override
    public List<PositionId> positionOpenIds(QueryFilter filter) {
        return positionIdsIn(index.positionsOpen, filter);
    }

    @Override
    public List<PositionId> positionClosedIds(QueryFilter filter) {
        return positionIdsIn(index.positionsClosed, filter);
    }

    @Override
    public List<Position> positions(QueryFilter filter, @Nullable PositionSide side) {
        return positionsIn(index.positions, filter, side);
    }

    @Override
    public List<Position> positionsOpen(QueryFilter filter, @Nullable PositionSide side) {
        return positionsIn(index.positionsOpen, filter, side);
    }

    @Override
    public List<Position> positionsClosed(QueryFilter filter, @Nullable PositionSide side) {
        return positionsIn(index.positionsClosed, filter, side);
    }

    @Override
    public int positionsTotalCount(QueryFilter filter, @Nullable PositionSide side) {
        return countPositionsIn(index.positions, filter, side);
    }

    @Override
    public int positionsOpenCount(QueryFilter filter, @Nullable PositionSide side) {
        return countPositionsIn(index.positionsOpen, filter, side);
    }

    @Override
    public int positionsClosedCount(QueryFilter filter, @Nullable PositionSide side) {
        return countPositionsIn(index.positionsClosed, filter, side);
    }

    private int countPositionsIn(Set<PositionId> bucket, QueryFilter filter,
            @Nullable PositionSide side) {
        checkThread();
        if (side == null && filter.equals(QueryFilter.ALL)) {
            return bucket.size();
        }
        return index.countPositionIds(bucket, filter, id -> side == null || sideOf(id) == side);
    }

    private PositionSide sideOf(PositionId positionId) {
        Position position = positions.get(positionId);
        if (position == null) {
            throw new IllegalStateException("Position " + positionId + " not found");
        }
        return position.side();
    }

    private List<PositionId> positionIdsIn(Set<PositionId> bucket, QueryFilter filter) {
        checkThread();
        return sorted(index.positionIds(bucket, filter, id -> true), Comparator.naturalOrder());
    }

    /** The positions in {@code bucket} that pass the filter and side, sorted by position ID. */
    private List<Position> positionsIn(Set<PositionId> bucket, QueryFilter filter,
            @Nullable PositionSide side) {
        checkThread();
        List<Position> result = new ArrayList<>();
        for (PositionId id : index.positionIds(bucket, filter, id -> true)) {
            Position position = positions.get(id);
            if (position == null) {
                throw new IllegalStateException("Position " + id + " not found");
            }
            if (side == null || position.side() == side) {
                result.add(position);
            }
        }
        result.sort(Comparator.comparing(Position::id));
        return Collections.unmodifiableList(result);
    }

    // -- Unrealized PnL --------------------------------------------------------------------------

    /**
     * The position's unrealized PnL at its exit price ({@code calculate_unrealized_pnl}): zero in
     * the settlement currency when flat. The price is the first valid one of the latest quote's
     * bid (long) or ask (short), the mark price, the last trade, and the newest bar close.
     *
     * @return the PnL, or null when no source has a valid price or the PnL cannot be represented
     */
    @Override
    public @Nullable Money calculateUnrealizedPnl(Position position) {
        checkThread();
        PriceType priceType = switch (position.side()) {
            case LONG -> PriceType.BID;
            case SHORT -> PriceType.ASK;
            case FLAT -> null;
        };
        if (priceType == null) {
            return Money.zero(position.settlementCurrency());
        }
        InstrumentId instrumentId = position.instrumentId();
        Instrument instrument = instruments.get(instrumentId);
        boolean allowsNegativePrice = instrument != null
                ? instrument.allowsNegativePrice() : position.allowsNegativePrice();
        boolean nonPositiveAllowed = !position.instrumentClass()
                .dividesNotionalByPrice(position.isInverse()) && allowsNegativePrice;

        Price last = quotePrice(instrumentId, priceType, nonPositiveAllowed);
        if (last == null) {
            last = validOrNull(price(instrumentId, PriceType.MARK), nonPositiveAllowed);
        }
        if (last == null) {
            last = validOrNull(price(instrumentId, PriceType.LAST), nonPositiveAllowed);
        }
        if (last == null) {
            last = barClose(instrumentId, priceType, nonPositiveAllowed);
        }
        if (last == null) {
            // Upstream logs a warning: no quotes, mark prices, trades or bars for the instrument.
            return null;
        }
        try {
            return position.unrealizedPnl(last);
        } catch (IllegalArgumentException e) {
            // Upstream logs the error and returns nothing.
            return null;
        }
    }

    private static boolean isValidPrice(Price price, boolean nonPositiveAllowed) {
        return !price.isSentinel() && (price.isPositive() || nonPositiveAllowed);
    }

    private static @Nullable Price validOrNull(@Nullable Price price,
            boolean nonPositiveAllowed) {
        return price != null && isValidPrice(price, nonPositiveAllowed) ? price : null;
    }

    /** The quote side a position exits on; a side priced at or below zero needs a size. */
    private @Nullable Price quotePrice(InstrumentId instrumentId, PriceType priceType,
            boolean nonPositiveAllowed) {
        QuoteTick quote = front(quotes.get(instrumentId));
        if (quote == null) {
            return null;
        }
        boolean bid = priceType == PriceType.BID;
        Price price = bid ? quote.bidPrice() : quote.askPrice();
        Quantity size = bid ? quote.bidSize() : quote.askSize();
        return isValidPrice(price, nonPositiveAllowed) && (price.isPositive() || size.isPositive())
                ? price : null;
    }

    /**
     * The newest valid bar close across the instrument's bar types: latest {@code ts_init} first,
     * then the exit side, mark, last, mid and the other side, then bar type. Index bars never
     * count. The choice never depends on map order.
     */
    private @Nullable Price barClose(InstrumentId instrumentId, PriceType priceType,
            boolean nonPositiveAllowed) {
        Bar best = null;
        int bestRank = 0;
        for (Map.Entry<BarType, BoundedDeque<Bar>> entry : bars.entrySet()) {
            BarType barType = entry.getKey();
            if (!barType.instrumentId().equals(instrumentId)) {
                continue;
            }
            PriceType barPriceType = barType.spec().priceType();
            int rank;
            if (barPriceType == PriceType.INDEX) {
                continue;
            } else if (barPriceType == priceType) {
                rank = 0;
            } else {
                rank = switch (barPriceType) {
                    case MARK -> 1;
                    case LAST -> 2;
                    case MID -> 3;
                    default -> 4;
                };
            }
            Bar bar = entry.getValue().front();
            if (bar == null || !isValidPrice(bar.close(), nonPositiveAllowed)) {
                continue;
            }
            if (best == null || ranksBefore(bar, rank, best, bestRank)) {
                best = bar;
                bestRank = rank;
            }
        }
        return best == null ? null : best.close();
    }

    /** Whether {@code bar} sorts first by upstream's key {@code (Reverse(ts_init), rank, type)}. */
    private static boolean ranksBefore(Bar bar, int rank, Bar other, int otherRank) {
        if (bar.tsInit() != other.tsInit()) {
            return bar.tsInit() > other.tsInit();
        }
        if (rank != otherRank) {
            return rank < otherRank;
        }
        return bar.barType().compareTo(other.barType()) < 0;
    }

    @Override
    public String toString() {
        return "Cache(instruments=" + instruments.size() + ", currencies=" + currencies.size()
                + ", orders=" + orders.size() + ", positions=" + positions.size() + ")";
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

    private static <T> List<T> sorted(Collection<T> values,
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
