// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/symbol.rs @ 3bc9d273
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

class SymbolTest {

    @Test
    void stringForm() {
        assertThat(new Symbol("ETH-PERP").value()).isEqualTo("ETH-PERP");
        assertThat(new Symbol("ETH-PERP")).hasToString("ETH-PERP");
    }

    @ParameterizedTest
    @CsvSource({"AUDUSD, false, AUDUSD, AUDUSD", "AUD/USD, false, AUD/USD, AUD/USD",
        "CL.FUT, true, CL, CL*", "LO.OPT, true, LO, LO*", "ES.c.0, true, ES, ES*",
        "BTC-27DEC24-100000-C, false, BTC-27DEC24-100000-C, BTC-27DEC24-100000-C"})
    void compositeRootAndTopic(String input, boolean composite, String root, String topic) {
        Symbol symbol = new Symbol(input);
        assertThat(symbol.isComposite()).isEqualTo(composite);
        assertThat(symbol.root()).isEqualTo(root);
        assertThat(symbol.topic()).isEqualTo(topic);
    }

    @Test
    void validation() {
        assertThatThrownBy(() -> new Symbol("   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Symbol("")).hasMessage("invalid string for 'value', was empty");
        assertThat(new Symbol("\u9f99\u867eUSDT").value()).isEqualTo("\u9f99\u867eUSDT");
    }
}
