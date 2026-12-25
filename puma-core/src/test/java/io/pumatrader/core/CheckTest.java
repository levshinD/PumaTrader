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

import static org.assertj.core.api.Assertions.assertThat;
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

    @Test
    void predicates() {
        assertThatCode(() -> Check.predicateTrue(true, "msg")).doesNotThrowAnyException();
        assertThatThrownBy(() -> Check.predicateTrue(false, "msg")).hasMessage("msg");
        assertThatCode(() -> Check.predicateFalse(false, "msg")).doesNotThrowAnyException();
        assertThatThrownBy(() -> Check.predicateFalse(true, "msg")).hasMessage("msg");
    }

    @Test
    void validStringUtf8Rejects() {
        assertThatThrownBy(() -> Check.validStringUtf8("", "value"))
                .hasMessage("invalid string for 'value', was empty");
        assertThatThrownBy(() -> Check.validStringUtf8(" \u2003 ", "value"))
                .hasMessage("invalid string for 'value', was all whitespace");
    }

    @Test
    void validStringAsciiOptional() {
        assertThatCode(() -> Check.validStringAsciiOptional(null, "value")).doesNotThrowAnyException();
        assertThatCode(() -> Check.validStringAsciiOptional("ok", "value")).doesNotThrowAnyException();
        assertThatThrownBy(() -> Check.validStringAsciiOptional(" ", "value"))
                .hasMessage("invalid string for 'value', was all whitespace");
    }

    @Test
    void passingChecksDoNotThrow() {
        assertThatCode(() -> {
            Check.stringContains("TRADER-001", "-", "value");
            Check.equal("a", "a", "lhs", "rhs");
            Check.positive(1, "qty");
            Check.positive(Decimal.parse("0.1"), "qty");
            Check.nonNegative(0L, "qty");
            Check.nonNegative(0.0, "x");
            Check.inRangeInclusive(0, 0, 10, "n");
            Check.inRangeInclusive(10, 0, 10, "n");
            Check.inRangeInclusive(0.0 - 1e-16, 0.0, 1.0, "x");
        }).doesNotThrowAnyException();
    }

    @Test
    void decimalAndDoubleMessages() {
        assertThatThrownBy(() -> Check.positive(Decimal.parse("0.00"), "qty"))
                .hasMessage("invalid Decimal for 'qty' not positive, was 0.00");
        assertThatThrownBy(() -> Check.positive(Decimal.parse("-1"), "qty"))
                .hasMessage("invalid Decimal for 'qty' not positive, was -1");
        assertThatThrownBy(() -> Check.nonNegative(Double.NaN, "x"))
                .hasMessage("invalid f64 for 'x', was NaN");
        assertThatThrownBy(() -> Check.nonNegative(-0.5, "x"))
                .hasMessage("invalid f64 for 'x' negative, was -0.5");
        assertThatThrownBy(() -> Check.inRangeInclusive(Double.POSITIVE_INFINITY, 0.0, 1.0, "x"))
                .hasMessage("invalid f64 for 'x', was inf");
        assertThatThrownBy(() -> Check.inRangeInclusive(1.1, 0.0, 1.0, "x"))
                .hasMessage("invalid f64 for 'x' not in range [0, 1], was 1.1");
        assertThatThrownBy(() -> Check.inRangeInclusive(-0.1, 0.0, 1.0, "x"))
                .hasMessage("invalid f64 for 'x' not in range [0, 1], was -0.1");
        assertThatThrownBy(() -> Check.inRangeInclusive(-1, 0, 10, "n"))
                .hasMessage("invalid long for 'n' not in range [0, 10], was -1");
        assertThatThrownBy(() -> Check.equal(1L, 2, "lhs", "rhs"))
                .hasMessage("'lhs' Long of 1 was not equal to 'rhs' Integer of 2");
    }

    @ParameterizedTest
    @CsvSource({
        "0.0, 0", "-0.0, -0", "1.0, 1", "1.5, 1.5", "-2.25, -2.25", "100.0, 100",
        "9223372036.0, 9223372036", "9223372036.1, 9223372036.1", "1.0E21, 1000000000000000000000",
        "1.0E-7, 0.0000001", "1.5E-10, 0.00000000015", "0.1, 0.1", "123456.789, 123456.789",
    })
    void f64FormatsAsRustDisplay(double value, String expected) {
        assertThat(Check.f64(value)).isEqualTo(expected);
    }

    @Test
    void f64FormatsSpecialValuesAsRust() {
        assertThat(Check.f64(Double.NaN)).isEqualTo("NaN");
        assertThat(Check.f64(Double.POSITIVE_INFINITY)).isEqualTo("inf");
        assertThat(Check.f64(Double.NEGATIVE_INFINITY)).isEqualTo("-inf");
        // Rust prints the smallest subnormal as 0.000…0005, 326 characters.
        assertThat(Check.f64(Double.MIN_VALUE)).hasSize(326).endsWith("5").startsWith("0.000");
    }

    @Test
    void whitespaceIsUnicodeWhiteSpaceAsInRust() {
        int[] white = {0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680, 0x2000, 0x200A, 0x2028,
            0x2029, 0x202F, 0x205F, 0x3000};
        for (int c : white) {
            assertThat(Check.isWhitespace(c)).as("U+%04X", c).isTrue();
        }
        int[] notWhite = {0x1C, 0x1D, 0x1E, 0x1F, 0x08, 0x200B, 0xFEFF, 'a', '_'};
        for (int c : notWhite) {
            assertThat(Check.isWhitespace(c)).as("U+%04X", c).isFalse();
        }
        // Not whitespace in Rust, so a string of it is valid.
        assertThatCode(() -> Check.validStringUtf8("\u001C", "value")).doesNotThrowAnyException();
    }
}
