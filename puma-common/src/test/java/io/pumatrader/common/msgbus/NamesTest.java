// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/mstr.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code mstr.rs} tests. The Rust {@code From} and {@code Deref} tests do not apply. */
class NamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"data.quotes.BINANCE.BTCUSDT", "events.order.filled", "a",
        "a.b.c.d.e.f"})
    void topicValid(String input) {
        assertThat(Topic.of(input).value()).isEqualTo(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.*.BINANCE", "events.order.*", "*", "data.quotes.?", "a?b"})
    void topicRejectsWildcards(String input) {
        assertThatThrownBy(() -> Topic.of(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource(value = {"'' | invalid string for 'value', was empty",
        "'   ' | invalid string for 'value', was all whitespace",
        "data.* | Topic `value` contained invalid characters, was data.*"}, delimiter = '|')
    void topicExactError(String input, String expected) {
        assertThatThrownBy(() -> Topic.of(input)).hasMessage(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DataEngine.execute", "RiskEngine.process"})
    void endpointValid(String input) {
        assertThat(Endpoint.of(input).value()).isEqualTo(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DataEngine.*", "*.execute", "Risk?Engine"})
    void endpointRejectsWildcards(String input) {
        assertThatThrownBy(() -> Endpoint.of(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource(value = {"'' | invalid string for 'value', was empty",
        "'   ' | invalid string for 'value', was all whitespace",
        "Risk?Engine | Endpoint `value` contained invalid characters, was Risk?Engine"},
        delimiter = '|')
    void endpointExactError(String input, String expected) {
        assertThatThrownBy(() -> Endpoint.of(input)).hasMessage(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data.*", "*.quotes.*", "data.?.BINANCE", "*",
        "exact.match.no.wildcards"})
    void patternAcceptsAll(String input) {
        assertThat(Pattern.of(input).value()).isEqualTo(input);
        assertThat(Pattern.checked(input).value()).isEqualTo(input);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n"})
    void patternCheckedRejectsEmptyWhitespace(String input) {
        assertThatThrownBy(() -> Pattern.checked(input))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Pattern.of(input).value()).isEqualTo(input);
    }

    @Test
    void topicToPattern() {
        Pattern pattern = Topic.of("data.quotes.BINANCE.BTCUSDT").asPattern();

        assertThat(pattern.value()).isEqualTo("data.quotes.BINANCE.BTCUSDT");
        assertThat(pattern.matches(Topic.of("data.quotes.BINANCE.BTCUSDT"))).isTrue();
    }

    @Test
    void equalityByValue() {
        assertThat(Topic.of("a.b")).isEqualTo(Topic.of("a.b")).hasSameHashCodeAs(Topic.of("a.b"))
                .hasToString("a.b");
        assertThat(Endpoint.of("A.b")).isEqualTo(Endpoint.of("A.b")).hasToString("A.b");
        assertThat(Pattern.of("a.*")).isEqualTo(Pattern.of("a.*")).isNotEqualTo(Pattern.of("a"));
    }

    /** Patterns order by UTF-8 bytes, as Rust orders {@code str}, not by UTF-16 units. */
    @Test
    void patternsOrderByUtf8Bytes() {
        List<Pattern> patterns = List.of(Pattern.of("\uFF5E"), Pattern.of("\uD83D\uDE00"),
                Pattern.of("a.topic"), Pattern.of("a.*"));

        assertThat(patterns.stream().sorted().map(Pattern::value))
                .containsExactly("a.*", "a.topic", "\uFF5E", "\uD83D\uDE00");
    }

    @Provide
    Arbitrary<String> validTopics() {
        Arbitrary<String> segment = Arbitraries.strings().withCharRange('a', 'z')
                .withCharRange('A', 'Z').withCharRange('0', '9').withChars('_').ofMinLength(1)
                .ofMaxLength(16).filter(s -> Character.isLetter(s.charAt(0)));
        return segment.list().ofMinSize(1).ofMaxSize(5).map(s -> String.join(".", s));
    }

    @Provide
    Arbitrary<String> withWildcards() {
        Arbitrary<String> segment = Arbitraries.oneOf(validTopics(), Arbitraries.of("*", "?"));
        return segment.list().ofMinSize(1).ofMaxSize(5).map(s -> String.join(".", s))
                .filter(s -> s.contains("*") || s.contains("?"));
    }

    @Property
    void topicAndEndpointRoundTrip(@ForAll("validTopics") String s) {
        assertThat(Topic.of(s).value()).isEqualTo(s);
        assertThat(Endpoint.of(s).value()).isEqualTo(s);
        assertThat(Topic.of(s).asPattern().value()).isEqualTo(s);
    }

    @Property
    void wildcardsArePatternsOnly(@ForAll("withWildcards") String s) {
        assertThat(Pattern.of(s).value()).isEqualTo(s);
        assertThatThrownBy(() -> Topic.of(s)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Endpoint.of(s)).isInstanceOf(IllegalArgumentException.class);
    }
}
