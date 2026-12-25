// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/strategy_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class StrategyIdTest {

    @Test
    void stringForm() {
        StrategyId strategyId = new StrategyId("EMACross-001");
        assertThat(strategyId.value()).isEqualTo("EMACross-001");
        assertThat(strategyId).hasToString("EMACross-001");
        assertThat(strategyId.tag()).isEqualTo("001");
    }

    @Test
    void external() {
        assertThat(StrategyId.external().value()).isEqualTo("EXTERNAL");
        assertThat(new StrategyId("EXTERNAL")).isEqualTo(StrategyId.external());
        assertThat(StrategyId.external().isExternal()).isTrue();
        assertThat(new StrategyId("EMACross-001").isExternal()).isFalse();
        assertThat(StrategyId.external().tag()).isEqualTo("EXTERNAL");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "None"})
    void normalizeOrderIdTagDropsUnassignedTags(String tag) {
        assertThat(StrategyId.normalizeOrderIdTag(tag)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"001", "ABC"})
    void normalizeOrderIdTagKeepsRealTags(String tag) {
        assertThat(StrategyId.normalizeOrderIdTag(tag)).contains(tag);
    }

    @ParameterizedTest
    @ValueSource(strings = {"001", "ABC", "None", ""})
    void checkOrderIdTagAcceptsTagsWithoutSeparator(String tag) {
        assertThatCode(() -> StrategyId.checkOrderIdTag(tag)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"A-B", "-001", "001-"})
    void checkOrderIdTagRejectsSeparator(String tag) {
        assertThatThrownBy(() -> StrategyId.checkOrderIdTag(tag)).hasMessage(
                "`order_id_tag` cannot contain the '-' strategy ID separator, was '" + tag + "'");
    }

    @Test
    void checkOrderIdTagRejectsTagsThatTagWouldTruncate() {
        assertThat(new StrategyId("HyphenTagStrategy-A-B").tag()).isEqualTo("B");
        assertThatThrownBy(() -> StrategyId.checkOrderIdTag("A-B"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingSeparator() {
        assertThatThrownBy(() -> new StrategyId("EMACross001"))
                .hasMessage("invalid string for 'value' did not contain '-', was 'EMACross001'");
    }

    @ParameterizedTest
    @CsvSource({"-001, `value` name part (before '-') cannot be empty",
        "EMACross-, `value` tag part (after '-') cannot be empty"})
    void emptyComponents(String value, String message) {
        assertThatThrownBy(() -> new StrategyId(value)).hasMessage(message);
    }
}
