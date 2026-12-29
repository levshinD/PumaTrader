// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/core.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/msgbus/api.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/timer.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static io.pumatrader.common.msgbus.Fixtures.bus;
import static io.pumatrader.common.msgbus.Fixtures.recording;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.messages.execution.CancelAllOrders;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Fixtures.RecordingTap;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.core.time.TimeEventHandler;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.identifiers.StrategyId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Upstream's {@code core.rs} and {@code api.rs} bus tests, and the time-event tap test from
 * {@code timer.rs}. Skipped, with reasons in {@code docs/specs/msgbus.md}: the encoding, filter
 * and streaming-type tests and the external egress tests (phase 6), the thread-local and
 * {@code RefCell} tests, option chains (phase 7), book deltas (phase 4), and the re-entrancy tests
 * for data commands and responses, account state and reports (phase 3).
 */
class MessageBusTest {

    private final MessageBus bus = bus();

    private static Pattern p(String value) {
        return Pattern.of(value);
    }

    private static Topic t(String value) {
        return Topic.of(value);
    }

    private static Endpoint e(String value) {
        return Endpoint.of(value);
    }

    private static Handler<Object> stub(String id) {
        return Handler.of(id, m -> { });
    }

    // --- core.rs --------------------------------------------------------------------------------

    @Test
    void newBus() {
        assertThat(bus.traderId()).isEqualTo(Fixtures.TRADER);
        assertThat(bus.name()).isEqualTo("MessageBus");
        assertThat(new MessageBus(Fixtures.TRADER, bus.instanceId(), "Custom").name())
                .isEqualTo("Custom");
    }

    @Test
    void disposeResetsCountersAndClears() {
        bus.subscribe(p("a.*"), stub("h"));
        bus.registerEndpoint(e("A.b"), stub("h"));
        bus.registerResponseHandler(UUID4.parse("00000000-0000-4000-8000-00000000000a"),
                stub("r"));
        bus.publish(t("a.b"), "x");
        bus.send(e("A.b"), "x");
        bus.sendResponse(UUID4.parse("00000000-0000-4000-8000-00000000000b"), "x");
        bus.registerQuoteEndpoint(e("Quote.endpoint"), Handler.of("q", q -> { }));
        bus.sendRequest(QuoteTick.class, e("Quote.endpoint"), Fixtures.quote());

        bus.dispose();

        assertThat(bus.sentCount()).isZero();
        assertThat(bus.reqCount()).isZero();
        assertThat(bus.resCount()).isZero();
        assertThat(bus.pubCount()).isZero();
        assertThat(bus.patterns()).isEmpty();
        assertThat(bus.endpoints()).isEmpty();
        assertThat(bus.hasQuoteEndpoint(e("Quote.endpoint"))).isFalse();
        assertThat(bus.responseHandler(UUID4.parse("00000000-0000-4000-8000-00000000000a")))
                .isNull();
    }

    @Test
    void emptyBus() {
        assertThat(bus.endpoints()).isEmpty();
        assertThat(bus.patterns()).isEmpty();
        assertThat(bus.hasSubscribers("my-topic")).isFalse();
        assertThat(bus.isSubscribed("my-topic", stub("h"))).isFalse();
        assertThat(bus.responseHandler(UUID4.parse("00000000-0000-4000-8000-000000000003")))
                .isNull();
        assertThat(bus.isRegistered(e("MyEndpoint"))).isFalse();
    }

