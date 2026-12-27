// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_router.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Upstream's {@code typed_router.rs} tests, all 19, against one channel's {@link Router}. */
class RouterTest {

    private static Pattern p(String value) {
        return Pattern.of(value);
    }

    private static Topic t(String value) {
        return Topic.of(value);
    }

    private static <T> Handler<T> recording(String id, String label, List<String> order) {
        return Handler.of(id, m -> order.add(label));
    }

    @Test
    void subscriptionOrderingLaws() {
        Handler<Integer> handler = Handler.of("handler-b", m -> { });
        Subscription<Integer> base = new Subscription<>(p("pattern-b"), handler, 1);
        Subscription<Integer> differentPriority = new Subscription<>(p("pattern-b"), handler, 2);
        Subscription<Integer> differentPattern = new Subscription<>(p("pattern-a"),
                Handler.of("handler-b", m -> { }), 1);
        Subscription<Integer> differentHandler = new Subscription<>(p("pattern-b"),
                Handler.of("handler-a", m -> { }), 1);

        assertThat(base).isEqualTo(differentPriority).hasSameHashCodeAs(differentPriority);
        assertThat(base.compareTo(differentPriority)).isZero();
        List<Subscription<Integer>> variants = List.of(base, differentPriority, differentPattern,
                differentHandler);
        for (Subscription<Integer> a : variants) {
            for (Subscription<Integer> b : variants) {
                assertThat(a.equals(b)).isEqualTo(a.compareTo(b) == 0);
                assertThat(Integer.signum(a.compareTo(b)))
                        .isEqualTo(-Integer.signum(b.compareTo(a)));
            }
        }
    }

    @Test
    void subscribeAndPublish() {
        Router<String> router = new Router<>();
        List<String> received = new ArrayList<>();
        router.subscribe(p("data.quotes.*"), Handler.of("h", received::add), 0);

        router.publish(t("data.quotes.AAPL"), "quote1");
        router.publish(t("data.quotes.AAPL"), "quote2");

        assertThat(received).containsExactly("quote1", "quote2");
    }

    @Test
    void publishOrdersByFullDeliveryKey() {
        Router<Integer> router = new Router<>();
        List<String> order = new ArrayList<>();
        router.subscribe(p("delivery.*"), recording("handler-z", "low-z", order), 1);
        router.subscribe(p("delivery.topic"), recording("handler-b", "exact-b", order), 10);
        router.subscribe(p("delivery.topic"), recording("handler-a", "exact-a", order), 10);
        router.subscribe(p("delivery.*"), recording("handler-b", "wildcard-b", order), 10);
        router.subscribe(p("delivery.topic"), Handler.of("handler-b", m -> {
            throw new AssertionError("duplicate handler replaced");
        }), 100);

        router.publish(t("delivery.topic"), 42);
        assertThat(order).containsExactly("wildcard-b", "exact-a", "exact-b", "low-z");

        router.unsubscribe(p("delivery.*"), "handler-z");
        order.clear();
        router.publish(t("delivery.topic"), 42);
        assertThat(order).containsExactly("wildcard-b", "exact-a", "exact-b");
    }

    @Test
    void matchingHandlersAreOwnedAndInDeliveryOrder() {
        Router<Integer> router = new Router<>();
        List<String> received = new ArrayList<>();
        router.subscribe(p("data.quotes"), Handler.of("exact", v -> received.add("exact:" + v)), 1);
        router.subscribe(p("data.other"), Handler.of("unrelated", v -> {
            throw new AssertionError();
        }), 3);
        router.subscribe(p("data.*"), Handler.of("wildcard", v -> received.add("wildcard:" + v)),
                2);
        List<Handler<? super Integer>> handlers = router.matchingHandlers(t("data.quotes"));

        router.unsubscribe(p("data.*"), "wildcard");
        router.publish(t("data.quotes"), 21);
        handlers.forEach(h -> h.handle(42));

        assertThat(received).containsExactly("exact:21", "wildcard:42", "exact:42");
    }

