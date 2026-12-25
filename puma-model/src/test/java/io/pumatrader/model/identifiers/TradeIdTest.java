// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/trade_id.rs @ 3bc9d273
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

class TradeIdTest {

    @Test
    void preservesValue() {
        assertThat(new TradeId("TRADE-13")).hasToString("TRADE-13");
        TradeId tradeId = new TradeId("1234567890");
        assertThat(tradeId.value()).isEqualTo("1234567890");
        assertThat(tradeId.toDebugString()).isEqualTo("TradeId('1234567890')");
    }

    @ParameterizedTest
    @CsvSource(value = {"'', String is empty", "' ', String contains only whitespace",
        "é, String contains non-ASCII character", "'\t\n\f\r ', String contains only whitespace"})
    void rejectsInvalidInput(String input, String message) {
        assertThatThrownBy(() -> new TradeId(input)).hasMessage(message);
    }

    @Test
    void rejectsNul() {
        assertThatThrownBy(() -> new TradeId("trade\0id"))
                .hasMessage("String contains interior NUL byte");
    }

    @Test
    void verticalTabIsNotAsciiWhitespaceInRust() {
        assertThat(new TradeId("\u000B").value()).isEqualTo("\u000B");
    }

    @Test
    void lengthLimit() {
        String maximum = "123456789012345678901234567890123456";
        assertThat(new TradeId(maximum).value()).isEqualTo(maximum);
        assertThatThrownBy(() -> new TradeId(maximum + "7"))
                .hasMessage("String exceeds maximum length of 36 characters, was 37");
        assertThatThrownBy(() -> new TradeId("A".repeat(37)))
                .hasMessageContaining("exceeds maximum length");
        // Upstream counts UTF-8 bytes and checks the length before ASCII.
        assertThatThrownBy(() -> new TradeId("é".repeat(19)))
                .hasMessage("String exceeds maximum length of 36 characters, was 38");
    }

    @Test
    void equalityAndOrdering() {
        assertThat(new TradeId("TRADE12345")).isEqualTo(new TradeId("TRADE12345"));
        assertThat(new TradeId("TRADE12345")).isLessThan(new TradeId("TRADE12346"));
    }
}
