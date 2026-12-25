// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/correctness.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CheckTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "''|invalid string for 'value', was empty",
        "'   '|invalid string for 'value', was all whitespace",
        "'a\u00e9'|invalid string for 'value' contained a non-ASCII char, was 'a\u00e9'",
    })
    void validStringAsciiRejects(String input, String message) {
        assertThatThrownBy(() -> Check.validStringAscii(input, "value"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
    }

    @Test
    void validStringAsciiAccepts() {
        assertThatCode(() -> Check.validStringAscii("BTC-PERPETUAL", "value")).doesNotThrowAnyException();
        assertThatCode(() -> Check.validStringUtf8("caf\u00e9", "value")).doesNotThrowAnyException();
    }

    @Test
    void stringContains() {
        assertThatThrownBy(() -> Check.stringContains("TRADER", "-", "value"))
                .hasMessage("invalid string for 'value' did not contain '-', was 'TRADER'");
    }

    @Test
    void numericChecks() {
        assertThatThrownBy(() -> Check.positive(0, "qty"))
                .hasMessage("invalid long for 'qty' not positive, was 0");
        assertThatThrownBy(() -> Check.nonNegative(-1L, "qty"))
                .hasMessage("invalid long for 'qty' negative, was -1");
        assertThatThrownBy(() -> Check.nonNegative(Double.POSITIVE_INFINITY, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Check.inRangeInclusive(11, 0, 10, "n"))
                .hasMessage("invalid long for 'n' not in range [0, 10], was 11");
        assertThatCode(() -> Check.inRangeInclusive(1.0 + 1e-16, 0.0, 1.0, "x")).doesNotThrowAnyException();
        assertThatThrownBy(() -> Check.inRangeInclusive(Double.NaN, 0.0, 1.0, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Check.equal("a", "b", "lhs", "rhs"))
                .hasMessage("'lhs' String of a was not equal to 'rhs' String of b");
    }
}
