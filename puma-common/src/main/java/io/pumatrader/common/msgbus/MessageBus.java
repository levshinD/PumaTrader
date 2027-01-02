// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/core.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/msgbus/api.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEventHandler;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * The message bus ({@code MessageBus}): publish and subscribe, point-to-point endpoints, and
 * request and response, with a {@link BusTap} that sees every message first.
 *
 * <p>Every subscription, publish, endpoint and send belongs to a channel, the message type. A
 * publish reaches only the subscriptions of its own channel, as upstream keeps a router per type
 * and an {@code Any} path apart. The untyped methods ({@link #subscribe}, {@link #publish},
 * {@link #registerEndpoint}, {@link #send}) are the {@code Object} channel, upstream's {@code Any}
 * path; the typed ones ({@link #publishQuote} and the like) fix the channel. Within a channel the
 * delivery order is {@link Subscription#DELIVERY_ORDER}.
 *
 * <p>Each publish, response and time event is one publication, covering the tap and every
 * handler it reaches. When the {@link CallbackQueue} is on, the callbacks that those handlers
 * queue run in the order of their publications. A send opens none, as upstream.
 *
 * <p>The bus is owned by one thread, the engine thread, and has no locks. The first call binds
 * it to its thread, and an assertion checks the thread on every call after that.
 */
public final class MessageBus {

    private final TraderId traderId;
    private final UUID4 instanceId;
    private final String name;
    private final Switchboard switchboard = new Switchboard();
    private final CallbackQueue callbacks;

    private final Router<Object> anyRouter = new Router<>();
    private final Router<QuoteTick> quotes = new Router<>();
    private final Router<TradeTick> trades = new Router<>();
    private final Router<Bar> bars = new Router<>();
    private final Router<MarkPriceUpdate> markPrices = new Router<>();
    private final Router<IndexPriceUpdate> indexPrices = new Router<>();
    private final Router<FundingRateUpdate> fundingRates = new Router<>();
    private final Router<Instrument> instruments = new Router<>();
    private final Router<OrderEvent> orderEvents = new Router<>();
    private final Router<PositionEvent> positionEvents = new Router<>();
    /** Channels for other types, by class name: looked up, and cleared, never iterated. */
    private final TreeMap<String, Router<?>> otherRouters = new TreeMap<>();

    private final EndpointMap<Object> anyEndpoints = new EndpointMap<>();
    private final EndpointMap<QuoteTick> quoteEndpoints = new EndpointMap<>();
    private final EndpointMap<TradeTick> tradeEndpoints = new EndpointMap<>();
    private final EndpointMap<Bar> barEndpoints = new EndpointMap<>();
    private final EndpointMap<OrderEvent> orderEventEndpoints = new EndpointMap<>();
    private final TreeMap<String, EndpointMap<?>> otherEndpoints = new TreeMap<>();

    /** Looked up by correlation ID, never iterated. */
    private final HashMap<UUID4, Handler<Object>> responseHandlers = new HashMap<>();

    private long sentCount;
    private long reqCount;
    private long resCount;
    private long pubCount;
    private @Nullable BusTap tap;
    private @Nullable Thread owner;

    /** A bus named {@code MessageBus}. */
    public MessageBus(TraderId traderId, UUID4 instanceId) {
        this(traderId, instanceId, null);
    }

    /** A bus with its own {@link CallbackQueue}, which is off. */
    public MessageBus(TraderId traderId, UUID4 instanceId, @Nullable String name) {
        this(traderId, instanceId, name, new CallbackQueue());
    }

    /** A bus that delivers the callbacks of actors and strategies through {@code callbacks}. */
    public MessageBus(TraderId traderId, UUID4 instanceId, @Nullable String name,
            CallbackQueue callbacks) {
        this.traderId = traderId;
        this.instanceId = instanceId;
        this.name = name != null ? name : "MessageBus";
        this.callbacks = callbacks;
    }

    public TraderId traderId() {
        return traderId;
    }

    public UUID4 instanceId() {
        return instanceId;
    }

    public String name() {
        return name;
    }

    public Switchboard switchboard() {
        return switchboard;
    }

    /** The queue of callbacks into actors and strategies, which the runtime drains. */
    public CallbackQueue callbacks() {
        return callbacks;
    }

    // --- Untyped channel (upstream's Any path) --------------------------------------------------

    /**
     * Subscribes {@code handler} to every topic matching {@code pattern}, on the untyped channel.
     * Subscribing the same pattern and handler ID again does nothing.
     *
     * <p>A priority above 0 delivers before the core components; assign one only when certain.
     */
    public void subscribe(Pattern pattern, Handler<Object> handler, int priority) {
        subscribeTo(anyRouter, pattern, handler, priority);
    }

    /** As {@link #subscribe(Pattern, Handler, int)}, with priority 0. */
    public void subscribe(Pattern pattern, Handler<Object> handler) {
        subscribeTo(anyRouter, pattern, handler, 0);
    }

    /** Removes the handler's subscription to this pattern; its other patterns stay. */
    public void unsubscribe(Pattern pattern, Handler<?> handler) {
        checkThread();
        anyRouter.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the untyped channel. */
    public void publish(Topic topic, Object message) {
        publishTo(anyRouter, topic, message);
    }

    /** Whether the handler is subscribed to the pattern on the untyped channel. */
    public boolean isSubscribed(String pattern, Handler<?> handler) {
        return anyRouter.isSubscribed(Pattern.of(pattern), handler.id());
    }

    /**
     * Whether a subscription on the untyped channel matches the topic.
     *
     * @throws IllegalArgumentException if {@code topic} is not a valid topic
     */
    public boolean hasSubscribers(String topic) {
        return subscriptionsCount(topic) > 0;
    }

    /**
     * The subscriptions on the untyped channel matching the topic.
     *
     * @throws IllegalArgumentException if {@code topic} is not a valid topic
     */
    public int subscriptionsCount(String topic) {
        return anyRouter.subscriberCount(Topic.of(topic));
    }

    /** The untyped channel's subscriptions matching the topic, in delivery order. */
    public List<Subscription<?>> matchingSubscriptions(Topic topic) {
        return anyRouter.matchingSubscriptions(topic);
    }

    /** The untyped channel's subscriptions, in delivery order. */
    public List<Subscription<Object>> subscriptions() {
        return anyRouter.subscriptions();
    }

    /** The untyped channel's patterns, one per subscription, in delivery order. */
    public List<String> patterns() {
        return anyRouter.patterns();
    }

    /** The untyped channel's handler IDs, one per subscription, in delivery order. */
    public List<String> subscriptionHandlerIds() {
        return anyRouter.handlerIds();
    }

    // --- Typed channels -------------------------------------------------------------------------

    /** Subscribes on the channel of {@code type}. */
    public <T> void subscribe(Class<T> type, Pattern pattern, Handler<? super T> handler,
            int priority) {
        subscribeTo(router(type), pattern, handler, priority);
    }

    public <T> void unsubscribe(Class<T> type, Pattern pattern, Handler<?> handler) {
        checkThread();
        router(type).unsubscribe(pattern, handler.id());
    }

    /** Publishes on the channel of {@code type}. */
    public <T> void publish(Class<T> type, Topic topic, T message) {
        publishTo(router(type), topic, message);
    }

    public <T> boolean isSubscribed(Class<T> type, Pattern pattern, Handler<?> handler) {
        return router(type).isSubscribed(pattern, handler.id());
    }

    /** The subscriptions on the channel of {@code type} that match the topic. */
    public <T> int subscriberCount(Class<T> type, Topic topic) {
        return router(type).subscriberCount(topic);
    }

    /** The subscriptions on the channel of {@code type} whose pattern is exactly the topic. */
    public <T> int exactSubscriberCount(Class<T> type, Topic topic) {
        return router(type).exactSubscriberCount(topic);
    }

    /** The patterns on the channel of {@code type}, in delivery order. */
    public <T> List<String> patterns(Class<T> type) {
        return router(type).patterns();
    }

    /** Subscribes to QuoteTick messages on topics matching {@code pattern}. */
    public void subscribeQuotes(Pattern pattern, Handler<? super QuoteTick> handler, int priority) {
        subscribeTo(quotes, pattern, handler, priority);
    }

    /** As {@link #subscribeQuotes(Pattern, Handler, int)}, with priority 0. */
    public void subscribeQuotes(Pattern pattern, Handler<? super QuoteTick> handler) {
        subscribeTo(quotes, pattern, handler, 0);
    }

    public void unsubscribeQuotes(Pattern pattern, Handler<?> handler) {
        quotes.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the QuoteTick channel. */
    public void publishQuote(Topic topic, QuoteTick quote) {
        publishTo(quotes, topic, quote);
    }

    /** Subscribes to TradeTick messages on topics matching {@code pattern}. */
    public void subscribeTrades(Pattern pattern, Handler<? super TradeTick> handler, int priority) {
        subscribeTo(trades, pattern, handler, priority);
    }

    /** As {@link #subscribeTrades(Pattern, Handler, int)}, with priority 0. */
    public void subscribeTrades(Pattern pattern, Handler<? super TradeTick> handler) {
        subscribeTo(trades, pattern, handler, 0);
    }

    public void unsubscribeTrades(Pattern pattern, Handler<?> handler) {
        trades.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the TradeTick channel. */
    public void publishTrade(Topic topic, TradeTick trade) {
        publishTo(trades, topic, trade);
    }

    /** Subscribes to Bar messages on topics matching {@code pattern}. */
    public void subscribeBars(Pattern pattern, Handler<? super Bar> handler, int priority) {
        subscribeTo(bars, pattern, handler, priority);
    }

    /** As {@link #subscribeBars(Pattern, Handler, int)}, with priority 0. */
    public void subscribeBars(Pattern pattern, Handler<? super Bar> handler) {
        subscribeTo(bars, pattern, handler, 0);
    }

    public void unsubscribeBars(Pattern pattern, Handler<?> handler) {
        bars.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the Bar channel. */
    public void publishBar(Topic topic, Bar bar) {
        publishTo(bars, topic, bar);
    }

    /** Subscribes to MarkPriceUpdate messages on topics matching {@code pattern}. */
    public void subscribeMarkPrices(Pattern pattern, Handler<? super MarkPriceUpdate> handler, int priority) {
        subscribeTo(markPrices, pattern, handler, priority);
    }

    /** As {@link #subscribeMarkPrices(Pattern, Handler, int)}, with priority 0. */
    public void subscribeMarkPrices(Pattern pattern, Handler<? super MarkPriceUpdate> handler) {
        subscribeTo(markPrices, pattern, handler, 0);
    }

    public void unsubscribeMarkPrices(Pattern pattern, Handler<?> handler) {
        markPrices.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the MarkPriceUpdate channel. */
    public void publishMarkPrice(Topic topic, MarkPriceUpdate markPrice) {
        publishTo(markPrices, topic, markPrice);
    }

    /** Subscribes to IndexPriceUpdate messages on topics matching {@code pattern}. */
    public void subscribeIndexPrices(Pattern pattern, Handler<? super IndexPriceUpdate> handler, int priority) {
        subscribeTo(indexPrices, pattern, handler, priority);
    }

    /** As {@link #subscribeIndexPrices(Pattern, Handler, int)}, with priority 0. */
    public void subscribeIndexPrices(Pattern pattern, Handler<? super IndexPriceUpdate> handler) {
        subscribeTo(indexPrices, pattern, handler, 0);
    }

    public void unsubscribeIndexPrices(Pattern pattern, Handler<?> handler) {
        indexPrices.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the IndexPriceUpdate channel. */
    public void publishIndexPrice(Topic topic, IndexPriceUpdate indexPrice) {
        publishTo(indexPrices, topic, indexPrice);
    }

    /** Subscribes to FundingRateUpdate messages on topics matching {@code pattern}. */
    public void subscribeFundingRates(Pattern pattern, Handler<? super FundingRateUpdate> handler, int priority) {
        subscribeTo(fundingRates, pattern, handler, priority);
    }

    /** As {@link #subscribeFundingRates(Pattern, Handler, int)}, with priority 0. */
    public void subscribeFundingRates(Pattern pattern, Handler<? super FundingRateUpdate> handler) {
        subscribeTo(fundingRates, pattern, handler, 0);
    }

    public void unsubscribeFundingRates(Pattern pattern, Handler<?> handler) {
        fundingRates.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the FundingRateUpdate channel. */
    public void publishFundingRate(Topic topic, FundingRateUpdate fundingRate) {
        publishTo(fundingRates, topic, fundingRate);
    }

    /** Subscribes to Instrument messages on topics matching {@code pattern}. */
    public void subscribeInstruments(Pattern pattern, Handler<? super Instrument> handler, int priority) {
        subscribeTo(instruments, pattern, handler, priority);
    }

    /** As {@link #subscribeInstruments(Pattern, Handler, int)}, with priority 0. */
    public void subscribeInstruments(Pattern pattern, Handler<? super Instrument> handler) {
        subscribeTo(instruments, pattern, handler, 0);
    }

    public void unsubscribeInstruments(Pattern pattern, Handler<?> handler) {
        instruments.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the Instrument channel. */
    public void publishInstrument(Topic topic, Instrument instrument) {
        publishTo(instruments, topic, instrument);
    }

    /** Subscribes to OrderEvent messages on topics matching {@code pattern}. */
    public void subscribeOrderEvents(Pattern pattern, Handler<? super OrderEvent> handler, int priority) {
        subscribeTo(orderEvents, pattern, handler, priority);
    }

    /** As {@link #subscribeOrderEvents(Pattern, Handler, int)}, with priority 0. */
    public void subscribeOrderEvents(Pattern pattern, Handler<? super OrderEvent> handler) {
        subscribeTo(orderEvents, pattern, handler, 0);
    }

    public void unsubscribeOrderEvents(Pattern pattern, Handler<?> handler) {
        orderEvents.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the OrderEvent channel. */
    public void publishOrderEvent(Topic topic, OrderEvent orderEvent) {
        publishTo(orderEvents, topic, orderEvent);
    }

    /** Subscribes to PositionEvent messages on topics matching {@code pattern}. */
    public void subscribePositionEvents(Pattern pattern, Handler<? super PositionEvent> handler, int priority) {
        subscribeTo(positionEvents, pattern, handler, priority);
    }

    /** As {@link #subscribePositionEvents(Pattern, Handler, int)}, with priority 0. */
    public void subscribePositionEvents(Pattern pattern, Handler<? super PositionEvent> handler) {
        subscribeTo(positionEvents, pattern, handler, 0);
    }

    public void unsubscribePositionEvents(Pattern pattern, Handler<?> handler) {
        positionEvents.unsubscribe(pattern, handler.id());
    }

    /** Publishes on the PositionEvent channel. */
    public void publishPositionEvent(Topic topic, PositionEvent positionEvent) {
        publishTo(positionEvents, topic, positionEvent);
    }

    public void registerQuoteEndpoint(Endpoint endpoint, Handler<? super QuoteTick> handler) {
        checkThread();
        quoteEndpoints.register(endpoint, handler);
    }

    public boolean hasQuoteEndpoint(Endpoint endpoint) {
        return quoteEndpoints.isRegistered(endpoint);
    }

    /** Sends on the QuoteTick endpoint channel. */
    public void sendQuote(Endpoint endpoint, QuoteTick quote) {
        sendTo(quoteEndpoints, endpoint, quote, false);
    }

    public void registerTradeEndpoint(Endpoint endpoint, Handler<? super TradeTick> handler) {
        checkThread();
        tradeEndpoints.register(endpoint, handler);
    }

    public boolean hasTradeEndpoint(Endpoint endpoint) {
        return tradeEndpoints.isRegistered(endpoint);
    }

    /** Sends on the TradeTick endpoint channel. */
    public void sendTrade(Endpoint endpoint, TradeTick trade) {
        sendTo(tradeEndpoints, endpoint, trade, false);
    }

    public void registerBarEndpoint(Endpoint endpoint, Handler<? super Bar> handler) {
        checkThread();
        barEndpoints.register(endpoint, handler);
    }

    public boolean hasBarEndpoint(Endpoint endpoint) {
        return barEndpoints.isRegistered(endpoint);
    }

    /** Sends on the Bar endpoint channel. */
    public void sendBar(Endpoint endpoint, Bar bar) {
        sendTo(barEndpoints, endpoint, bar, false);
    }

    public void registerOrderEventEndpoint(Endpoint endpoint, Handler<? super OrderEvent> handler) {
        checkThread();
        orderEventEndpoints.register(endpoint, handler);
    }

    public boolean hasOrderEventEndpoint(Endpoint endpoint) {
        return orderEventEndpoints.isRegistered(endpoint);
    }

    /** Sends on the OrderEvent endpoint channel. */
    public void sendOrderEvent(Endpoint endpoint, OrderEvent orderEvent) {
        sendTo(orderEventEndpoints, endpoint, orderEvent, false);
    }

    // --- Point to point -------------------------------------------------------------------------

    /** Registers the handler at the endpoint on the untyped channel, replacing any there. */
    public void registerEndpoint(Endpoint endpoint, Handler<Object> handler) {
        checkThread();
        anyEndpoints.register(endpoint, handler);
    }

    public void deregisterEndpoint(Endpoint endpoint) {
        checkThread();
        anyEndpoints.deregister(endpoint);
    }

    /** Whether a handler is registered at the endpoint on the untyped channel. */
    public boolean isRegistered(Endpoint endpoint) {
        return anyEndpoints.isRegistered(endpoint);
    }

    /**
     * Whether a handler is registered at the endpoint name. An invalid name is never
     * registered.
     */
    public boolean hasEndpoint(String endpoint) {
        try {
            return isRegistered(Endpoint.of(endpoint));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** The handler at the endpoint on the untyped channel, if any. */
    public @Nullable Handler<Object> endpoint(Endpoint endpoint) {
        return anyEndpoints.get(endpoint);
    }

    /** The untyped channel's endpoints, in registration order. */
    public List<String> endpoints() {
        return anyEndpoints.endpoints();
    }

    /** Sends to the endpoint's handler on the untyped channel; with none, nothing happens. */
    public void send(Endpoint endpoint, Object message) {
        sendTo(anyEndpoints, endpoint, message, false);
    }

    public <T> void registerEndpoint(Class<T> type, Endpoint endpoint,
            Handler<? super T> handler) {
        checkThread();
        endpoints(type).register(endpoint, handler);
    }

    public <T> void deregisterEndpoint(Class<T> type, Endpoint endpoint) {
        checkThread();
        endpoints(type).deregister(endpoint);
    }

    public <T> boolean isRegistered(Class<T> type, Endpoint endpoint) {
        return endpoints(type).isRegistered(endpoint);
    }

    /** Sends on the endpoint channel of {@code type}. */
    public <T> void send(Class<T> type, Endpoint endpoint, T message) {
        sendTo(endpoints(type), endpoint, message, false);
    }

    /**
     * Sends a request on the endpoint channel of {@code type}: as {@link #send}, and it also
     * counts as a request when the endpoint has a handler ({@code DataCommand::Request}).
     */
    public <T> void sendRequest(Class<T> type, Endpoint endpoint, T request) {
        sendTo(endpoints(type), endpoint, request, true);
    }

    // --- Request and response -------------------------------------------------------------------

    /**
     * Registers the handler for the responses to a request.
     *
     * @throws IllegalArgumentException if the correlation ID already has a handler
     */
    public void registerResponseHandler(UUID4 correlationId, Handler<Object> handler) {
        checkThread();
        if (responseHandlers.containsKey(correlationId)) {
            throw new IllegalArgumentException("Correlation ID <" + correlationId
                    + "> already has a registered handler");
        }
        responseHandlers.put(correlationId, handler);
    }

    public @Nullable Handler<Object> responseHandler(UUID4 correlationId) {
        return responseHandlers.get(correlationId);
    }

    /** How many response handlers are registered ({@code correlation_index.len()}). */
    public int responseHandlerCount() {
        return responseHandlers.size();
    }

    /** Removes and returns the handler for the correlation ID. */
    public @Nullable Handler<Object> takeResponseHandler(UUID4 correlationId) {
        checkThread();
        return responseHandlers.remove(correlationId);
    }

    /** Sends a complete response: its handler runs once, and is removed first. */
    public void sendResponse(UUID4 correlationId, Object response) {
        sendResponse(correlationId, response, true);
    }

    /**
     * Sends a response ({@code send_response_envelope}). A complete response removes the
     * handler before it runs, so the handler may register a new one for the same ID; a partial
     * response leaves it. With no handler, nothing happens. Every response counts.
     */
    public void sendResponse(UUID4 correlationId, Object response, boolean completed) {
        checkThread();
        if (!callbacks.isQueued()) {
            deliverResponse(correlationId, response, completed);
            return;
        }
        long enclosing = callbacks.enterPublication();
        try {
            deliverResponse(correlationId, response, completed);
        } catch (Error e) {
            callbacks.fail(CallbackFailure.PUBLICATION_UNWOUND);
            throw e;
        } finally {
            callbacks.exitPublication(enclosing);
        }
    }

    private void deliverResponse(UUID4 correlationId, Object response, boolean completed) {
        BusTap current = tap;
        if (current != null) {
            current.onResponse(correlationId, response);
        }
        Handler<Object> handler = completed ? responseHandlers.remove(correlationId)
                : responseHandlers.get(correlationId);
        resCount++;
        if (handler != null) {
            handler.handle(response);
        }
    }

    // --- Tap and time events --------------------------------------------------------------------

    /** Installs the tap, replacing any; it applies from the next message. */
    public void setTap(BusTap tap) {
        this.tap = tap;
    }

    public void clearTap() {
        this.tap = null;
    }

    /**
     * Runs a time event's callback, after the tap records the event on
     * {@link Switchboard#TIME_EVENT_TOPIC} ({@code TimeEventHandler::run}).
     */
    public void dispatchTimeEvent(TimeEventHandler handler) {
        checkThread();
        if (!callbacks.isQueued()) {
            runTimeEvent(handler);
            return;
        }
        long enclosing = callbacks.enterPublication();
        try {
            runTimeEvent(handler);
        } catch (Error e) {
            callbacks.fail(CallbackFailure.PUBLICATION_UNWOUND);
            throw e;
        } finally {
            callbacks.exitPublication(enclosing);
        }
    }

    private void runTimeEvent(TimeEventHandler handler) {
        BusTap current = tap;
        if (current != null) {
            current.onPublish(Switchboard.TIME_EVENT_TOPIC, handler.event());
        }
        handler.run();
    }

    // --- Counters and lifecycle -----------------------------------------------------------------

    /** Sends that reached a handler. */
    public long sentCount() {
        return sentCount;
    }

    /** Requests that reached a handler. */
    public long reqCount() {
        return reqCount;
    }

    /** Responses sent. */
    public long resCount() {
        return resCount;
    }

    /** Publishes. */
    public long pubCount() {
        return pubCount;
    }

    /** Clears every subscription, endpoint and response handler, and resets the counters. */
    public void dispose() {
        checkThread();
        anyRouter.clear();
        quotes.clear();
        trades.clear();
        bars.clear();
        markPrices.clear();
        indexPrices.clear();
        fundingRates.clear();
        instruments.clear();
        orderEvents.clear();
        positionEvents.clear();
        otherRouters.clear();
        anyEndpoints.clear();
        quoteEndpoints.clear();
        tradeEndpoints.clear();
        barEndpoints.clear();
        orderEventEndpoints.clear();
        otherEndpoints.clear();
        responseHandlers.clear();
        sentCount = 0;
        reqCount = 0;
        resCount = 0;
        pubCount = 0;
    }

    @Override
    public String toString() {
        return "MessageBus(trader_id=" + traderId + ", instance_id=" + instanceId + ", name="
                + name + ")";
    }

    // --- Dispatch -------------------------------------------------------------------------------

    private <T> void subscribeTo(Router<T> router, Pattern pattern, Handler<? super T> handler,
            int priority) {
        checkThread();
        router.subscribe(pattern, handler, priority);
    }

    /**
     * Taps, counts, then delivers. The handler array is taken before dispatch and never
     * changes, so handlers may publish, send or subscribe.
     */
    private <T> void publishTo(Router<T> router, Topic topic, T message) {
        checkThread();
        if (!callbacks.isQueued()) {
            deliver(router, topic, message);
            return;
        }
        long enclosing = callbacks.enterPublication();
        try {
            deliver(router, topic, message);
        } catch (Error e) {
            callbacks.fail(CallbackFailure.PUBLICATION_UNWOUND);
            throw e;
        } finally {
            callbacks.exitPublication(enclosing);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> void deliver(Router<T> router, Topic topic, T message) {
        BusTap current = tap;
        if (current != null) {
            current.onPublish(topic, message);
        }
        Subscription<?>[] matching = router.matching(topic);
        pubCount++;
        for (Subscription<?> s : matching) {
            ((Handler<? super T>) s.handler()).handle(message);
        }
    }

    private <T> void sendTo(EndpointMap<T> map, Endpoint endpoint, T message, boolean request) {
        checkThread();
        BusTap current = tap;
        if (current != null) {
            current.onSend(endpoint, message);
        }
        Handler<? super T> handler = map.get(endpoint);
        if (handler == null) {
            return;
        }
        sentCount++;
        if (request) {
            reqCount++;
        }
        handler.handle(message);
    }

    @SuppressWarnings("unchecked")
    private <T> Router<T> router(Class<T> type) {
        if (type == Object.class) {
            return (Router<T>) anyRouter;
        }
        if (type == QuoteTick.class) {
            return (Router<T>) quotes;
        }
        if (type == TradeTick.class) {
            return (Router<T>) trades;
        }
        if (type == Bar.class) {
            return (Router<T>) bars;
        }
        if (type == MarkPriceUpdate.class) {
            return (Router<T>) markPrices;
        }
        if (type == IndexPriceUpdate.class) {
            return (Router<T>) indexPrices;
        }
        if (type == FundingRateUpdate.class) {
            return (Router<T>) fundingRates;
        }
        if (type == Instrument.class) {
            return (Router<T>) instruments;
        }
        if (type == OrderEvent.class) {
            return (Router<T>) orderEvents;
        }
        if (type == PositionEvent.class) {
            return (Router<T>) positionEvents;
        }
        return (Router<T>) otherRouters.computeIfAbsent(type.getName(), n -> new Router<>());
    }

    @SuppressWarnings("unchecked")
    private <T> EndpointMap<T> endpoints(Class<T> type) {
        if (type == Object.class) {
            return (EndpointMap<T>) anyEndpoints;
        }
        if (type == QuoteTick.class) {
            return (EndpointMap<T>) quoteEndpoints;
        }
        if (type == TradeTick.class) {
            return (EndpointMap<T>) tradeEndpoints;
        }
        if (type == Bar.class) {
            return (EndpointMap<T>) barEndpoints;
        }
        if (type == OrderEvent.class) {
            return (EndpointMap<T>) orderEventEndpoints;
        }
        return (EndpointMap<T>) otherEndpoints.computeIfAbsent(type.getName(),
                n -> new EndpointMap<>());
    }

    private void checkThread() {
        assert onOwnerThread() : "MessageBus is owned by " + owner + ", called from "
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
