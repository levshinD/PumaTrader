// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/money.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.CurrencyType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    private static final Currency USD = Currency.USD;
    private static final Currency AUD = Currency.fromCode("AUD");

    // ---------------------------------------------------------------------------------------------
    // Exact construction (how upstream keeps sub-cent balances and fees)
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"1.0001, 1.0001 USD", "0.000001, 0.000001 USD", "-0.000001, -0.000001 USD",
        "1234.500100, 1234.5001 USD", "1.230000, 1.23 USD", "0.000000, 0.00 USD"})
    void exactUsdRoundTrip(String amount, String expected) {
        Decimal decimal = Decimal.parse(amount);
        Money money = Money.fromDecimalExact(decimal, USD);
        String text = money.toString();
        assertThat(money.currency()).isEqualTo(USD);
        assertThat(money.asDecimal()).isEqualTo(decimal);
        assertThat(text).isEqualTo(expected);
        assertThat(money.toDebugString())
                .isEqualTo("Money(" + expected.substring(0, expected.indexOf(' ')) + ", USD)");
        assertThat(Money.parseExact(text)).isEqualTo(money);
    }

    @Test
    void exactArithmetic() {
        Money balance = Money.fromDecimalExact(Decimal.parse("1.0001"), USD);
        Money fee = Money.fromDecimalExact(Decimal.parse("0.000001"), USD);
        Money sum = balance.add(fee);
        assertThat(sum.asDecimal()).hasToString("1.000101");
        assertThat(Money.parseExact(sum.toString())).isEqualTo(sum);
        assertThat(balance.subtract(fee).asDecimal()).hasToString("1.000099");
        assertThat(fee.negate().asDecimal()).hasToString("-0.000001");
        assertThat(fee.asDecimal().multiply(Decimal.of(3))).hasToString("0.000003");
        assertThat(balance.toFormattedString()).isEqualTo("1.0001 USD");
        assertThat(balance.normalized().asDecimal()).hasToString("1.00");
    }

    @ParameterizedTest
    @ValueSource(longs = {1, -1})
    void exactNativePrecisionRoundTrip(long raw) {
        String amount = (raw < 0 ? "-" : "") + "0.000000001";
        Decimal decimal = Decimal.parse(amount);
        Money expected = Money.fromRaw(raw, USD);
        Money fromDecimal = Money.fromDecimalExact(decimal, USD);
        assertThat(fromDecimal).isEqualTo(expected);
        assertThat(Money.parseExact(amount + " USD")).isEqualTo(expected);
        assertThat(fromDecimal.asDecimal()).isEqualTo(decimal);
        assertThat(fromDecimal).hasToString(amount + " USD");
    }

    @Test
    void exactRejectsNativePrecisionLoss() {
        String amount = "0.0000000001";
        assertThatThrownBy(() -> Money.fromDecimalExact(Decimal.parse(amount), USD))
                .hasMessage("amount exceeds native money precision 9");
        assertThatThrownBy(() -> Money.parseExact(amount + " USD"))
                .hasMessage("amount exceeds native money precision 9");
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 39})
    void exactAcceptsExtraZeroDigits(int zeros) {
        Money money = Money.parseExact("1." + "0".repeat(zeros) + " USD");
        assertThat(money.asDecimal()).hasToString("1.00");
        assertThat(money).hasToString("1.00 USD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-"})
    void exactNormalizesScientificIntegers(String sign) {
        Money money = Money.parseExact(sign + "1" + "0".repeat(39) + "e-39 USD");
        Money withPoint = Money.parseExact(sign + "1" + "0".repeat(39) + ".0e-39 USD");
        assertThat(money).hasToString(sign + "1.00 USD");
        assertThat(withPoint).isEqualTo(money);
    }

    @ParameterizedTest
    @ValueSource(strings = {"e0", "E0", ""})
    void exactRejectsDigitsBeyondDecimalCapacity(String exponent) {
        assertThatThrownBy(() -> Money.parseExact("1." + "0".repeat(28) + "1" + exponent + " USD"))
                .hasMessage("amount exceeds native money precision 9");
    }

    @ParameterizedTest
    @CsvSource({"1.0001e0 USD, 1.0001 USD", "1.234e-3 USD, 0.001234 USD",
        "1.000001E+2 USD, 100.0001 USD", "-.0000 USD, 0.00 USD", "0e32767 USD, 0.00 USD"})
    void exactScientific(String input, String expected) {
        assertThat(Money.parseExact(input)).hasToString(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "None", "1e", "1e1.5"})
    void exactRejectsInvalidExponents(String amount) {
        assertThatThrownBy(() -> Money.parseExact(amount + " USD"))
                .hasMessage("Invalid decimal value '" + amount + "'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1..0", "1.2.3", "-", ".", "+-1", "1.5x0", "1e40000"})
    void exactRejectsMalformedAmounts(String amount) {
        assertThatThrownBy(() -> Money.parseExact(amount + " USD"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void exactOverflowNamesItsContext() {
        assertThatThrownBy(() -> Money.parseExact("1e100 USD")).hasMessage(
                "Overflow in exact Money construction (mantissa=1, exponent=100, precision=9)");
    }

    @Test
    void exactRejectsOverflow() {
        Decimal maximum = Money.fromRaw(Money.RAW_MAX, USD).asDecimal();
        Decimal minimum = Money.fromRaw(Money.RAW_MIN, USD).asDecimal();
        assertThatThrownBy(() -> Money.fromDecimalExact(maximum.add(Decimal.ONE), USD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.fromDecimalExact(minimum.subtract(Decimal.ONE), USD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Money.fromDecimalExact(maximum, USD).raw()).isEqualTo(Money.RAW_MAX);
        assertThat(Money.fromDecimalExact(minimum, USD).raw()).isEqualTo(Money.RAW_MIN);
    }

    @Test
    void fromDecimalNativeKeepsNineDecimals() {
        assertThat(Money.fromDecimalNative(Decimal.parse("1.0000000015"), USD).raw())
                .isEqualTo(1_000_000_002L);
        assertThat(Money.fromDecimalNative(Decimal.parse("1.0000000025"), USD).raw())
                .isEqualTo(1_000_000_002L);
        assertThat(Money.fromDecimalNative(Decimal.parse("0.000001"), USD))
                .hasToString("0.000001 USD");
    }

    // ---------------------------------------------------------------------------------------------
    // Equality and ordering
    // ---------------------------------------------------------------------------------------------

    @Test
    void orderingIsByCodeThenAmount() {
        Money audLow = Money.of(-1.0, AUD);
        Money audHigh = Money.of(100.0, AUD);
        Money usdLow = Money.of(-100.0, USD);
        Money usdHigh = Money.of(1.0, USD);
        assertThat(audHigh).isLessThan(usdLow);
        List<Money> sorted = new ArrayList<>(List.of(usdHigh, audHigh, usdLow, audLow));
        sorted.sort(null);
        assertThat(sorted).containsExactly(audLow, audHigh, usdLow, usdHigh);
        assertThat(new TreeSet<>(List.of(usdHigh, audHigh, usdLow, audLow)))
                .containsExactly(audLow, audHigh, usdLow, usdHigh);
    }

    @Test
    void comparingEqualMatchesEquality() {
        Currency currency = new Currency("TST", 2, 1, "Test fiat", CurrencyType.FIAT);
        Currency sameCode = new Currency("TST", 8, 2, "Test crypto", CurrencyType.CRYPTO);
        Currency otherCode = new Currency("TSU", 2, 1, "Other fiat", CurrencyType.FIAT);
        Money money = Money.fromRaw(1, currency);
        assertThat(money).isEqualTo(Money.fromRaw(1, sameCode));
        assertThat(money.compareTo(Money.fromRaw(1, sameCode))).isZero();
        assertThat(money).isNotEqualTo(Money.fromRaw(2, sameCode));
        assertThat(money.compareTo(Money.fromRaw(2, sameCode))).isNotZero();
        assertThat(money).isNotEqualTo(Money.fromRaw(1, otherCode));
        assertThat(money.compareTo(Money.fromRaw(1, otherCode))).isNotZero();
        assertThat(money.hashCode()).isEqualTo(Money.fromRaw(1, sameCode).hashCode());
    }

    @Test
    void comparisons() {
        Money m1 = Money.of(100.0, USD);
        Money m2 = Money.of(200.0, USD);
        assertThat(m1).isLessThan(m2);
        assertThat(m2).isGreaterThan(m1);
        assertThat(m1).isEqualTo(Money.of(100.0, USD));
    }

    // ---------------------------------------------------------------------------------------------
    // Construction
    // ---------------------------------------------------------------------------------------------

    @Test
    void fromQuantityRejectsNonCanonicalRaw() {
        Quantity quantity = new Quantity(1, (byte) 8);
        Currency token = new Currency("TOKEN", 9, 0, "Token", CurrencyType.CRYPTO);
        assertThatThrownBy(() -> Money.fromQuantity(quantity, token)).hasMessage(
                "Invalid fixed-point raw value 1 for precision 8: remainder 1 when divided by scale"
                        + " 10. Raw value should be a multiple of 10. This indicates data corruption or"
                        + " incorrect precision/scaling upstream");
        assertThat(Money.fromQuantity(Quantity.parse("1.5"), USD)).hasToString("1.50 USD");
        assertThatThrownBy(() -> Money.fromQuantity(Quantity.parse("1.005"), USD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.fromQuantity(Quantity.UNDEF, USD))
                .hasMessage("quantity was undefined");
    }

    @Test
    void extremeMoneyRoundTripsThroughRaw() {
        Money max = Money.of(Money.MAX, USD);
        Money min = Money.of(Money.MIN, USD);
        assertThat(max.raw()).isEqualTo(Money.RAW_MAX);
        assertThat(min.raw()).isEqualTo(Money.RAW_MIN);
        assertThatCode(() -> Money.fromRaw(max.raw(), USD)).doesNotThrowAnyException();
        assertThatThrownBy(() -> Money.fromRaw(Money.RAW_MAX + 1, USD)).hasMessage("`raw` value "
                + (Money.RAW_MAX + 1) + " exceeded bounds [" + Money.RAW_MIN + ", " + Money.RAW_MAX
                + "] for Money");
    }

    @Test
    void outOfRangeDoublesAreRejected() {
        assertThatThrownBy(() -> Money.of(Money.MAX + 1.0, USD)).hasMessage(
                "invalid f64 for 'amount' not in range [-9223372036, 9223372036], was 9223372037");
    }

    @Test
    void basics() {
        Money zero = Money.zero(USD);
        assertThat(zero.raw()).isZero();
        assertThat(zero.currency()).isEqualTo(USD);
        assertThat(zero.isZero()).isTrue();
        assertThat(zero).isEqualTo(Money.parse("0.0 USD"));
        assertThat(Money.of(1.0, USD).isZero()).isFalse();
        assertThat(Money.of(100.0, USD).isPositive()).isTrue();
        assertThat(Money.of(0.0, USD).isPositive()).isFalse();
        assertThat(Money.of(-100.0, USD).isPositive()).isFalse();
        assertThat(Money.of(-100.0, USD).abs()).isEqualTo(Money.of(100.0, USD));
        assertThat(Money.of(100.0, USD).negate()).isEqualTo(Money.parse("-100.0 USD"));
    }

    @Test
    void newUsdAndBtc() {
        Money usd = Money.of(1000.0, USD);
        assertThat(usd).hasToString("1000.00 USD");
        assertThat(usd.toFormattedString()).isEqualTo("1_000.00 USD");
        assertThat(usd.asDecimal()).hasToString("1000.00");
        Money btc = Money.of(10.3, Currency.BTC);
        assertThat(btc).hasToString("10.30000000 BTC");
        assertThat(btc.toFormattedString()).isEqualTo("10.30000000 BTC");
    }

    @ParameterizedTest
    @CsvSource({"42.0, JPY, 'Money(42, JPY)', 42 JPY", "0.0, USD, 'Money(0.00, USD)', 0.00 USD",
        "-1010.12, USD, 'Money(-1010.12, USD)', -1010.12 USD",
        "1010.12, USD, 'Money(1010.12, USD)', 1010.12 USD",
        "123.456789, BTC, 'Money(123.45678900, BTC)', 123.45678900 BTC"})
    void formatting(double value, String code, String debug, String display) {
        Money money = Money.of(value, Currency.fromCode(code));
        assertThat(money.toDebugString()).isEqualTo(debug);
        assertThat(money).hasToString(display);
    }

    @Test
    void formattingKeepsDigitsBeyondDoublePrecision() {
        Currency tst9 = new Currency("TST9", 9, 0, "Test 9dp", CurrencyType.CRYPTO);
        Money money = Money.fromDecimal(Decimal.parse("1234567890.123456789"), tst9);
        assertThat(money.toFormattedString()).isEqualTo("1_234_567_890.123456789 TST9");
        assertThat(Money.fromDecimal(Decimal.parse("9007199253.999999999"), tst9).toDebugString())
                .isEqualTo("Money(9007199253.999999999, TST9)");
        assertThat(Money.fromDecimal(Decimal.parse("-9007199253.999999999"), tst9).toDebugString())
                .isEqualTo("Money(-9007199253.999999999, TST9)");
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    @Test
    void arithmetic() {
        assertThat(Money.of(1.0, USD).add(Money.of(2.0, USD)).raw())
                .isEqualTo(Money.of(3.0, USD).raw());
        Money difference = Money.of(1000.0, USD).subtract(Money.of(250.0, USD));
        assertThat(difference.asDouble()).isEqualTo(750.0);
        assertThat(difference.currency()).isEqualTo(USD);
    }

    @Test
    void currencyMismatchThrows() {
        Money usd = Money.of(1.0, USD);
        Money aud = Money.of(1.0, AUD);
        assertThatThrownBy(() -> usd.add(aud)).hasMessage("Currency mismatch: cannot add AUD to USD");
        assertThatThrownBy(() -> usd.subtract(aud))
                .hasMessage("Currency mismatch: cannot subtract AUD from USD");
        assertThatThrownBy(() -> usd.checkedAdd(aud)).hasMessageStartingWith("Currency mismatch");
        assertThatThrownBy(() -> usd.checkedSubtract(aud)).hasMessageStartingWith("Currency mismatch");
    }

    @Test
    void arithmeticAllowsRawIntermediates() {
        Money unit = Money.fromRaw(1, USD);
        Money max = Money.fromRaw(Money.RAW_MAX, USD);
        Money min = Money.fromRaw(Money.RAW_MIN, USD);
        Money aboveMax = max.add(unit);
        Money belowMin = min.subtract(unit);
        assertThat(aboveMax.raw()).isEqualTo(Money.RAW_MAX + 1);
        assertThat(belowMin.raw()).isEqualTo(Money.RAW_MIN - 1);
        assertThat(aboveMax.subtract(unit)).isEqualTo(max);
        assertThat(belowMin.add(unit)).isEqualTo(min);
    }

    @Test
    void checkedArithmetic() {
        Money one = Money.of(1.0, USD);
        Money max = Money.fromRaw(Money.RAW_MAX, USD);
        Money min = Money.fromRaw(Money.RAW_MIN, USD);
        assertThat(Money.of(100.0, USD).checkedAdd(Money.of(50.0, USD)))
                .isEqualTo(Money.of(150.0, USD));
        assertThat(Money.of(100.0, USD).checkedSubtract(Money.of(40.0, USD)))
                .isEqualTo(Money.of(60.0, USD));
        assertThat(max.checkedAdd(one)).isNull();
        assertThat(min.checkedSubtract(one)).isNull();
        assertThat(min.checkedAdd(one.negate())).isNull();
        assertThat(min.checkedAdd(min)).isNull();
        assertThat(max.checkedSubtract(one.negate())).isNull();
        assertThat(max.checkedSubtract(min)).isNull();
        assertThat(max.subtract(one).checkedAdd(one)).isEqualTo(max);
        assertThat(min.add(one).checkedSubtract(one)).isEqualTo(min);
    }

    @Test
    void checkPositive() {
        assertThatCode(() -> Money.checkPositive(Money.of(1.0, USD), "amount"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Money.checkPositive(Money.zero(USD), "amount"))
                .hasMessage("invalid `Money` for 'amount' not positive, was 0.00 USD");
    }

    // ---------------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"0USD", "0x00 USD", "0 US", "0 USD USD"})
    void parsingRejectsInvalidInput(String input) {
        assertThatThrownBy(() -> Money.parse(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parsingErrorsMatchUpstream() {
        assertThatThrownBy(() -> Money.parse("invalid UNKNOWN_FROM_STR"))
                .hasMessage("Unknown currency: UNKNOWN_FROM_STR");
        assertThatThrownBy(() -> Money.parse("1__e+ USD"))
                .hasMessage("Error parsing amount '1__e+' as Decimal: Failed to parse");
        assertThatThrownBy(() -> Money.parse("0USD"))
                .hasMessage("Error invalid input format '0USD'. Expected '<amount> <currency>'");
        assertThatThrownBy(() -> Money.parse("0x00 USD"))
                .hasMessage("Invalid decimal value '0x00'");
    }

    @ParameterizedTest
    @CsvSource({"0 USD, USD, 0.00", "1.1 AUD, AUD, 1.10", "1.12345678 BTC, BTC, 1.12345678",
        "10_000.10 USD, USD, 10000.10", "-123.45 USD, USD, -123.45", "1_234.56 USD, USD, 1234.56",
        "1_000_000 EUR, EUR, 1000000.00", "99_999.99 GBP, GBP, 99999.99",
        "'1.5\u00A0USD', USD, 1.50", "'  2\t USD  ', USD, 2.00"})
    void parsing(String input, String code, String amount) {
        Money money = Money.parse(input);
        assertThat(money.currency().code()).isEqualTo(code);
        assertThat(money.asDecimal()).hasToString(amount);
    }

    @ParameterizedTest
    @CsvSource({"1.005 USD, 1.00", "1.015 USD, 1.02", "-1.005 USD, -1.00", "-1.015 USD, -1.02"})
    void parsingRoundsHalfToEven(String input, String expected) {
        Money money = Money.parse(input);
        assertThat(money).isEqualTo(Money.fromDecimal(Decimal.parse(expected), USD));
        assertThat(money.asDecimal()).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"1e7 USD, 10000000.00", "2.5e3 EUR, 2500.00", "1.234e-2 GBP, 0.01", "5E-3 JPY, 0"})
    void parsingScientificNotation(String input, String expected) {
        assertThat(Money.parse(input).asDecimal()).hasToString(expected);
    }

    @Test
    void fromDecimalRounding() {
        assertThat(Money.fromDecimal(Decimal.parse("123.45"), USD).asDouble()).isEqualTo(123.45);
        assertThat(Money.fromDecimal(Decimal.parse("1.005"), USD).asDouble()).isEqualTo(1.0);
        assertThat(Money.fromDecimal(Decimal.parse("1.015"), USD).asDouble()).isEqualTo(1.02);
        assertThatThrownBy(() -> Money.fromDecimal(Decimal.MAX, USD)).hasMessage(
                "Decimal value exceeds MoneyRaw range [" + Money.RAW_MIN + ", " + Money.RAW_MAX + "]");
    }

    @Test
    void fromMantissaExponent() {
        assertThat(Money.fromMantissaExponent(12345, -2, USD)).isEqualTo(Money.parse("123.45 USD"));
        assertThat(Money.fromMantissaExponent(12345, -3, USD).raw()).isEqualTo(12_340_000_000L);
        assertThat(Money.fromMantissaExponent(0, 100, USD)).isEqualTo(Money.zero(USD));
    }

    // ---------------------------------------------------------------------------------------------
    // Properties
    // ---------------------------------------------------------------------------------------------

    @Provide
    Arbitrary<Money> exactAmounts() {
        return Arbitraries.longs().between(Money.RAW_MIN, Money.RAW_MAX)
                .map(raw -> Money.fromRaw(raw, USD));
    }

    @Property
    void exactParseFormatRoundTrip(@ForAll("exactAmounts") Money money) {
        assertThat(Money.parseExact(money.toString())).isEqualTo(money);
        assertThat(Money.fromDecimalExact(money.asDecimal(), USD)).isEqualTo(money);
        assertThat(money.asDecimal().compareTo(Decimal.parse(BigDecimal.valueOf(money.raw(), 9)
                .toPlainString()))).isZero();
    }

    @Property
    void addThenSubtractIsIdentity(@ForAll("exactAmounts") Money a, @ForAll("exactAmounts") Money b) {
        Money sum = a.checkedAdd(b);
        java.math.BigInteger exact = java.math.BigInteger.valueOf(a.raw())
                .add(java.math.BigInteger.valueOf(b.raw()));
        if (exact.compareTo(java.math.BigInteger.valueOf(Money.RAW_MIN)) >= 0
                && exact.compareTo(java.math.BigInteger.valueOf(Money.RAW_MAX)) <= 0) {
            assertThat(sum).isNotNull();
            assertThat(sum.subtract(b)).isEqualTo(a);
        } else {
            assertThat(sum).isNull();
        }
    }
}
