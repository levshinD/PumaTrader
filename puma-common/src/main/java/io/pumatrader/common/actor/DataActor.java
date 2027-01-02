// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/data_actor.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.common.actor.ActorSubscriptions.Family;
import io.pumatrader.common.actor.ActorSubscriptions.Held;
import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.component.ComponentBase;
import io.pumatrader.common.logging.LogSink;
import io.pumatrader.common.messages.data.BarsResponse;
import io.pumatrader.common.messages.data.DataCommand;
import io.pumatrader.common.messages.data.DataResponse;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.FundingRatesResponse;
import io.pumatrader.common.messages.data.IdentifierLists;
import io.pumatrader.common.messages.data.InstrumentListCommand;
import io.pumatrader.common.messages.data.InstrumentResponse;
import io.pumatrader.common.messages.data.InstrumentsResponse;
import io.pumatrader.common.messages.data.QuotesResponse;
import io.pumatrader.common.messages.data.RequestBars;
import io.pumatrader.common.messages.data.RequestCommand;
import io.pumatrader.common.messages.data.RequestFundingRates;
import io.pumatrader.common.messages.data.RequestInstrument;
import io.pumatrader.common.messages.data.RequestInstruments;
import io.pumatrader.common.messages.data.RequestQuotes;
import io.pumatrader.common.messages.data.RequestTrades;
import io.pumatrader.common.messages.data.SubscribeBars;
import io.pumatrader.common.messages.data.SubscribeCommand;
import io.pumatrader.common.messages.data.SubscribeFundingRates;
import io.pumatrader.common.messages.data.SubscribeIndexPrices;
import io.pumatrader.common.messages.data.SubscribeInstrument;
import io.pumatrader.common.messages.data.SubscribeInstruments;
import io.pumatrader.common.messages.data.SubscribeMarkPrices;
import io.pumatrader.common.messages.data.SubscribeQuotes;
import io.pumatrader.common.messages.data.SubscribeTrades;
import io.pumatrader.common.messages.data.TradesResponse;
import io.pumatrader.common.messages.data.UnsubscribeCommand;
import io.pumatrader.common.messages.system.ShutdownSystem;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Pattern;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.common.msgbus.Topic;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.Instrument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A component that subscribes to data and receives it through its hooks ({@code DataActor} and
 * {@code DataActorCore}). See {@code docs/specs/kernel.md}, steps 6c and 6d.
 *
 * <p>Each subscription is held per topic with the identity it was acquired with: that member's
 * projection of the subscribe command. Subscribing a topic already held keeps the first identity
 * and sends nothing; releasing a topic always sends its retained identity, whatever client or
 * params the unsubscribe call names. {@link #releaseSubscriptions()}, which {@code reset},
 * {@code dispose} and {@code fault} run, releases every held subscription.
 *
 * <p>Data arrives through final {@code handle*} methods, which call the matching hook only while
 * the actor is {@code RUNNING}. A hook that throws a {@link RuntimeException} is logged at
 * {@code ERROR} and delivery carries on; an {@link Error} propagates.
 *
 * <p>Historical requests ({@code request*}, step 6d) register the actor's response handler for
 * the request ID and send the request. Responses arrive through {@link #handleResponse} in any
 * state. {@link #releaseSubscriptions()} also forgets every pending request and group and
 * removes their bus handlers; stopping keeps them.
 */
public abstract class DataActor extends ComponentBase {

    private static final String NOT_REGISTERED = "Actor has not been registered with a Trader";

    private final DataActorConfig config;
    private final ActorSubscriptions subscriptions = new ActorSubscriptions();
    private final ActorRequests requests = new ActorRequests();
    private @Nullable Handlers handlers;
    private @Nullable Consumer<UUID4> nextCompletion;

    /** The bus handlers, one per family, made once when the actor registers. */
    private record Handlers(
            Handler<QuoteTick> quotes,
            Handler<TradeTick> trades,
            Handler<Bar> bars,
            Handler<MarkPriceUpdate> markPrices,
            Handler<IndexPriceUpdate> indexPrices,
            Handler<FundingRateUpdate> fundingRates,
            Handler<Instrument> instruments,
            Handler<Object> responses) {}

    /** An actor with {@code config}. */
    protected DataActor(DataActorConfig config) {
        super(config.componentId());
        this.config = config;
    }

    /** An actor whose config depends on its class, which is all {@code config} sees. */
    protected DataActor(Function<Class<?>, DataActorConfig> config) {
        super(type -> config.apply(type).componentId());
        this.config = config.apply(getClass());
    }

    /** An actor with the {@linkplain DataActorConfig#defaults() default config}. */
    protected DataActor() {
        this(DataActorConfig.defaults());
    }

    /** The actor's config. */
    public final DataActorConfig config() {
        return config;
    }

    // -- Registration ----------------------------------------------------------------------------

    /**
     * Registers the actor, makes it its clock's default time-event handler, and initializes it
     * ({@code READY}).
     *
     * @throws IllegalStateException if the actor is already registered; the first registration's
     *     dependencies are kept
     */
    @Override
    public void register(TraderId traderId, Clock clock, Cache cache, MessageBus msgbus,
            UuidSource uuids, LogSink logSink) {
        if (isRegistered()) {
            throw new IllegalStateException("DataActor " + componentId()
                    + " already registered with trader " + traderId());
        }
        super.register(traderId, clock, cache, msgbus, uuids, logSink);
        String id = componentId().value();
        handlers = new Handlers(
                handler(id + ".quotes", "quote", this::handleQuote),
                handler(id + ".trades", "trade", this::handleTrade),
                handler(id + ".bars", "bar", this::handleBar),
                handler(id + ".mark_prices", "mark price", this::handleMarkPrice),
                handler(id + ".index_prices", "index price", this::handleIndexPrice),
                handler(id + ".funding_rates", "funding rate", this::handleFundingRate),
                handler(id + ".instruments", "instrument", this::handleInstrument),
                handler(id + ".responses", "response", this::handleResponse));
        Consumer<TimeEvent> timeEvents = this::handleTimeEvent;
        clock.registerDefaultHandler(event -> deliver("time event", event, timeEvents));
        initialize();
    }

    /** A bus handler that delivers to {@code consumer}, through the callback queue when on. */
    private <T> Handler<T> handler(String id, String route, Consumer<T> consumer) {
        return Handler.of(id, message -> deliver(route, message, consumer));
    }

    // -- Hooks -----------------------------------------------------------------------------------

    /** Runs on start. The default logs upstream's warning that it was not overridden. */
    @Override
    protected void onStart() {
        if (isRegistered()) {
            log().warn("The `on_start` handler was called when not overridden, it's expected "
                    + "that any actions required when starting the actor occur here, such as "
                    + "subscribing/requesting data");
        }
    }

    /**
     * Runs before {@link #onTimeEvent}, for timers of the framework that a user's hook must not be
     * able to replace. A base class that uses it makes it final.
     */
    protected void beforeTimeEvent(TimeEvent event) {}

    /** Receives a time event from the clock's default handler. */
    protected void onTimeEvent(TimeEvent event) {}

    /** Receives a quote. */
    protected void onQuote(QuoteTick quote) {}

    /** Receives a trade. */
    protected void onTrade(TradeTick trade) {}

    /** Receives a bar. */
    protected void onBar(Bar bar) {}

    /** Receives a mark price. */
    protected void onMarkPrice(MarkPriceUpdate markPrice) {}

    /** Receives an index price. */
    protected void onIndexPrice(IndexPriceUpdate indexPrice) {}

    /** Receives a funding rate. */
    protected void onFundingRate(FundingRateUpdate fundingRate) {}

    /** Receives an instrument. */
    protected void onInstrument(Instrument instrument) {}

    /** Receives the quotes of a historical response. */
    protected void onHistoricalQuotes(List<QuoteTick> quotes) {}

    /** Receives the trades of a historical response. */
    protected void onHistoricalTrades(List<TradeTick> trades) {}

    /** Receives the bars of a historical response. */
    protected void onHistoricalBars(List<Bar> bars) {}

    /** Receives the funding rates of a historical response. */
    protected void onHistoricalFundingRates(List<FundingRateUpdate> fundingRates) {}

    /**
     * Receives each response envelope of a pending request after its payload hook, and the
     * terminal envelope of each completion group. A completing envelope has already completed
     * the request; a failure may carry partial data.
     */
    protected void onDataResponse(DataResponseEnvelope response) {}

    /** The actor's state to persist, as named byte arrays in order. The default is empty. */
    public SequencedMap<String, byte[]> onSave() {
        return new LinkedHashMap<>();
    }

    /** Receives the state {@link #onSave()} returned. The default ignores it. */
    public void onLoad(SequencedMap<String, byte[]> state) {}

    // -- Handlers --------------------------------------------------------------------------------

    /** Passes a time event to {@link #onTimeEvent} while running. */
    public final void handleTimeEvent(TimeEvent event) {
        if (skipsHooks()) {
            return;
        }
        try {
            beforeTimeEvent(event);
        } catch (RuntimeException e) {
            logHookError(e);
        }
        // Managed work can stop the actor; the hook still belongs to the same event.
        try {
            onTimeEvent(event);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes a quote to {@link #onQuote} while running. */
    public final void handleQuote(QuoteTick quote) {
        if (skipsHooks()) {
            return;
        }
        try {
            onQuote(quote);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes a trade to {@link #onTrade} while running. */
    public final void handleTrade(TradeTick trade) {
        if (skipsHooks()) {
            return;
        }
        try {
            onTrade(trade);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes a bar to {@link #onBar} while running. */
    public final void handleBar(Bar bar) {
        if (skipsHooks()) {
            return;
        }
        try {
            onBar(bar);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes a mark price to {@link #onMarkPrice} while running. */
    public final void handleMarkPrice(MarkPriceUpdate markPrice) {
        if (skipsHooks()) {
            return;
        }
        try {
            onMarkPrice(markPrice);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes an index price to {@link #onIndexPrice} while running. */
    public final void handleIndexPrice(IndexPriceUpdate indexPrice) {
        if (skipsHooks()) {
            return;
        }
        try {
            onIndexPrice(indexPrice);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes a funding rate to {@link #onFundingRate} while running. */
    public final void handleFundingRate(FundingRateUpdate fundingRate) {
        if (skipsHooks()) {
            return;
        }
        try {
            onFundingRate(fundingRate);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Passes an instrument to {@link #onInstrument} while running. */
    public final void handleInstrument(Instrument instrument) {
        if (skipsHooks()) {
            return;
        }
        try {
            onInstrument(instrument);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /**
     * Delivers a response to one of the actor's requests ({@code handle_response}), whatever the
     * actor's state. A {@link DataResponse} on its own is taken as completing, as upstream's
     * {@code send_response}. A response for a request that is not pending is dropped. The payload
     * goes to its hook ({@code onInstrument} for instruments, {@code onHistorical*} for lists),
     * then the envelope to {@link #onDataResponse}; groups made ready notify after the outermost
     * delivery returns.
     */
    public final void handleResponse(Object message) {
        DataResponseEnvelope envelope = switch (message) {
            case DataResponseEnvelope e -> e;
            case DataResponse r -> DataResponseEnvelope.of(r, true, null);
            default -> throw new IllegalArgumentException(
                    "not a data response: " + message.getClass().getName());
        };
        ActorRequests.Scope scope = requests.begin(envelope.correlationId());
        if (scope == null) {
            return;
        }
        try {
            DataResponse payload = envelope.response();
            if (payload != null) {
                deliverPayload(payload);
            }
            if (requests.complete(envelope, scope)) {
                runResponseHook(envelope, scope);
            }
        } finally {
            requests.leave(scope);
        }
        drainRequestGroups();
    }

    private void deliverPayload(DataResponse payload) {
        try {
            switch (payload) {
                case InstrumentResponse r -> onInstrument(r.data());
                case InstrumentsResponse r -> {
                    for (Instrument instrument : r.data()) {
                        try {
                            onInstrument(instrument);
                        } catch (RuntimeException e) {
                            logHookError(e);
                        }
                    }
                }
                case QuotesResponse r -> onHistoricalQuotes(r.data());
                case TradesResponse r -> onHistoricalTrades(r.data());
                case BarsResponse r -> onHistoricalBars(r.data());
                case FundingRatesResponse r -> onHistoricalFundingRates(r.data());
            }
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    /** Hands out ready group terminals while no delivery is open ({@code drain_request_groups}). */
    private void drainRequestGroups() {
        DataResponseEnvelope envelope;
        while ((envelope = requests.nextGroupResponse()) != null) {
            ActorRequests.Scope scope = requests.begin(envelope.correlationId());
            if (scope == null) {
                continue;
            }
            try {
                if (requests.complete(envelope, scope)) {
                    runResponseHook(envelope, scope);
                }
            } finally {
                requests.leave(scope);
            }
        }
    }

    private void runResponseHook(DataResponseEnvelope envelope, ActorRequests.Scope scope) {
        try {
            onDataResponse(envelope);
        } catch (RuntimeException e) {
            logHookError(e);
        }
        Consumer<UUID4> completion = requests.takeCompletion(envelope, scope);
        if (completion != null) {
            try {
                completion.accept(envelope.correlationId());
            } catch (RuntimeException e) {
                logHookError(e);
            }
        }
    }

    /** Logs what a hook threw, as upstream's {@code log_error}: the error's message alone. */
    protected final void logHookError(RuntimeException e) {
        String message = e.getMessage();
        log().error(message != null ? message : e.toString());
    }

    // -- Subscribing -----------------------------------------------------------------------------

    /**
     * Subscribes to quotes for each instrument. Duplicates are removed in first-occurrence order.
     *
     * @throws IllegalArgumentException "invalid quote subscription identifier list: ..." if the
     *     list is empty, spans venues without a client, or mixes synthetic and client routes
     *     without an external data client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeQuotes(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids;
        try {
            ids = IdentifierLists.instrumentIds(instrumentIds);
            IdentifierLists.ensureRoutableInstrumentIds(ids, clientId != null);
            checkQuoteRouting(ids, clientId);
        } catch (IllegalArgumentException e) {
            throw invalid("quote subscription identifier list", e);
        }
        Handlers h = handlers();
        acquire(Family.QUOTES, "quote",
                new SubscribeQuotes(ids, clientId, commonVenue(ids), uuids().next(), now(), null,
                        params),
                switchboard()::quotesTopic, p -> msgbus().subscribeQuotes(p, h.quotes()));
    }

    /** {@link #subscribeQuotes(List, ClientId, Params)} for one instrument. */
    public final void subscribeQuotes(InstrumentId instrumentId, @Nullable ClientId clientId,
            @Nullable Params params) {
        subscribeQuotes(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to trades for each instrument. The list is split by route: one command for its
     * client-routed members, and one for each synthetic venue.
     *
     * @throws IllegalArgumentException "invalid trade subscription identifier list: ..." if the
     *     list is empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeTrades(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids;
        try {
            ids = IdentifierLists.instrumentIds(instrumentIds);
            IdentifierLists.ensureRoutableInstrumentIds(ids, clientId != null);
        } catch (IllegalArgumentException e) {
            throw invalid("trade subscription identifier list", e);
        }
        Handlers h = handlers();
        for (TradeRoute route : tradeRoutes(ids)) {
            Venue syntheticVenue = route.syntheticVenue();
            Venue venue = syntheticVenue != null ? syntheticVenue : commonVenue(route.ids());
            acquire(Family.TRADES, "trade",
                    new SubscribeTrades(route.ids(), clientId, venue, uuids().next(), now(), null,
                            params),
                    switchboard()::tradesTopic, p -> msgbus().subscribeTrades(p, h.trades()));
        }
    }

    /** {@link #subscribeTrades(List, ClientId, Params)} for one instrument. */
    public final void subscribeTrades(InstrumentId instrumentId, @Nullable ClientId clientId,
            @Nullable Params params) {
        subscribeTrades(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to bars for each bar type, on the topic of its standard form: a composite bar
     * type and its standard form share one subscription, owned by whichever came first.
     *
     * @throws IllegalArgumentException "invalid bar subscription type list: ..." if the list is
     *     empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeBars(List<BarType> barTypes, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        List<BarType> types;
        try {
            types = IdentifierLists.barTypes(barTypes);
            IdentifierLists.ensureRoutableBarTypes(types, clientId != null);
        } catch (IllegalArgumentException e) {
            throw invalid("bar subscription type list", e);
        }
        Venue first = types.getFirst().instrumentId().venue();
        Venue venue = types.stream().allMatch(t -> t.instrumentId().venue().equals(first))
                ? first : null;
        var command = new SubscribeBars(types, clientId, venue, uuids().next(), now(), null,
                params);
        Handler<Bar> handler = handlers().bars();
        var acquired = new ArrayList<BarType>();
        for (BarType barType : command.barTypes()) {
            Topic topic = switchboard().barsTopic(barType.standard());
            if (subscriptions.add(Family.BARS, topic.value(), command.withBarTypes(barType))) {
                msgbus().subscribeBars(topic.asPattern(), handler);
                acquired.add(barType);
            }
        }
        if (!acquired.isEmpty()) {
            send(command.withBarTypes(acquired));
        }
    }

    /** {@link #subscribeBars(List, ClientId, Params)} for one bar type. */
    public final void subscribeBars(BarType barType, @Nullable ClientId clientId,
            @Nullable Params params) {
        subscribeBars(List.of(barType), clientId, params);
    }

    /**
     * Subscribes to mark prices for each instrument.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..." if
     *     the list is empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeMarkPrices(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handlers h = handlers();
        acquire(Family.MARK_PRICES, "mark price",
                new SubscribeMarkPrices(ids, clientId, commonVenue(ids), uuids().next(), now(),
                        null, params),
                switchboard()::markPriceTopic,
                p -> msgbus().subscribeMarkPrices(p, h.markPrices()));
    }

    /** {@link #subscribeMarkPrices(List, ClientId, Params)} for one instrument. */
    public final void subscribeMarkPrices(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        subscribeMarkPrices(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to index prices for each instrument.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..." if
     *     the list is empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeIndexPrices(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handlers h = handlers();
        acquire(Family.INDEX_PRICES, "index price",
                new SubscribeIndexPrices(ids, clientId, commonVenue(ids), uuids().next(), now(),
                        null, params),
                switchboard()::indexPriceTopic,
                p -> msgbus().subscribeIndexPrices(p, h.indexPrices()));
    }

    /** {@link #subscribeIndexPrices(List, ClientId, Params)} for one instrument. */
    public final void subscribeIndexPrices(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        subscribeIndexPrices(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to funding rates for each instrument.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..." if
     *     the list is empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeFundingRates(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handlers h = handlers();
        acquire(Family.FUNDING_RATES, "funding rate",
                new SubscribeFundingRates(ids, clientId, commonVenue(ids), uuids().next(), now(),
                        null, params),
                switchboard()::fundingRateTopic,
                p -> msgbus().subscribeFundingRates(p, h.fundingRates()));
    }

    /** {@link #subscribeFundingRates(List, ClientId, Params)} for one instrument. */
    public final void subscribeFundingRates(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        subscribeFundingRates(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to updates of each instrument's definition.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..." if
     *     the list is empty, spans venues without a client, or has more than one member with a
     *     synthetic one and no external data client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeInstrument(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids;
        try {
            ids = IdentifierLists.instrumentIds(instrumentIds);
            IdentifierLists.ensureRoutableInstrumentIds(ids, clientId != null);
            checkSubscriptionRoutes(ids, clientId);
        } catch (IllegalArgumentException e) {
            throw invalid("instrument subscription identifier list", e);
        }
        Handlers h = handlers();
        acquire(Family.INSTRUMENTS, "instrument",
                new SubscribeInstrument(ids, clientId, commonVenue(ids), uuids().next(), now(),
                        null, params),
                switchboard()::instrumentTopic,
                p -> msgbus().subscribeInstruments(p, h.instruments()));
    }

    /** {@link #subscribeInstrument(List, ClientId, Params)} for one instrument. */
    public final void subscribeInstrument(InstrumentId instrumentId, @Nullable ClientId clientId,
            @Nullable Params params) {
        subscribeInstrument(List.of(instrumentId), clientId, params);
    }

    /**
     * Subscribes to every instrument of {@code venue}.
     *
     * @throws IllegalStateException if the actor is not registered
     */
    public final void subscribeInstruments(Venue venue, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        var command = new SubscribeInstruments(clientId, venue, uuids().next(), now(), null,
                params);
        Pattern pattern = switchboard().instrumentsPattern(venue);
        if (subscriptions.add(Family.INSTRUMENTS, pattern.value(), command)) {
            msgbus().subscribeInstruments(pattern, handlers().instruments());
            send(command);
        } else {
            warnDuplicate("instrument", pattern.value());
        }
    }

    // -- Unsubscribing ---------------------------------------------------------------------------

    /**
     * Releases the quote subscriptions held for these instruments, with their retained
     * identities. {@code clientId} only checks the list can be routed, and {@code params} is not
     * used, as upstream.
     *
     * @throws IllegalArgumentException "invalid quote subscription identifier list: ..." if the
     *     list is empty or spans venues without a client; nothing changes
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeQuotes(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId, "quote");
        Handler<QuoteTick> handler = handlers().quotes();
        release(Family.QUOTES, ids, switchboard()::quotesTopic,
                p -> msgbus().unsubscribeQuotes(p, handler));
    }

    /** {@link #unsubscribeQuotes(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeQuotes(InstrumentId instrumentId, @Nullable ClientId clientId,
            @Nullable Params params) {
        unsubscribeQuotes(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the trade subscriptions held for these instruments, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid trade subscription identifier list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeTrades(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId, "trade");
        Handler<TradeTick> handler = handlers().trades();
        release(Family.TRADES, ids, switchboard()::tradesTopic,
                p -> msgbus().unsubscribeTrades(p, handler));
    }

    /** {@link #unsubscribeTrades(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeTrades(InstrumentId instrumentId, @Nullable ClientId clientId,
            @Nullable Params params) {
        unsubscribeTrades(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the bar subscriptions held for these bar types, by their standard form, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid bar subscription type list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeBars(List<BarType> barTypes, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        List<BarType> types;
        try {
            types = IdentifierLists.barTypes(barTypes);
            IdentifierLists.ensureRoutableBarTypes(types, clientId != null);
        } catch (IllegalArgumentException e) {
            throw invalid("bar subscription type list", e);
        }
        Handler<Bar> handler = handlers().bars();
        var retained = new ArrayList<SubscribeCommand>();
        for (BarType barType : types) {
            Topic topic = switchboard().barsTopic(barType.standard());
            SubscribeCommand identity = subscriptions.remove(Family.BARS, topic.value());
            if (identity != null) {
                msgbus().unsubscribeBars(topic.asPattern(), handler);
                retained.add(identity);
            }
        }
        sendReleases(retained);
    }

    /** {@link #unsubscribeBars(List, ClientId, Params)} for one bar type. */
    public final void unsubscribeBars(BarType barType, @Nullable ClientId clientId,
            @Nullable Params params) {
        unsubscribeBars(List.of(barType), clientId, params);
    }

    /**
     * Releases the mark price subscriptions held for these instruments, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeMarkPrices(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handler<MarkPriceUpdate> handler = handlers().markPrices();
        release(Family.MARK_PRICES, ids, switchboard()::markPriceTopic,
                p -> msgbus().unsubscribeMarkPrices(p, handler));
    }

    /** {@link #unsubscribeMarkPrices(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeMarkPrices(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        unsubscribeMarkPrices(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the index price subscriptions held for these instruments, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeIndexPrices(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handler<IndexPriceUpdate> handler = handlers().indexPrices();
        release(Family.INDEX_PRICES, ids, switchboard()::indexPriceTopic,
                p -> msgbus().unsubscribeIndexPrices(p, handler));
    }

    /** {@link #unsubscribeIndexPrices(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeIndexPrices(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        unsubscribeIndexPrices(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the funding rate subscriptions held for these instruments, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeFundingRates(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handler<FundingRateUpdate> handler = handlers().fundingRates();
        release(Family.FUNDING_RATES, ids, switchboard()::fundingRateTopic,
                p -> msgbus().unsubscribeFundingRates(p, handler));
    }

    /** {@link #unsubscribeFundingRates(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeFundingRates(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        unsubscribeFundingRates(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the instrument subscriptions held for these instruments, as
     * {@link #unsubscribeQuotes(List, ClientId, Params)}.
     *
     * @throws IllegalArgumentException "invalid instrument subscription identifier list: ..."
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeInstrument(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = routable(instrumentIds, clientId);
        Handler<Instrument> handler = handlers().instruments();
        release(Family.INSTRUMENTS, ids, switchboard()::instrumentTopic,
                p -> msgbus().unsubscribeInstruments(p, handler));
    }

    /** {@link #unsubscribeInstrument(List, ClientId, Params)} for one instrument. */
    public final void unsubscribeInstrument(InstrumentId instrumentId,
            @Nullable ClientId clientId, @Nullable Params params) {
        unsubscribeInstrument(List.of(instrumentId), clientId, params);
    }

    /**
     * Releases the subscription held for every instrument of {@code venue}, with its retained
     * identity; with none held, nothing is sent.
     *
     * @throws IllegalStateException if the actor is not registered
     */
    public final void unsubscribeInstruments(Venue venue, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        Pattern pattern = switchboard().instrumentsPattern(venue);
        SubscribeCommand identity = subscriptions.remove(Family.INSTRUMENTS, pattern.value());
        if (identity != null) {
            msgbus().unsubscribeInstruments(pattern, handlers().instruments());
            send(identity.toUnsubscribe(uuids().next(), now(), null));
        }
    }

    /**
     * Releases every held subscription: family by family (instruments, quotes, trades, bars,
     * mark prices, index prices, funding rates), in topic order within a family. List
     * subscriptions are released first, merged by acquisition; venue-wide instrument
     * subscriptions follow. First, every pending request and group is forgotten and the
     * requests' response handlers are taken off the bus ({@code clear_pending_requests}), so
     * late responses are dropped. Idempotent, and a no-op before registration.
     */
    @Override
    public void releaseSubscriptions() {
        Handlers h = handlers;
        if (h == null) {
            return;
        }
        for (UUID4 id : requests.clear()) {
            msgbus().takeResponseHandler(id);
        }
        var retained = new ArrayList<SubscribeCommand>();
        var venueWide = new ArrayList<SubscribeCommand>();
        for (Held held : subscriptions.drain()) {
            Pattern pattern = Pattern.of(held.topic());
            MessageBus bus = msgbus();
            switch (held.family()) {
                case INSTRUMENTS -> bus.unsubscribeInstruments(pattern, h.instruments());
                case QUOTES -> bus.unsubscribeQuotes(pattern, h.quotes());
                case TRADES -> bus.unsubscribeTrades(pattern, h.trades());
                case BARS -> bus.unsubscribeBars(pattern, h.bars());
                case MARK_PRICES -> bus.unsubscribeMarkPrices(pattern, h.markPrices());
                case INDEX_PRICES -> bus.unsubscribeIndexPrices(pattern, h.indexPrices());
                case FUNDING_RATES -> bus.unsubscribeFundingRates(pattern, h.fundingRates());
            }
            if (held.identity() instanceof SubscribeInstruments) {
                venueWide.add(held.identity());
            } else {
                retained.add(held.identity());
            }
        }
        sendReleases(retained);
        for (SubscribeCommand identity : venueWide) {
            send(identity.toUnsubscribe(uuids().next(), now(), null));
        }
    }

    // -- Requests --------------------------------------------------------------------------------

    /**
     * Requests the definitions of the instruments ({@code request_instrument}) and returns the
     * request ID. Responses go to {@link #onInstrument} and {@link #onDataResponse}.
     *
     * @param start the window's start, UNIX nanoseconds, or null; not after now
     * @param end the window's end, UNIX nanoseconds, or null; not after now, nor before start
     * @throws IllegalArgumentException if the list or the window is invalid; nothing is sent
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestInstrument(List<InstrumentId> instrumentIds, @Nullable Long start,
            @Nullable Long end, @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = requestable(instrumentIds, clientId);
        long now = checkWindow(start, end);
        return request(new RequestInstrument(ids, start, end, clientId, uuids().next(), now,
                params));
    }

    /** As {@link #requestInstrument(List, Long, Long, ClientId, Params)}, for one instrument. */
    public final UUID4 requestInstrument(InstrumentId instrumentId, @Nullable Long start,
            @Nullable Long end, @Nullable ClientId clientId, @Nullable Params params) {
        return requestInstrument(List.of(instrumentId), start, end, clientId, params);
    }

    /**
     * Requests the instrument definitions of a venue or client ({@code request_instruments}).
     *
     * @throws IllegalArgumentException if the window is invalid, or there is neither a venue
     *     nor a client
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestInstruments(@Nullable Venue venue, @Nullable Long start,
            @Nullable Long end, @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        long now = checkWindow(start, end);
        IdentifierLists.checkClientIdOrVenue(clientId, venue);
        return request(new RequestInstruments(start, end, clientId, venue, uuids().next(), now,
                params));
    }

    /**
     * Requests historical quotes ({@code request_quotes}). Responses go to
     * {@link #onHistoricalQuotes} and {@link #onDataResponse}.
     *
     * @param limit the most rows, or null; positive, and only for one instrument
     * @throws IllegalArgumentException if the list, the limit or the window is invalid
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestQuotes(List<InstrumentId> instrumentIds, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = requestable(instrumentIds, clientId);
        checkSingleLimit(ids, limit, "quotes");
        long now = checkWindow(start, end);
        return request(new RequestQuotes(ids, start, end, limit, clientId, uuids().next(), now,
                params));
    }

    /** As {@link #requestQuotes(List, Long, Long, Integer, ClientId, Params)}, for one. */
    public final UUID4 requestQuotes(InstrumentId instrumentId, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        return requestQuotes(List.of(instrumentId), start, end, limit, clientId, params);
    }

    /**
     * Requests historical trades ({@code request_trades}). Responses go to
     * {@link #onHistoricalTrades} and {@link #onDataResponse}.
     *
     * @param limit the most rows, or null; positive, and only for one instrument
     * @throws IllegalArgumentException if the list, the limit or the window is invalid
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestTrades(List<InstrumentId> instrumentIds, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = requestable(instrumentIds, clientId);
        checkSingleLimit(ids, limit, "trades");
        long now = checkWindow(start, end);
        return request(new RequestTrades(ids, start, end, limit, clientId, uuids().next(), now,
                params));
    }

    /** As {@link #requestTrades(List, Long, Long, Integer, ClientId, Params)}, for one. */
    public final UUID4 requestTrades(InstrumentId instrumentId, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        return requestTrades(List.of(instrumentId), start, end, limit, clientId, params);
    }

    /**
     * Requests historical funding rates ({@code request_funding_rates}). Responses go to
     * {@link #onHistoricalFundingRates} and {@link #onDataResponse}.
     *
     * @throws IllegalArgumentException if the list, the limit or the window is invalid
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestFundingRates(List<InstrumentId> instrumentIds,
            @Nullable Long start, @Nullable Long end, @Nullable Integer limit,
            @Nullable ClientId clientId, @Nullable Params params) {
        checkRegistered();
        List<InstrumentId> ids = requestable(instrumentIds, clientId);
        long now = checkWindow(start, end);
        return request(new RequestFundingRates(ids, start, end, limit, clientId, uuids().next(),
                now, params));
    }

    /** As {@link #requestFundingRates(List, Long, Long, Integer, ClientId, Params)}. */
    public final UUID4 requestFundingRates(InstrumentId instrumentId, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        return requestFundingRates(List.of(instrumentId), start, end, limit, clientId, params);
    }

    /**
     * Requests historical bars ({@code request_bars}). Responses go to {@link #onHistoricalBars}
     * and {@link #onDataResponse}. Bar types must be standard. Bar warm-up, which upstream
     * turns on with the {@code update_subscriptions} param, comes with indicators (phase 8)
     * and is refused until then.
     *
     * @throws IllegalArgumentException if the list, the limit or the window is invalid, a bar
     *     type is composite, or {@code update_subscriptions} is set
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestBars(List<BarType> barTypes, @Nullable Long start,
            @Nullable Long end, @Nullable Integer limit, @Nullable ClientId clientId,
            @Nullable Params params) {
        checkRegistered();
        List<BarType> types = IdentifierLists.barTypes(barTypes);
        IdentifierLists.ensureRoutableBarTypes(types, clientId != null);
        for (BarType barType : types) {
            if (barType instanceof BarType.Composite) {
                throw new IllegalArgumentException("Composite bar types are not supported for "
                        + "`request_bars`, was " + barType + "; request aggregation via the "
                        + "`bar_types` params instead");
            }
        }
        long now = checkWindow(start, end);
        if (params != null && params.getBoolean("update_subscriptions").orElse(false)) {
            throw new IllegalArgumentException(
                    "Bar warm-up (`update_subscriptions`) is not supported yet");
        }
        return request(new RequestBars(types, start, end, limit, clientId, uuids().next(), now,
                params));
    }

    /** As {@link #requestBars(List, Long, Long, Integer, ClientId, Params)}, for one. */
    public final UUID4 requestBars(BarType barType, @Nullable Long start, @Nullable Long end,
            @Nullable Integer limit, @Nullable ClientId clientId, @Nullable Params params) {
        return requestBars(List.of(barType), start, end, limit, clientId, params);
    }

    /**
     * Registers a completion group for this actor's requests and returns its ID
     * ({@code request_group}): {@code requestId}, or a new one. Each child keeps its own
     * delivery; once every child completes, the group sends one payload-free terminal envelope
     * to {@link #onDataResponse}, failed with the first failed child in the order given. Groups
     * may hold groups and share children. A group of completed requests notifies before this
     * method returns, unless a response is being delivered, when it notifies after that
     * delivery. Completed IDs stay groupable until the requests are cleared.
     *
     * @throws IllegalArgumentException if the list is empty or holds a duplicate or unknown ID,
     *     or the group ID is in use; nothing is registered then
     * @throws IllegalStateException if the actor is not registered
     */
    public final UUID4 requestGroup(List<UUID4> requestIds, @Nullable UUID4 requestId) {
        checkRegistered();
        UUID4 id = requests.registerGroup(requestIds, requestId, uuids()::next);
        attachCompletion(id);
        drainRequestGroups();
        return id;
    }

    /** Whether the actor awaits completion of {@code requestId}, a request or a group. */
    public final boolean isPendingRequest(UUID4 requestId) {
        return requests.isPending(requestId);
    }

    /** The actor's pending requests and groups, in registration order. */
    public final List<UUID4> pendingRequests() {
        return requests.pending();
    }

    /** Registers the response handler and the request, then sends it. */
    private UUID4 request(RequestCommand command) {
        UUID4 id = command.requestId();
        msgbus().registerResponseHandler(id, handlers().responses());
        requests.register(id);
        attachCompletion(id);
        send(command);
        return id;
    }

    /**
     * Sets what the next request or group runs, with its ID, when it completes: after
     * {@link #onDataResponse} for its completing envelope, whether it failed or not, and even if
     * that hook throws. It never runs if the requests are cleared first. What it throws is logged.
     *
     * <p>It is set beforehand because a request may be answered before it returns its ID. A caller
     * whose request is refused must set it back to null.
     */
    protected final void setNextCompletion(@Nullable Consumer<UUID4> completion) {
        nextCompletion = completion;
    }

    private void attachCompletion(UUID4 requestId) {
        Consumer<UUID4> completion = nextCompletion;
        if (completion != null) {
            nextCompletion = null;
            requests.onCompletion(requestId, completion);
        }
    }

    /** Normalizes and checks a request's instrument list, unwrapped as upstream's. */
    private static List<InstrumentId> requestable(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId) {
        List<InstrumentId> ids = IdentifierLists.instrumentIds(instrumentIds);
        IdentifierLists.ensureRoutableInstrumentIds(ids, clientId != null);
        return ids;
    }

    private static void checkSingleLimit(List<InstrumentId> ids, @Nullable Integer limit,
            String kind) {
        if (ids.size() != 1 && limit != null) {
            throw new IllegalArgumentException(
                    "A record limit is unsupported for multi-instrument " + kind + " requests");
        }
    }

    /**
     * Checks the window against the clock ({@code check_timestamps}) and returns now.
     *
     * @throws IllegalArgumentException if start or end is after now, or start after end
     */
    private long checkWindow(@Nullable Long start, @Nullable Long end) {
        long now = now();
        if (start != null && start > now) {
            throw new IllegalArgumentException("start was > now");
        }
        if (end != null && end > now) {
            throw new IllegalArgumentException("end was > now");
        }
        if (start != null && end != null && start > end) {
            throw new IllegalArgumentException("start was > end");
        }
        return now;
    }

    // -- Other calls -----------------------------------------------------------------------------

    /**
     * Publishes a {@link ShutdownSystem} command on {@code commands.system.shutdown}.
     *
     * @throws IllegalStateException if the actor is not registered
     */
    public final void shutdownSystem(@Nullable String reason) {
        checkRegistered();
        var command = new ShutdownSystem(traderId(), componentId(), reason, uuids().next(), now(),
                null);
        msgbus().publish(Switchboard.SHUTDOWN_SYSTEM_TOPIC, command);
    }

    /** How many instrument subscriptions (by ID or by venue) the actor holds. */
    public final int instrumentHandlerCount() {
        return subscriptions.count(Family.INSTRUMENTS);
    }

    /** How many quote topics the actor holds. */
    public final int quoteHandlerCount() {
        return subscriptions.count(Family.QUOTES);
    }

    /** How many trade topics the actor holds. */
    public final int tradeHandlerCount() {
        return subscriptions.count(Family.TRADES);
    }

    /** How many bar topics the actor holds. */
    public final int barHandlerCount() {
        return subscriptions.count(Family.BARS);
    }

    /** How many mark price topics the actor holds. */
    public final int markPriceHandlerCount() {
        return subscriptions.count(Family.MARK_PRICES);
    }

    /** How many index price topics the actor holds. */
    public final int indexPriceHandlerCount() {
        return subscriptions.count(Family.INDEX_PRICES);
    }

    /** How many funding rate topics the actor holds. */
    public final int fundingRateHandlerCount() {
        return subscriptions.count(Family.FUNDING_RATES);
    }

    /** Whether the actor holds the quote topic. */
    public final boolean hasQuoteHandler(String topic) {
        return subscriptions.contains(Family.QUOTES, topic);
    }

    /** Whether the actor holds the trade topic. */
    public final boolean hasTradeHandler(String topic) {
        return subscriptions.contains(Family.TRADES, topic);
    }

    /** Whether the actor holds the bar topic. */
    public final boolean hasBarHandler(String topic) {
        return subscriptions.contains(Family.BARS, topic);
    }

    // -- Internals -------------------------------------------------------------------------------

    /**
     * Holds each member's topic not yet held, with that member's projection of {@code command}
     * as its identity, and sends one command for the members acquired, if any.
     */
    private <C extends SubscribeCommand & InstrumentListCommand<C>> void acquire(Family family,
            String kind, C command, Function<InstrumentId, Topic> topicOf,
            Consumer<Pattern> subscribe) {
        var acquired = new ArrayList<InstrumentId>();
        for (InstrumentId id : command.instrumentIds()) {
            Topic topic = topicOf.apply(id);
            if (subscriptions.add(family, topic.value(), command.withInstrumentIds(id))) {
                subscribe.accept(topic.asPattern());
                acquired.add(id);
            } else {
                warnDuplicate(kind, topic.value());
            }
        }
        if (!acquired.isEmpty()) {
            send(command.withInstrumentIds(acquired));
        }
    }

    /** Stops holding each member's topic and sends the releases of those that were held. */
    private void release(Family family, List<InstrumentId> ids,
            Function<InstrumentId, Topic> topicOf,
            Consumer<Pattern> unsubscribe) {
        var retained = new ArrayList<SubscribeCommand>();
        for (InstrumentId id : ids) {
            Topic topic = topicOf.apply(id);
            SubscribeCommand identity = subscriptions.remove(family, topic.value());
            if (identity != null) {
                unsubscribe.accept(topic.asPattern());
                retained.add(identity);
            }
        }
        sendReleases(retained);
    }

    /**
     * Sends the releases of retained list identities ({@code release_subscriptions}): grouped by
     * the command that acquired them, in first-seen order, merged with
     * {@link UnsubscribeCommand#group}, each with a new command ID and the clock's time.
     */
    private void sendReleases(List<SubscribeCommand> retained) {
        if (retained.isEmpty()) {
            return;
        }
        long tsInit = now();
        // Keyed by acquisition ID; a LinkedHashMap, so groups go out in first-seen order.
        var releases = new LinkedHashMap<UUID4, List<UnsubscribeCommand>>();
        for (SubscribeCommand identity : retained) {
            UUID4 acquisitionId = identity.commandId();
            releases.computeIfAbsent(acquisitionId, k -> new ArrayList<>())
                    .add(identity.toUnsubscribe(acquisitionId, tsInit, null));
        }
        for (List<UnsubscribeCommand> group : releases.values()) {
            for (UnsubscribeCommand command : UnsubscribeCommand.group(group)) {
                send(command.withCommandId(uuids().next()));
            }
        }
    }

    /**
     * Sends a command to the data engine's queue ({@code send_data_cmd}); a request also counts
     * as one on the bus, as upstream's {@code send_data_command}.
     */
    private void send(DataCommand command) {
        if (config.logCommands()) {
            log().info("[CMD]--> " + command);
        }
        if (command instanceof RequestCommand) {
            msgbus().sendRequest(DataCommand.class, Switchboard.DATA_ENGINE_QUEUE_EXECUTE,
                    command);
        } else {
            msgbus().send(DataCommand.class, Switchboard.DATA_ENGINE_QUEUE_EXECUTE, command);
        }
    }

    /** A list of the members' routes, in first-occurrence order of each route. */
    private record TradeRoute(@Nullable Venue syntheticVenue, List<InstrumentId> ids) {}

    /** Splits trade members into their client route and one route per synthetic venue. */
    private static List<TradeRoute> tradeRoutes(List<InstrumentId> ids) {
        var keys = new ArrayList<@Nullable Venue>();
        var members = new ArrayList<List<InstrumentId>>();
        for (InstrumentId id : ids) {
            Venue key = id.isSynthetic() ? id.venue() : null;
            int index = keys.indexOf(key);
            if (index < 0) {
                keys.add(key);
                members.add(new ArrayList<>(List.of(id)));
            } else {
                members.get(index).add(id);
            }
        }
        var routes = new ArrayList<TradeRoute>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            routes.add(new TradeRoute(keys.get(i), List.copyOf(members.get(i))));
        }
        return routes;
    }

    /**
     * Upstream's {@code quote_routing} without spreads: the members must all be synthetic or all
     * client-routed, unless the client is an external data client.
     */
    private void checkQuoteRouting(List<InstrumentId> ids, @Nullable ClientId clientId) {
        if (clientId != null && cache().isExternalDataClient(clientId)) {
            return;
        }
        boolean synthetic = ids.getFirst().isSynthetic();
        for (InstrumentId id : ids) {
            if (id.isSynthetic() != synthetic) {
                throw new IllegalArgumentException(
                        "quote identifier lists cannot mix client, synthetic, and spread routes");
            }
        }
    }

    /**
     * Upstream's {@code ensure_subscription_routes}: a list of more than one member with a
     * synthetic one needs an external data client.
     */
    private void checkSubscriptionRoutes(List<InstrumentId> ids, @Nullable ClientId clientId) {
        boolean external = clientId != null && cache().isExternalDataClient(clientId);
        if (!external && ids.size() > 1 && ids.stream().anyMatch(InstrumentId::isSynthetic)) {
            throw new IllegalArgumentException(
                    "Cannot subscribe synthetic instruments for this data type");
        }
    }

    /** Normalizes and checks an instrument list, as the instrument-level families do. */
    private static List<InstrumentId> routable(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId) {
        return routable(instrumentIds, clientId, "instrument");
    }

    private static List<InstrumentId> routable(List<InstrumentId> instrumentIds,
            @Nullable ClientId clientId, String kind) {
        try {
            List<InstrumentId> ids = IdentifierLists.instrumentIds(instrumentIds);
            IdentifierLists.ensureRoutableInstrumentIds(ids, clientId != null);
            return ids;
        } catch (IllegalArgumentException e) {
            throw invalid(kind + " subscription identifier list", e);
        }
    }

    private static IllegalArgumentException invalid(String what, IllegalArgumentException e) {
        return new IllegalArgumentException("invalid " + what + ": " + e.getMessage(), e);
    }

    /** The venue every member shares, or null. */
    private static @Nullable Venue commonVenue(List<InstrumentId> ids) {
        Venue first = ids.getFirst().venue();
        for (InstrumentId id : ids) {
            if (!id.venue().equals(first)) {
                return null;
            }
        }
        return first;
    }

    private void warnDuplicate(String kind, String topic) {
        log().warn("Actor " + componentId() + " attempted duplicate " + kind
                + " subscription to '" + topic + "'");
    }

    private void checkRegistered() {
        if (!isRegistered()) {
            throw new IllegalStateException(NOT_REGISTERED);
        }
    }

    private Handlers handlers() {
        Handlers h = handlers;
        if (h == null) {
            throw new IllegalStateException(NOT_REGISTERED);
        }
        return h;
    }

    private Switchboard switchboard() {
        return msgbus().switchboard();
    }

    private long now() {
        return clock().timestampNs();
    }
}