    @Test
    void unsubscribe() {
        Router<String> router = new Router<>();
        List<String> received = new ArrayList<>();
        Handler<String> handler = Handler.of("test-handler", received::add);
        router.subscribe(p("data.*"), handler, 0);
        assertThat(router.isSubscribed(p("data.*"), handler.id())).isTrue();

        router.unsubscribe(p("data.*"), handler.id());

        assertThat(router.isSubscribed(p("data.*"), handler.id())).isFalse();
        router.publish(t("data.test"), "test");
        assertThat(received).isEmpty();
    }

    @Test
    void duplicateSubscription() {
        Router<Integer> router = new Router<>();
        router.subscribe(p("test.*"), Handler.of("dup-handler", m -> { }), 0);
        router.subscribe(p("test.*"), Handler.of("dup-handler", m -> { }), 0);

        assertThat(router.size()).isEqualTo(1);
    }

    @Test
    void wildcardPatterns() {
        Router<String> router = new Router<>();
        List<String> received = new ArrayList<>();
        router.subscribe(p("data.*.AAPL"), Handler.of("h", received::add), 0);

        router.publish(t("data.quotes.AAPL"), "match1");
        router.publish(t("data.trades.AAPL"), "match2");
        router.publish(t("data.quotes.MSFT"), "no-match");

        assertThat(received).containsExactly("match1", "match2");
    }

    @Test
    void cachePopulatedOnPublish() {
        Router<Integer> router = new Router<>();
        router.subscribe(p("data.*"), Handler.of("cache-test", m -> { }), 0);
        router.publish(t("data.quotes"), 1);

        assertThat(router.subscriberCount(t("data.quotes"))).isEqualTo(1);
    }

    @Test
    void cacheInvalidatedOnSubscribe() {
        Router<Integer> router = new Router<>();
        AtomicInteger received = new AtomicInteger();
        router.subscribe(p("data.*"), Handler.of("h1", m -> received.addAndGet(1)), 0);
        router.publish(t("data.test"), 1);
        assertThat(received).hasValue(1);

        router.subscribe(p("data.*"), Handler.of("h2", m -> received.addAndGet(10)), 0);
        router.publish(t("data.test"), 2);

        assertThat(received).hasValue(12);
    }

    @Test
    void lateDistinctWildcardReceivesCachedTopic() {
        Router<String> router = new Router<>();
        Topic topic = t("data.instrument.POLYMARKET.TEST-SYMBOL");
        List<String> early = new ArrayList<>();
        List<String> late = new ArrayList<>();
        router.subscribe(p("data.*.POLYMARKET.*"), Handler.of("early", early::add), 0);
        router.publish(topic, "ONE");

        router.subscribe(p("data.instrument.POLYMARKET.*"), Handler.of("late", late::add), 0);
        router.publish(topic, "TWO");

        assertThat(early).containsExactly("ONE", "TWO");
        assertThat(late).containsExactly("TWO");
    }

    @Test
    void cacheInvalidatedOnUnsubscribe() {
        Router<Integer> router = new Router<>();
        AtomicInteger received = new AtomicInteger();
        router.subscribe(p("data.*"), Handler.of("h1", m -> received.addAndGet(1)), 0);
        router.subscribe(p("data.*"), Handler.of("h2", m -> received.addAndGet(10)), 0);
        router.publish(t("data.test"), 1);
        assertThat(received).hasValue(11);

        router.unsubscribe(p("data.*"), "h1");
        router.publish(t("data.test"), 2);

        assertThat(received).hasValue(21);
    }

    @Test
    void hasSubscribers() {
        Router<Integer> router = new Router<>();
        assertThat(router.hasSubscribers(t("data.quotes.AAPL"))).isFalse();

        router.subscribe(p("data.quotes.*"), Handler.of("test", m -> { }), 0);

        assertThat(router.hasSubscribers(t("data.quotes.AAPL"))).isTrue();
    }

    @Test
    void subscriberCount() {
        Router<Integer> router = new Router<>();
        Topic topic = t("data.quotes.AAPL");
        assertThat(router.subscriberCount(topic)).isZero();

        router.subscribe(p("data.quotes.*"), Handler.of("h1", m -> { }), 0);
        router.subscribe(p("data.*.AAPL"), Handler.of("h2", m -> { }), 0);
        router.subscribe(p("events.*"), Handler.of("h3", m -> { }), 0);

        assertThat(router.subscriberCount(topic)).isEqualTo(2);
        assertThat(router.exactSubscriberCount(topic)).isZero();
        router.subscribe(p("data.quotes.AAPL"), Handler.of("h4", m -> { }), 0);
        assertThat(router.exactSubscriberCount(topic)).isEqualTo(1);
    }