    @Test
    void responseHandlerAlreadyRegistered() {
        UUID4 requestId = UUID4.parse("00000000-0000-4000-8000-000000000004");
        bus.registerResponseHandler(requestId, stub("r"));

        assertThatThrownBy(() -> bus.registerResponseHandler(requestId, stub("r")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Correlation ID <00000000-0000-4000-8000-000000000004> already has a"
                        + " registered handler");
    }

    @Test
    void responseHandlerRegistered() {
        UUID4 requestId = UUID4.parse("00000000-0000-4000-8000-000000000005");
        bus.registerResponseHandler(requestId, stub("expected"));

        assertThat(bus.responseHandler(requestId).id()).isEqualTo("expected");
    }

    @Test
    void takeResponseHandlerRemovesRegistrationAndAllowsReregistration() {
        UUID4 requestId = UUID4.parse("00000000-0000-4000-8000-000000000006");
        bus.registerResponseHandler(requestId, stub("r"));

        Handler<Object> taken = bus.takeResponseHandler(requestId);

        assertThat(taken.id()).isEqualTo("r");
        assertThat(bus.responseHandler(requestId)).isNull();
        bus.registerResponseHandler(requestId, taken);
        assertThat(bus.responseHandler(requestId)).isNotNull();
    }

    @Test
    void registerEndpoint() {
        bus.registerEndpoint(e("MyEndpoint"), stub("h"));

        assertThat(bus.endpoints()).containsExactly("MyEndpoint");
        assertThat(bus.endpoint(e("MyEndpoint"))).isNotNull();
        assertThat(bus.hasEndpoint("MyEndpoint")).isTrue();
        assertThat(bus.hasEndpoint("Invalid.*")).isFalse();
    }

    @Test
    void endpointSendIncrementsSentCount() {
        AtomicBoolean called = new AtomicBoolean();
        bus.registerEndpoint(e("MyEndpoint"), Handler.of("h", m -> called.set(true)));

        bus.send(e("MyEndpoint"), "Test Message");

        assertThat(called).isTrue();
        assertThat(bus.sentCount()).isEqualTo(1);
    }

    @Test
    void publishIncrementsPublishCount() {
        AtomicBoolean called = new AtomicBoolean();
        bus.subscribe(p("my-published-topic"), Handler.of("h", m -> called.set(true)));

        bus.publish(t("my-published-topic"), "Test Message");

        assertThat(called).isTrue();
        assertThat(bus.pubCount()).isEqualTo(1);
    }

    @Test
    void deregisterEndpoint() {
        bus.registerEndpoint(e("MyEndpoint"), stub("h"));
        bus.deregisterEndpoint(e("MyEndpoint"));

        assertThat(bus.endpoints()).isEmpty();
    }

    @Test
    void subscribe() {
        bus.subscribe(p("my-topic"), stub("h"), 1);

        assertThat(bus.hasSubscribers("my-topic")).isTrue();
        assertThat(bus.patterns()).containsExactly("my-topic");
    }

    @Test
    void unsubscribe() {
        Handler<Object> handler = stub("h");
        bus.subscribe(p("my-topic"), handler);
        bus.unsubscribe(p("my-topic"), handler);

        assertThat(bus.hasSubscribers("my-topic")).isFalse();
        assertThat(bus.patterns()).isEmpty();
    }

    @Test
    void countsRejectInvalidTopic() {
        assertThatThrownBy(() -> bus.subscriptionsCount("data.*"))
                .hasMessage("Topic `value` contained invalid characters, was data.*");
        assertThatThrownBy(() -> bus.hasSubscribers("data.*"))
                .hasMessage("Topic `value` contained invalid characters, was data.*");
    }

    @Test
    void matchingSubscriptions() {
        bus.subscribe(p("my-pattern"), stub("1"));
        bus.subscribe(p("my-pattern"), stub("2"));
        bus.subscribe(p("my-pattern"), stub("3"), 1);
        bus.subscribe(p("my-pattern"), stub("4"), 2);

        assertThat(bus.patterns()).containsExactly("my-pattern", "my-pattern", "my-pattern",
                "my-pattern");
        assertThat(bus.subscriptionsCount("my-pattern")).isEqualTo(4);
        assertThat(bus.matchingSubscriptions(t("my-pattern"))).extracting(Subscription::handlerId)
                .containsExactly("4", "3", "1", "2");
    }

    private void subscribeDeliveryFixture(List<String> order, boolean withWildcardB) {
        bus.subscribe(p("delivery.*"), recording("handler-z", "low-z", order), 1);
        bus.subscribe(p("delivery.topic"), recording("handler-b", "exact-b", order), 10);
        bus.subscribe(p("delivery.topic"), recording("handler-a", "exact-a", order), 10);
        if (withWildcardB) {
            bus.subscribe(p("delivery.*"), recording("handler-b", "wildcard-b", order), 10);
        }
    }

    @Test
    void matchingSubscriptionsOrderByFullDeliveryKeyOnCacheMiss() {
        subscribeDeliveryFixture(new ArrayList<>(), true);

        assertThat(bus.matchingSubscriptions(t("delivery.topic")))
                .extracting(s -> s.priority() + " " + s.pattern() + " " + s.handlerId())
                .containsExactly("10 delivery.* handler-b", "10 delivery.topic handler-a",
                        "10 delivery.topic handler-b", "1 delivery.* handler-z");
    }

    @Test
    void firstUncachedPublishOrdersByFullDeliveryKey() {
        List<String> order = new ArrayList<>();
        subscribeDeliveryFixture(order, true);

        bus.publish(t("delivery.topic"), "message");

        assertThat(order).containsExactly("wildcard-b", "exact-a", "exact-b", "low-z");
    }

    @Test
    void lateSubscriptionOrdersCachedTopicByFullDeliveryKey() {
        List<String> order = new ArrayList<>();
        subscribeDeliveryFixture(order, false);
        bus.publish(t("delivery.topic"), "message");
        order.clear();

        bus.subscribe(p("delivery.*"), recording("handler-b", "wildcard-b", order), 10);
        bus.publish(t("delivery.topic"), "message");

        assertThat(order).containsExactly("wildcard-b", "exact-a", "exact-b", "low-z");
    }

    @Test
    void subscriptionPatternMatching() {
        bus.subscribe(p("data.quotes.*"), stub("1"));
        bus.subscribe(p("data.trades.*"), stub("2"));
        bus.subscribe(p("data.*.BINANCE.*"), stub("3"));

        assertThat(bus.subscriptions()).hasSize(3);
        assertThat(bus.subscriptionsCount("data.quotes.BINANCE.ETHUSDT")).isEqualTo(2);
        assertThat(bus.matchingSubscriptions(t("data.quotes.BINANCE.ETHUSDT")))
                .extracting(Subscription::handlerId).containsExactly("3", "1");
    }

    @Test
    void lateWildcardSubscriptionReceivesCachedTopic() {
        Topic topic = t("data.instrument.POLYMARKET.TEST-SYMBOL");
        List<Object> early = new ArrayList<>();
        List<Object> late = new ArrayList<>();
        bus.subscribe(p("data.*.POLYMARKET.*"), Handler.of("early", early::add));
        bus.publish(topic, "ONE");

        bus.subscribe(p("data.instrument.POLYMARKET.*"), Handler.of("late", late::add));
        bus.publish(topic, "TWO");

        assertThat(early).containsExactly("ONE", "TWO");
        assertThat(late).containsExactly("TWO");
        assertThat(bus.matchingSubscriptions(topic)).hasSize(2);
    }

    @Test
    void lateWildcardBackfillsIntoMultipleCachedTopics() {
        List<String> topics = List.of("data.A", "data.B", "data.C");
        List<Object> early = new ArrayList<>();
        List<Object> late = new ArrayList<>();
        bus.subscribe(p("data.*"), Handler.of("early", early::add));
        topics.forEach(topic -> bus.publish(t(topic), topic));

        bus.subscribe(p("data.*"), Handler.of("late", late::add));
        topics.forEach(topic -> bus.publish(t(topic), topic + "-2"));

        assertThat(early).containsExactly("data.A", "data.B", "data.C", "data.A-2", "data.B-2",
                "data.C-2");
        assertThat(late).containsExactly("data.A-2", "data.B-2", "data.C-2");
        topics.forEach(topic -> assertThat(bus.matchingSubscriptions(t(topic))).hasSize(2));
    }

    @Test
    void duplicateSubscriptionIsANoOpEvenWithAnotherPriority() {
        List<String> order = new ArrayList<>();
        bus.subscribe(p("a.*"), recording("h", "first", order), 0);
        bus.subscribe(p("a.*"), recording("h", "second", order), 9);

        bus.publish(t("a.b"), "x");

        assertThat(order).containsExactly("first");
        assertThat(bus.subscriptions()).singleElement()
                .satisfies(s -> assertThat(s.priority()).isZero());
    }

    @Test
    void negativePriorityIsRejected() {
        assertThatThrownBy(() -> bus.subscribe(p("a"), stub("h"), -1))
                .hasMessage("priority must not be negative, was -1");
    }

    // --- api.rs: typed channels -----------------------------------------------------------------

    @Test
    void typedQuotePublishSubscribe() {
        List<QuoteTick> received = new ArrayList<>();
        bus.subscribeQuotes(p("data.quotes.*"), Handler.of("q", received::add));

        bus.publishQuote(t("data.quotes.TEST"), Fixtures.quote());

        assertThat(received).containsExactly(Fixtures.quote());
    }

    @Test
    void typedTradePublishSubscribe() {
        List<TradeTick> received = new ArrayList<>();
        bus.subscribeTrades(p("data.trades.*"), Handler.of("t", received::add));

        bus.publishTrade(t("data.trades.TEST"), Fixtures.trade());

        assertThat(received).containsExactly(Fixtures.trade());
    }

    @Test
    void typedBarPublishSubscribe() {
        List<Bar> received = new ArrayList<>();
        bus.subscribeBars(p("data.bars.*"), Handler.of("b", received::add));

        bus.publishBar(t("data.bars.TEST"), Fixtures.bar());

        assertThat(received).containsExactly(Fixtures.bar());
    }

    /**
     * Upstream's {@code test_nested_quote_publish_restores_outer_buffer}: an outer handler
     * publishes to a topic with more handlers than upstream's inline buffer (64); the inner
     * delivery is complete and in order, and the outer one is not disturbed.
     */
    @Test
    void nestedPublish() {
        List<Integer> received = new ArrayList<>();
        for (int priority = 0; priority <= 64; priority++) {
            int p = priority;
            bus.subscribeQuotes(p("data.quotes.INNER"), Handler.of("inner-" + p,
                    q -> received.add(p)), p);
        }
        List<String> outer = new ArrayList<>();
        bus.subscribeQuotes(p("data.quotes.OUTER"), Handler.of("outer-a", q -> {
            outer.add("a");
            bus.publishQuote(t("data.quotes.INNER"), q);
        }));
        bus.subscribeQuotes(p("data.quotes.OUTER"), Handler.of("outer-b", q -> outer.add("b")));

        bus.publishQuote(t("data.quotes.OUTER"), Fixtures.quote());

        List<Integer> expected = new ArrayList<>();
        for (int priority = 64; priority >= 0; priority--) {
            expected.add(priority);
        }
        assertThat(received).isEqualTo(expected);
        assertThat(outer).containsExactly("a", "b");
        assertThat(bus.pubCount()).isEqualTo(2);
    }

    @Test
    void typedUnsubscribeStopsDelivery() {
        AtomicInteger count = new AtomicInteger();
        Handler<QuoteTick> handler = Handler.of("unsub-test", q -> count.incrementAndGet());
        bus.subscribeQuotes(p("data.quotes.UNSUB.*"), handler);
        bus.publishQuote(t("data.quotes.UNSUB.TEST"), Fixtures.quote());

        bus.unsubscribeQuotes(p("data.quotes.UNSUB.*"), handler);
        bus.publishQuote(t("data.quotes.UNSUB.TEST"), Fixtures.quote());

        assertThat(count).hasValue(1);
    }

    @Test
    void typedWildcardPatternMatching() {
        AtomicInteger count = new AtomicInteger();
        bus.subscribeQuotes(p("data.quotes.WILD.*"), Handler.of("w", q -> count.incrementAndGet()));

        bus.publishQuote(t("data.quotes.WILD.AAPL"), Fixtures.quote());
        bus.publishQuote(t("data.quotes.WILD.MSFT"), Fixtures.quote());
        bus.publishQuote(t("data.quotes.OTHER.AAPL"), Fixtures.quote());

        assertThat(count).hasValue(2);
    }

    @Test
    void typedPriorityOrdering() {
        List<String> order = new ArrayList<>();
        bus.subscribeQuotes(p("data.quotes.PRIO.*"), recording("low-priority", "low", order), 1);
        bus.subscribeQuotes(p("data.quotes.PRIO.*"), recording("high-priority", "high", order), 10);

        bus.publishQuote(t("data.quotes.PRIO.TEST"), Fixtures.quote());

        assertThat(order).containsExactly("high", "low");
    }

    @Test
    void typedRoutingIsolation() {
        AtomicBoolean quoteReceived = new AtomicBoolean();
        AtomicBoolean tradeReceived = new AtomicBoolean();
        bus.subscribeQuotes(p("data.iso.*"), Handler.of("q", q -> quoteReceived.set(true)));
        bus.subscribeTrades(p("data.iso.*"), Handler.of("t", q -> tradeReceived.set(true)));

        bus.publishQuote(t("data.iso.TEST"), Fixtures.quote());

        assertThat(quoteReceived).isTrue();
        assertThat(tradeReceived).isFalse();
    }

    /** The untyped channel and a typed channel are separate, as upstream's two paths are. */
    @Test
    void untypedAndTypedChannelsAreSeparate() {
        List<String> order = new ArrayList<>();
        bus.subscribe(p("data.quotes.*"), recording("any", "any", order));
        bus.subscribeQuotes(p("data.quotes.*"), recording("typed", "typed", order));

        bus.publishQuote(t("data.quotes.X"), Fixtures.quote());
        bus.publish(t("data.quotes.X"), Fixtures.quote());

        assertThat(order).containsExactly("typed", "any");
        assertThat(bus.subscriptionsCount("data.quotes.X")).isEqualTo(1);
        assertThat(bus.subscriberCount(QuoteTick.class, t("data.quotes.X"))).isEqualTo(1);
    }

    /** A channel for a type with no wrapper works the same way. */
    @Test
    void otherTypeChannel() {
        List<StringBuilder> received = new ArrayList<>();
        Handler<StringBuilder> handler = Handler.of("sb", received::add);
        bus.subscribe(StringBuilder.class, p("custom.*"), handler, 0);
        StringBuilder message = new StringBuilder("x");

        bus.publish(StringBuilder.class, t("custom.topic"), message);
        bus.publish(t("custom.topic"), message);

        assertThat(received).containsExactly(message);
        assertThat(bus.isSubscribed(StringBuilder.class, p("custom.*"), handler)).isTrue();
        assertThat(bus.patterns(StringBuilder.class)).containsExactly("custom.*");
        bus.unsubscribe(StringBuilder.class, p("custom.*"), handler);
        assertThat(bus.subscriberCount(StringBuilder.class, t("custom.topic"))).isZero();
    }

    // --- api.rs: re-entrancy --------------------------------------------------------------------

    @Test
    void sendOrderEventAllowsReentrantTopicAccess() {
        AtomicBoolean retrieved = new AtomicBoolean();
        bus.registerOrderEventEndpoint(e("ReentrantTest.orderEvent"), Handler.of("h", event -> {
            bus.switchboard().quotesTopic(Fixtures.BTC);
            retrieved.set(true);
        }));

        bus.sendOrderEvent(e("ReentrantTest.orderEvent"), Fixtures.denied());

        assertThat(retrieved).isTrue();
    }

    private static TradingCommand cancelAll() {
        return new CancelAllOrders(Fixtures.TRADER, null, new StrategyId("S-001"), Fixtures.BTC,
                OrderSide.BUY, UUID4.parse("00000000-0000-4000-8000-000000000001"), 0, null, null);
    }

    @Test
    void sendTradingCommandAllowsReentrantTopicAccess() {
        List<Topic> topics = new ArrayList<>();
        bus.registerEndpoint(TradingCommand.class, e("ReentrantTest.tradingCmd"),
                Handler.of("h", command ->
                        topics.add(bus.switchboard().tradesTopic(command.instrumentId()))));

        bus.send(TradingCommand.class, e("ReentrantTest.tradingCmd"), cancelAll());

        assertThat(topics).containsExactly(bus.switchboard().tradesTopic(Fixtures.BTC));
    }

    @Test
    void orderEventHandlerCanSendTradingCommand() {
        List<TradingCommand> received = new ArrayList<>();
        bus.registerEndpoint(TradingCommand.class, e("ReentrantTest.execCmd"),
                Handler.of("cmd", received::add));
        bus.registerOrderEventEndpoint(e("ReentrantTest.orderEvt"), Handler.of("evt", event ->
                bus.send(TradingCommand.class, e("ReentrantTest.execCmd"), cancelAll())));

        bus.sendOrderEvent(e("ReentrantTest.orderEvt"), Fixtures.denied());

        assertThat(received).containsExactly(cancelAll());
    }

    @Test
    void tradingCommandHandlerCanSendOrderEvent() {
        List<OrderEvent> received = new ArrayList<>();
        bus.registerOrderEventEndpoint(e("ReentrantTest.orderEvt2"),
                Handler.of("evt", received::add));
        bus.registerEndpoint(TradingCommand.class, e("ReentrantTest.execCmd2"),
                Handler.of("cmd", command ->
                        bus.sendOrderEvent(e("ReentrantTest.orderEvt2"), Fixtures.denied())));

        bus.send(TradingCommand.class, e("ReentrantTest.execCmd2"), cancelAll());

        assertThat(received).hasSize(1);
    }

    /** Upstream's {@code test_nested_reentrant_calls}. */
    @Test
    void nestedReentrantCalls() {
        AtomicInteger depth = new AtomicInteger();
        AtomicBoolean finalReceived = new AtomicBoolean();
        bus.registerOrderEventEndpoint(e("ReentrantTest.finalEvt"),
                Handler.of("final", event -> finalReceived.set(true)));
        bus.registerEndpoint(TradingCommand.class, e("ReentrantTest.midCmd"), Handler.of("mid", command -> {
            depth.incrementAndGet();
            bus.sendOrderEvent(e("ReentrantTest.finalEvt"), Fixtures.denied());
        }));
        bus.registerOrderEventEndpoint(e("ReentrantTest.initEvt"), Handler.of("init", event -> {
            depth.incrementAndGet();
            bus.send(TradingCommand.class, e("ReentrantTest.midCmd"), cancelAll());
        }));

        bus.sendOrderEvent(e("ReentrantTest.initEvt"), Fixtures.denied());

        assertThat(depth).hasValue(2);
        assertThat(finalReceived).isTrue();
        assertThat(bus.sentCount()).isEqualTo(3);
    }

    /** A handler that subscribes during a publish takes effect from the next publish. */
    @Test
    void subscribeDuringPublishAppliesNextTime() {
        List<String> order = new ArrayList<>();
        bus.subscribe(p("a.b"), Handler.of("first", m -> {
            order.add("first");
            bus.subscribe(p("a.*"), recording("added", "added", order));
        }));

        bus.publish(t("a.b"), "one");
        bus.publish(t("a.b"), "two");

        assertThat(order).containsExactly("first", "added", "first");
    }

    @Test
    void sendRequestWithoutEndpointDoesNotIncrementCounts() {
        bus.sendRequest(QuoteTick.class, e("Missing.dataCmd"), Fixtures.quote());

        assertThat(bus.sentCount()).isZero();
        assertThat(bus.reqCount()).isZero();
        bus.registerQuoteEndpoint(e("Present.dataCmd"), Handler.of("q", q -> { }));
        bus.sendRequest(QuoteTick.class, e("Present.dataCmd"), Fixtures.quote());
        assertThat(bus.sentCount()).isEqualTo(1);
        assertThat(bus.reqCount()).isEqualTo(1);
    }

    // --- api.rs: responses ----------------------------------------------------------------------

    @Test
    void sendResponseIncrementsResponseCount() {
        bus.sendResponse(UUID4.parse("00000000-0000-4000-8000-000000000007"), "response");

        assertThat(bus.resCount()).isEqualTo(1);
    }

    @Test
    void completeResponseConsumesHandlerAndPartialKeepsIt() {
        UUID4 id = UUID4.parse("00000000-0000-4000-8000-000000000008");
        List<Object> received = new ArrayList<>();
        bus.registerResponseHandler(id, Handler.of("r", received::add));

        bus.sendResponse(id, "part-1", false);
        bus.sendResponse(id, "part-2", false);
        assertThat(bus.responseHandler(id)).isNotNull();
        bus.sendResponse(id, "last");
        bus.sendResponse(id, "late");

        assertThat(received).containsExactly("part-1", "part-2", "last");
        assertThat(bus.responseHandler(id)).isNull();
        assertThat(bus.resCount()).isEqualTo(4);
    }

    @Test
    void sendResponseAllowsReentrantSameCorrelationRegistration() {
        UUID4 id = UUID4.parse("00000000-0000-4000-8000-000000000009");
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        bus.registerResponseHandler(id, Handler.of("first", r -> {
            first.incrementAndGet();
            bus.registerResponseHandler(id, Handler.of("second", r2 -> second.incrementAndGet()));
        }));

        bus.sendResponse(id, "response");
        assertThat(first).hasValue(1);
        assertThat(second).hasValue(0);
        assertThat(bus.responseHandler(id)).isNotNull();
        bus.sendResponse(id, "response");

        assertThat(first).hasValue(1);
        assertThat(second).hasValue(1);
        assertThat(bus.responseHandler(id)).isNull();
    }

    @Test
    void hasQuoteEndpointReturnsRegistrationState() {
        Endpoint endpoint = e("endpoint.has.quote.registered");
        assertThat(bus.hasQuoteEndpoint(endpoint)).isFalse();

        bus.registerQuoteEndpoint(endpoint, Handler.of(endpoint.value(), q -> { }));

        assertThat(bus.hasQuoteEndpoint(endpoint)).isTrue();
        assertThat(bus.isRegistered(endpoint)).isFalse();
    }

    // --- api.rs: the bus tap --------------------------------------------------------------------

    @Test
    void tapSeesTypedPublish() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);

