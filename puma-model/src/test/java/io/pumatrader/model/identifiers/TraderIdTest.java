// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/trader_id.rs @ 3bc9d273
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

class TraderIdTest {

    @Test
    void stringForm() {
        TraderId traderId = new TraderId("TRADER-001");
        assertThat(traderId.value()).isEqualTo("TRADER-001");
        assertThat(traderId).hasToString("TRADER-001");
        assertThat(traderId.tag()).isEqualTo("001");
    }

    @Test
    void external() {
        assertThat(TraderId.external().value()).isEqualTo("EXTERNAL-0");
        assertThat(TraderId.external().isExternal()).isTrue();
        assertThat(new TraderId("TRADER-001").isExternal()).isFalse();
    }

    @Test
    void tagIsAfterTheLastDash() {
        assertThat(new TraderId("MY-TRADER-007").tag()).isEqualTo("007");
    }

    @Test
    void missingSeparator() {
        assertThatThrownBy(() -> new TraderId("TRADER001"))
                .hasMessage("invalid string for 'value' did not contain '-', was 'TRADER001'");
    }

    @ParameterizedTest
    @CsvSource({"-001, `value` name part (before '-') cannot be empty",
        "TRADER-, `value` tag part (after '-') cannot be empty"})
    void emptyComponents(String value, String message) {
        assertThatThrownBy(() -> new TraderId(value)).hasMessage(message);
    }

    @Test
    void invalidStrings() {
        assertThatThrownBy(() -> new TraderId("")).hasMessage("invalid string for 'value', was empty");
        assertThatThrownBy(() -> new TraderId("TRADÉR-001"))
                .hasMessageContaining("contained a non-ASCII char");
    }
}
