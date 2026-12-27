// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/matching.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MatchingTest {

    private static boolean matches(String topic, String pattern) {
        return Matching.isMatching(topic.getBytes(StandardCharsets.UTF_8),
                pattern.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @CsvSource({"a, *, true", "a, a, true", "a, b, false",
        "data.quotes.BINANCE, data.*, true", "data.quotes.BINANCE, data.quotes*, true",
        "data.quotes.BINANCE, data.*.BINANCE, true",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.*, true",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.ETH*, true",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.ETH???, false",
        "data.trades.BINANCE.ETHUSD, data.*.BINANCE.ETH???, true",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.ET[HC]USDT, false",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.ET[!ABC]USDT, false",
        "data.trades.BINANCE.ETHUSDT, data.*.BINANCE.ET[^ABC]USDT, false"})
    void isMatching(String topic, String pattern, boolean expected) {
        assertThat(Pattern.of(pattern).matches(Topic.of(topic))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(value = {"'' | '' | true", "'' | * | true", "'' | ? | false", "'' | a | false",
        "a | '' | false", "abc | * | true", "abc | *** | true", "abc | ??? | true",
        "abc | ???? | false", "abc | ?? | false", "abc | a**c | true", "abc | **c | true",
        "abc | a** | true", "abc | *?* | true", "ab | *?* | true", "a | *?* | true",
        "'' | *?* | false", "ab | abc | false", "ab | ab? | false"}, delimiter = '|')
    void isMatchingBytes(String topic, String pattern, boolean expected) {
        assertThat(matches(topic, pattern)).isEqualTo(expected);
    }

    /** {@code ?} matches one byte, so a two-byte character needs two. */
    @Test
    void questionMarkMatchesOneByte() {
        assertThat(matches("é", "?")).isFalse();
        assertThat(matches("é", "??")).isTrue();
    }

    private static String toRegex(String pattern) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            switch (c) {
                case '.' -> regex.append("\\.");
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(c);
            }
        }
        return regex.append('$').toString();
    }

    @ParameterizedTest
    @CsvSource(value = {"a??.quo*es.?I?AN*ET?US*T | ^a..\\.quo.*es\\..I.AN.*ET.US.*T$",
        "da?*.?u*?s??*NC**ETH? | ^da..*\\..u.*.s...*NC.*.*ETH.$"}, delimiter = '|')
    void convertPatternToRegex(String pattern, String regex) {
        assertThat(toRegex(pattern)).isEqualTo(regex);
    }

    /**
     * Upstream's {@code test_matching_backtracking}: 1000 patterns drawn from the topic agree
     * with the equivalent regex. Rust's {@code StdRng} sequence cannot be reproduced, so the
     * patterns come from a seeded Java generator.
     */
    @Test
    void matchingBacktracking() {
        String topic = "data.quotes.BINANCE.ETHUSDT";
        SplittableRandom random = new SplittableRandom(42);
        for (int i = 0; i < 1000; i++) {
            StringBuilder pattern = new StringBuilder();
            for (int k = 0; k < topic.length(); k++) {
                char c = topic.charAt(k);
                double value = random.nextDouble();
                if (value < 0.1) {
                    pattern.append('*');
                } else if (value < 0.3) {
                    pattern.append('?');
                } else if (value >= 0.5) {
                    pattern.append(c);
                }
            }
            String p = pattern.toString();
            assertThat(matches(topic, p)).as("pattern %s", p)
                    .isEqualTo(topic.matches(toRegex(p)));
        }
    }
}