        bus.publishQuote(t("data.quotes.tap.test"), Fixtures.quote());

        assertThat(tap.publishes).containsExactly("data.quotes.tap.test");
        assertThat(tap.messages).containsExactly(Fixtures.quote());
    }

    @Test
    void tapSeesUntypedPublishWithAndWithoutSubscribers() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);
        AtomicBoolean called = new AtomicBoolean();
        bus.subscribe(p("data.any.try.test"), Handler.of("h", m -> called.set(true)));

        bus.publish(t("data.any.try.test"), 42);
        bus.publish(t("data.any.tap.test"), 42);

        assertThat(called).isTrue();
        assertThat(bus.pubCount()).isEqualTo(2);
        assertThat(tap.publishes).containsExactly("data.any.try.test", "data.any.tap.test");
    }

    @Test
    void tapSeesSendToMissingEndpoint() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);

        bus.send(e("endpoint.send.any.value.test"), 7);

        assertThat(tap.sends).containsExactly("endpoint.send.any.value.test");
        assertThat(bus.sentCount()).isZero();
    }

    /** Upstream's {@code send_any_variants_update_tap_and_count_before_handler}. */
    @Test
    void tapAndCountUpdateBeforeHandler() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);
        Endpoint endpoint = e("endpoint.send.any.order.test");
        List<String> observations = new ArrayList<>();
        bus.registerEndpoint(endpoint, Handler.of("h", m -> observations.add(m + " "
                + tap.sends.size() + " " + bus.sentCount())));

        bus.send(endpoint, 11);
        bus.send(endpoint, 22);

        assertThat(observations).containsExactly("11 1 1", "22 2 2");
        assertThat(bus.sentCount()).isEqualTo(2);
    }

    @Test
    void tapSeesTypedSends() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);

        bus.sendQuote(e("endpoint.send.quote.test"), Fixtures.quote());
        bus.send(OrderEvent.class, e("endpoint.send.order.test"), Fixtures.denied());

        assertThat(tap.sends).containsExactly("endpoint.send.quote.test",
                "endpoint.send.order.test");
    }

    @Test
    void tapSeesResponses() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);
        UUID4 id = UUID4.parse("00000000-0000-4000-8000-00000000000c");
        AtomicInteger calls = new AtomicInteger();
        bus.registerResponseHandler(id, Handler.of("r", r -> calls.incrementAndGet()));

        bus.sendResponse(id, "response");
        bus.sendResponse(id, "response");

        assertThat(calls).hasValue(1);
        assertThat(tap.responses).containsExactly(id, id);
        assertThat(bus.resCount()).isEqualTo(2);
        assertThat(bus.responseHandler(id)).isNull();
    }

    @Test
    void clearTapStopsTapping() {
        RecordingTap tap = new RecordingTap();
        bus.setTap(tap);
        bus.publish(t("first"), 1);

        bus.clearTap();
        bus.publish(t("second"), 2);
        bus.send(e("Second.endpoint"), 2);

        assertThat(tap.publishes).containsExactly("first");
        assertThat(tap.sends).isEmpty();
    }

    @Test
    void dispatchWithNoTapIsANoOp() {
        AtomicInteger calls = new AtomicInteger();
        bus.subscribe(p("x"), Handler.of("h", m -> calls.incrementAndGet()));

        bus.publish(t("x"), 1);

        assertThat(calls).hasValue(1);
    }

    /** A tap that installs another tap mid-dispatch: the change applies from the next message. */
    @Test
    void reentrantSetTapDuringDispatch() {
        RecordingTap replacement = new RecordingTap();
        bus.setTap(new BusTap() {
            @Override
            public void onPublish(Topic topic, Object message) {
                bus.setTap(replacement);
            }

            @Override
            public void onSend(Endpoint endpoint, Object message) { }
        });

        bus.publishQuote(t("data.quotes.reentrant"), Fixtures.quote());
        bus.publishQuote(t("data.quotes.after"), Fixtures.quote());

        assertThat(replacement.publishes).containsExactly("data.quotes.after");
    }

    /** {@code timer.rs}: {@code test_time_event_handler_run_dispatches_tap_before_callback}. */
    @Test
    void timeEventIsTappedBeforeItsCallback() {
        TimeEvent event = new TimeEvent("strategy.heartbeat",
                UUID4.parse("00000000-0000-4000-8000-000000000006"), 100, 99);
        RecordingTap tap = new RecordingTap();
        AtomicReference<List<String>> seenByCallback = new AtomicReference<>();
        List<TimeEvent> callbackEvents = new ArrayList<>();
        bus.setTap(tap);

        bus.dispatchTimeEvent(new TimeEventHandler(event, callbackEvent -> {
            seenByCallback.set(List.copyOf(tap.publishes));
            callbackEvents.add(callbackEvent);
        }));

        assertThat(seenByCallback.get()).containsExactly("clock.time_event");
        assertThat(tap.publishes).containsExactly("clock.time_event");
        assertThat(tap.messages).containsExactly(event);
        assertThat(callbackEvents).containsExactly(event);
    }

    // --- Threads --------------------------------------------------------------------------------

    @Test
    void callsFromAnotherThreadFailTheAssertion() throws InterruptedException {
        bus.publish(t("bind"), 1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread other = new Thread(() -> {
            try {
                bus.publish(t("other"), 1);
            } catch (AssertionError expected) {
                failure.set(expected);
            }
        });
        other.start();
        other.join();

        assertThat(failure.get()).isInstanceOf(AssertionError.class)
                .hasMessageContaining("MessageBus is owned by");
    }
}
