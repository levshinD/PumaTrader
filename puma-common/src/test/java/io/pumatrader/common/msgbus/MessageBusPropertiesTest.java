// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/core.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;

/**
 * Bus properties: upstream's {@code subscription_model_fuzz_testing}, matching against
 * {@code java.util.regex}, and delivery order independent of the order of subscription.
 */
class MessageBusPropertiesTest {

    private static final String[] CATEGORIES = {"data", "info", "order"};
    private static final String[] MODELS = {"quotes", "trades", "orderbooks", "depths"};
    private static final String[] VENUES = {"BINANCE", "BYBIT", "OKX", "FTX", "KRAKEN"};
    private static final String[] INSTRUMENTS =
            {"BTCUSDT", "ETHUSDT", "SOLUSDT", "XRPUSDT", "DOGEUSDT"};

    private static String pick(SplittableRandom random, String[] values) {
        return values[random.nextInt(values.length)];
    }

    private static String createTopic(SplittableRandom random) {
        return pick(random, CATEGORIES) + "." + pick(random, MODELS) + "." + pick(random, VENUES)
                + "." + pick(random, INSTRUMENTS);
    }

    private static String patternFromTopic(String topic, SplittableRandom random) {
        StringBuilder pattern = new StringBuilder();
        for (int i = 0; i < topic.length(); i++) {
            double value = random.nextDouble();
            if (value < 0.1) {
                pattern.append('*');
            } else if (value < 0.3) {
                pattern.append('?');
            } else if (value >= 0.5) {
                pattern.append(topic.charAt(i));
            }
        }
        return pattern.toString();
    }

    private static List<String> testPatterns(SplittableRandom random) {
        List<String> patterns = new ArrayList<>(List.of("data.*.*.*", "*.*.BINANCE.*",
                "events.order.*", "data.*.*.?USDT", "*.trades.*.BTC*", "*.*.*.*"));
        for (int i = 0; i < 50; i++) {
            if (random.nextInt(10) <= 1) {
                patterns.add(patterns.get(random.nextInt(patterns.size())));
            } else {
                patterns.add(patternFromTopic(createTopic(random), random));
            }
        }
        return patterns;
    }

    private record Sub(String pattern, String handlerId) { }