    @Test
    void patternsAndHandlerIdsInDeliveryOrder() {
        Router<Integer> router = new Router<>();
        router.subscribe(p("pattern.one"), Handler.of("handler-a", m -> { }), 0);
        router.subscribe(p("pattern.two"), Handler.of("handler-b", m -> { }), 1);

        assertThat(router.patterns()).containsExactly("pattern.two", "pattern.one");
        assertThat(router.handlerIds()).containsExactly("handler-b", "handler-a");
    }

    @Test
    void clear() {
        Router<Integer> router = new Router<>();
        router.subscribe(p("data.*"), Handler.of("clear-test", m -> { }), 0);
        router.publish(t("data.test"), 1);
        assertThat(router.size()).isEqualTo(1);
        assertThat(router.isEmpty()).isFalse();

        router.clear();

        assertThat(router.size()).isZero();
        assertThat(router.isEmpty()).isTrue();
        assertThat(router.hasSubscribers(t("data.test"))).isFalse();
    }

    @Test
    void multiplePatternsSameTopic() {
        Router<Integer> router = new Router<>();
        List<String> received = new ArrayList<>();
        router.subscribe(p("data.quotes.AAPL"), Handler.of("specific",
                v -> received.add("specific:" + v)), 0);
        router.subscribe(p("data.quotes.*"), Handler.of("wildcard",
                v -> received.add("wildcard:" + v)), 0);
        router.subscribe(p("data.*.*"), Handler.of("all", v -> received.add("all:" + v)), 0);

        router.publish(t("data.quotes.AAPL"), 42);

        assertThat(received).containsExactlyInAnyOrder("specific:42", "wildcard:42", "all:42");
    }

    @Test
    void removeHandlerInvalidatesCrossPatternCache() {
        Router<Integer> router = new Router<>();
        AtomicInteger countA = new AtomicInteger();
        AtomicInteger countB = new AtomicInteger();
        router.subscribe(p("events.order.S-001"), Handler.of("ha", m -> countA.incrementAndGet()),
                0);
        router.subscribe(p("events.order.S-002"), Handler.of("hb", m -> countB.incrementAndGet()),
                0);
        router.publish(t("events.order.S-001"), 1);
        router.publish(t("events.order.S-002"), 1);

        router.unsubscribe(p("events.order.S-001"), "ha");
        router.publish(t("events.order.S-002"), 2);
        router.publish(t("events.order.S-001"), 3);

        assertThat(countA).hasValue(1);
        assertThat(countB).hasValue(2);
    }

    @Test
    void removeHandlerOnlyRemovesTargetedHandler() {
        Router<Integer> router = new Router<>();
        AtomicInteger own = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();
        Pattern pattern = p("events.order.S-001");
        router.subscribe(pattern, Handler.of("strategy", m -> own.incrementAndGet()), 0);
        router.subscribe(pattern, Handler.of("exec-algo", m -> other.incrementAndGet()), 0);
        router.publish(t("events.order.S-001"), 1);

        router.unsubscribe(pattern, "strategy");
        router.publish(t("events.order.S-001"), 2);

        assertThat(own).hasValue(1);
        assertThat(other).hasValue(2);
    }

    @Test
    void unsubscribeOnePatternDoesNotBreakOtherPatterns() {
        Router<Integer> router = new Router<>();
        AtomicInteger received = new AtomicInteger();
        router.subscribe(p("alpha.*"), Handler.of("alpha", m -> { }), 0);
        router.subscribe(p("beta.*"), Handler.of("beta", m -> received.incrementAndGet()), 0);
        router.publish(t("beta.topic"), 1);

        router.unsubscribe(p("alpha.*"), "alpha");
        router.publish(t("beta.topic"), 2);

        assertThat(received).hasValue(2);
    }
}