    private static boolean matches(String topic, String pattern) {
        return Matching.isMatching(topic.getBytes(StandardCharsets.UTF_8),
                pattern.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Upstream's {@code subscription_model_fuzz_testing}, 50,000 random operations checked
     * against a list model. Rust's seeded sequence cannot be reproduced, so a seeded Java
     * generator draws the operations; {@link #subscriptionModel} varies the seed.
     */
    @Test
    void subscriptionModelFuzzTesting() {
        runModel(42, 50_000);
    }

    @Property(tries = 50)
    void subscriptionModel(@ForAll long seed) {
        runModel(seed, 2_000);
    }

    private static void runModel(long seed, int operations) {
        SplittableRandom random = new SplittableRandom(seed);
        MessageBus bus = Fixtures.bus();
        List<Sub> model = new ArrayList<>();
        List<String> patterns = testPatterns(random);
        List<Handler<Object>> handlers = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            handlers.add(Handler.of("handler_" + i, m -> { }));
        }
        for (int op = 0; op < operations; op++) {
            switch (random.nextInt(4)) {
                case 0 -> {
                    String pattern = patterns.get(random.nextInt(patterns.size()));
                    Handler<Object> handler = handlers.get(random.nextInt(handlers.size()));
                    Sub sub = new Sub(pattern, handler.id());
                    if (!model.contains(sub)) {
                        model.add(sub);
                    }
                    bus.subscribe(Pattern.of(pattern), handler);
                    assertThat(bus.subscriptions()).hasSize(model.size());
                    assertThat(bus.isSubscribed(pattern, handler)).isTrue();
                }
                case 1 -> {
                    if (!model.isEmpty()) {
                        Sub sub = model.remove(random.nextInt(model.size()));
                        Handler<Object> handler = Handler.of(sub.handlerId(), m -> { });
                        bus.unsubscribe(Pattern.of(sub.pattern()), handler);
                        assertThat(bus.subscriptions()).hasSize(model.size());
                        assertThat(bus.isSubscribed(sub.pattern(), handler)).isFalse();
                    }
                }
                case 2 -> {
                    String pattern = patterns.get(random.nextInt(patterns.size()));
                    Handler<Object> handler = handlers.get(random.nextInt(handlers.size()));
                    assertThat(bus.isSubscribed(pattern, handler))
                            .as("op %d: %s %s", op, pattern, handler.id())
                            .isEqualTo(model.contains(new Sub(pattern, handler.id())));
                }
                default -> {
                    String topic = createTopic(random);
                    List<Sub> expected = model.stream()
                            .filter(s -> matches(topic, s.pattern())).toList();
                    List<Sub> actual = bus.matchingSubscriptions(Topic.of(topic)).stream()
                            .map(s -> new Sub(s.pattern().value(), s.handlerId())).toList();
                    assertThat(actual).as("op %d: topic %s", op, topic)
                            .containsExactlyInAnyOrderElementsOf(expected);
                    assertThat(actual).isSortedAccordingTo((a, b) -> {
                        int byPattern = Utf8.compare(a.pattern(), b.pattern());
                        return byPattern != 0 ? byPattern : Utf8.compare(a.handlerId(),
                                b.handlerId());
                    });
                }
            }
        }
    }

    @Provide
    Arbitrary<String> topics() {
        return Arbitraries.strings().withChars("ab.é?*").ofMinLength(0).ofMaxLength(8)
                .map(s -> s.replace("?", "").replace("*", ""));
    }

    @Provide
    Arbitrary<String> patterns() {
        return Arbitraries.strings().withChars("ab.?*").ofMinLength(0).ofMaxLength(8);
    }

    /** The match agrees with the equivalent regex over the UTF-8 bytes. */
    @Property(tries = 2_000)
    void matchingAgreesWithRegex(@ForAll("topics") String topic,
            @ForAll("patterns") String pattern) {
        String bytes = new String(topic.getBytes(StandardCharsets.UTF_8),
                StandardCharsets.ISO_8859_1);
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            switch (c) {
                case '*' -> regex.append("(?s).*");
                case '?' -> regex.append("(?s).");
                default -> regex.append(java.util.regex.Pattern.quote(String.valueOf(c)));
            }
        }
        assertThat(matches(topic, pattern)).isEqualTo(bytes.matches(regex.toString()));
    }

    /**
     * The delivery order depends only on the subscriptions, not on the order they arrive. Each
     * pattern and handler ID appears once: a repeat is a no-op, so the first one's priority
     * stays, which is upstream's rule and does depend on order.
     */
    @Property(tries = 200)
    void deliveryOrderIndependentOfSubscriptionOrder(@ForAll long seed,
            @ForAll @IntRange(min = 1, max = 30) int count) {
        SplittableRandom random = new SplittableRandom(seed);
        String[] patterns = {"a.b", "a.*", "*", "a.?", "*.b", "a*"};
        List<Subscription<Object>> subs = new ArrayList<>();
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int i = 0; i < count; i++) {
            Subscription<Object> s = new Subscription<>(
                    Pattern.of(patterns[random.nextInt(patterns.length)]),
                    Handler.of("h" + random.nextInt(10), m -> { }), random.nextInt(3));
            if (keys.add(s.pattern() + "|" + s.handlerId())) {
                subs.add(s);
            }
        }
        List<Subscription<Object>> shuffled = new ArrayList<>(subs);
        Collections.shuffle(shuffled, new java.util.Random(seed));

        assertThat(deliveries(shuffled)).isEqualTo(deliveries(subs));
    }

    private static List<String> deliveries(List<Subscription<Object>> subs) {
        MessageBus bus = Fixtures.bus();
        List<String> seen = new ArrayList<>();
        for (Subscription<Object> s : subs) {
            bus.subscribe(s.pattern(), Handler.of(s.handlerId(),
                    m -> seen.add(s.pattern() + "/" + s.handlerId())), s.priority());
        }
        bus.publish(Topic.of("a.b"), "x");
        return seen;
    }
}
