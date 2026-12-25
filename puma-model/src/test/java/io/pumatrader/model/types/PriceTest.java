// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/price.rs @ 3bc9d273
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
import java.math.BigDecimal;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PriceTest {

    private static final long SCALAR = FixedPoint.FIXED_SCALAR;

    // ---------------------------------------------------------------------------------------------
    // Construction
    // ---------------------------------------------------------------------------------------------

    @Test
    void invalidPrecisionIsRejectedEverywhere() {
        String message = "`precision` exceeded maximum `FIXED_PRECISION` (9), was 50";
        assertThatThrownBy(() -> Price.of(0.0, 50)).hasMessage(message);
        assertThatThrownBy(() -> Price.fromRaw(0, 50)).hasMessage(message);
        assertThatThrownBy(() -> Price.max(50)).hasMessage(message);
        assertThatThrownBy(() -> Price.min(50)).hasMessage(message);
        assertThatThrownBy(() -> Price.zero(50)).hasMessage(message);
    }

    @Test
    void outOfRangeDoublesAreRejected() {
        assertThatThrownBy(() -> Price.of(Price.MAX + 1.0, 9)).hasMessage(
                "invalid f64 for 'value' not in range [-9223372036, 9223372036], was 9223372037");
        assertThatThrownBy(() -> Price.of(Price.MIN - 1.0, 9))
                .hasMessageStartingWith("invalid f64 for 'value' not in range");
        assertThatThrownBy(() -> Price.of(Double.NaN, 9)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Price.of(Double.POSITIVE_INFINITY, 9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Price.of(Double.NEGATIVE_INFINITY, 9))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void construction() {
        Price price = Price.of(1.23456, 4);
        assertThat(price.precision()).isEqualTo((byte) 4);
        assertThat(price.raw()).isEqualTo(1_234_600_000L);
        assertThat(Price.of(-1.0, 2).raw()).isNegative();
    }

    @Test
    void extremePricesRoundTripThroughRaw() {
        Price max = Price.of(Price.MAX, 0);
        Price min = Price.of(Price.MIN, 0);
        assertThat(max.raw()).isEqualTo(Price.RAW_MAX);
        assertThat(min.raw()).isEqualTo(Price.RAW_MIN);
        assertThatCode(() -> Price.fromRaw(max.raw(), 0)).doesNotThrowAnyException();
        assertThatCode(() -> Price.fromRaw(min.raw(), 0)).doesNotThrowAnyException();
    }

    @Test
    void fromRawRejectsUndefinedAtNonZeroPrecision() {
        assertThatThrownBy(() -> Price.fromRaw(Price.RAW_UNDEF, 3))
                .hasMessage("`precision` must be 0 when `raw` is PRICE_UNDEF");
    }

    @ParameterizedTest
    @ValueSource(longs = {Price.RAW_MIN - 1, Price.RAW_MAX + 1})
    void fromRawRejectsOutOfRangeValues(long raw) {
        assertThatThrownBy(() -> Price.fromRaw(raw, 0)).hasMessage("raw value " + raw
                + " outside valid range [" + Price.RAW_MIN + ", " + Price.RAW_MAX + "]");
    }

    @ParameterizedTest
    @CsvSource({"100000000000, 2", "9223372036000000000, 9", "9223372036854775807, 0",
        "-9223372036854775808, 9"})
    void fromRaw(long raw, int precision) {
        Price price = Price.fromRaw(raw, precision);
        assertThat(price.raw()).isEqualTo(raw);
        assertThat(price.precision()).isEqualTo((byte) precision);
    }

    @ParameterizedTest
    @CsvSource({"1, 0", "-1, 0", "11, 8", "-11, 8"})
    void fromRawRejectsSpuriousDigits(long raw, int precision) {
        long scale = FixedPoint.pow10(9 - precision);
        assertThatThrownBy(() -> Price.fromRaw(raw, precision)).hasMessage(
                "Invalid fixed-point raw value " + raw + " for precision " + precision
                        + ": remainder " + raw % scale + " when divided by scale " + scale
                        + ". Raw value should be a multiple of " + scale + ". This indicates data"
                        + " corruption or incorrect precision/scaling upstream");
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0, 9", "10, 8", "-10, 8", "1, 9", "-1, 9", "9223372036854775807, 0",
        "-9223372036854775808, 2"})
    void fromRawPreservesAlignedValues(long raw, int precision) {
        Price price = Price.fromRaw(raw, precision);
        assertThat(price.raw()).isEqualTo(raw);
        assertThat(price.precision()).isEqualTo((byte) precision);
    }

    @ParameterizedTest
    @CsvSource({"-1, true", "0, false", "1, false"})
    void isNegativeForRawUnits(long raw, boolean negative) {
        assertThat(Price.fromRaw(raw, 9).isNegative()).isEqualTo(negative);
    }

    @Test
    void namedConstructors() {
        assertThat(Price.zero(3).isZero()).isTrue();
        assertThat(Price.zero(3).precision()).isEqualTo((byte) 3);
        assertThat(Price.max(4).raw()).isEqualTo(Price.RAW_MAX);
        assertThat(Price.min(4).raw()).isEqualTo(Price.RAW_MIN);
        assertThat(Price.zero(5)).hasToString("0.00000");
        assertThat(Price.UNDEF.isUndefined()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"-9223372036854775808, true", "9223372036854775807, false",
        "-1000000000, false", "0, false", "1000000000, false"})
    void isError(long raw, boolean expected) {
        assertThat(Price.fromRaw(raw, 0).isError()).isEqualTo(expected);
    }

    @Test
    void checkPositive() {
        assertThatCode(() -> Price.checkPositive(Price.of(1.0, 2), "price"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Price.checkPositive(Price.zero(2), "price"))
                .hasMessage("invalid `Price` for 'price' not positive, was 0.00");
        assertThatThrownBy(() -> Price.checkPositive(Price.UNDEF, "price"))
                .hasMessage("invalid `Price` for 'price', was PRICE_UNDEF");
        assertThatThrownBy(() -> Price.checkPositive(Price.of(-1.0, 1), "price"))
                .hasMessage("invalid `Price` for 'price' not positive, was -1.0");
    }

    // ---------------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------------

    @Test
    void stringParsing() {
        Price price = Price.parse("123.456");
        assertThat(price.precision()).isEqualTo((byte) 3);
        assertThat(price.raw()).isEqualTo(123_456_000_000L);
        assertThat(Price.parse("-123.45").raw()).isEqualTo(-123_450_000_000L);
    }

    @ParameterizedTest
    @ValueSource(longs = {Price.RAW_MIN, Price.RAW_MAX})
    void parsingRawLimits(long raw) {
        Price decoded = Price.parse(Price.fromRaw(raw, 9).toString());
        assertThat(decoded.raw()).isEqualTo(raw);
        assertThat(decoded.precision()).isEqualTo((byte) 9);
    }

    @Test
    void parsingErrors() {
        assertThatThrownBy(() -> Price.parse("invalid"))
                .hasMessage("Error parsing `input` string 'invalid' as Decimal: Invalid decimal value"
                        + " 'invalid'");
        assertThatThrownBy(() -> Price.parse("1e400"))
                .hasMessageStartingWith("Error parsing `input` string '1e400' as Decimal: ");
        assertThatThrownBy(() -> Price.parse("9223372037"))
                .hasMessage("Raw value 9223372037000000000 exceeds PriceRaw range for Price");
        assertThatThrownBy(() -> Price.parse("1.0000000001"))
                .hasMessage("`precision` exceeded maximum `FIXED_PRECISION` (9), was 10");
    }

    @ParameterizedTest
    @CsvSource({"1e7, 0, 10000000000000000", "1.5e3, 0, 1500000000000", "1.234e-2, 5, 12340000",
        "5E-3, 3, 5000000"})
    void parsingScientificNotation(String input, int precision, long raw) {
        Price price = Price.parse(input);
        assertThat(price.precision()).isEqualTo((byte) precision);
        assertThat(price.raw()).isEqualTo(raw);
    }

    @ParameterizedTest
    @CsvSource({"1_234.56, 2, 1234560000000", "1000000, 0, 1000000000000000",
        "99_999.999_99, 5, 99999999990000"})
    void parsingWithUnderscores(String input, int precision, long raw) {
        Price price = Price.parse(input);
        assertThat(price.precision()).isEqualTo((byte) precision);
        assertThat(price.raw()).isEqualTo(raw);
    }

    @ParameterizedTest
    @CsvSource({"1.00, 2", "1.0, 1", "1.000, 3", "100.00, 2", "0.10, 2", "0.100, 3"})
    void parsingPreservesTrailingZeros(String input, int precision) {
        assertThat(Price.parse(input).precision()).isEqualTo((byte) precision);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-+1.00", "+-1.00", "--1.00", "++1.00", "-+0.00", "", " 1"})
    void parsingRejectsInvalidSyntax(String input) {
        assertThatThrownBy(() -> Price.parse(input)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------------------------------------
    // From Decimal
    // ---------------------------------------------------------------------------------------------

    @Test
    void fromDecimalDpPreservesAndRounds() {
        Price price = Price.fromDecimalDp(Decimal.parse("123.456789"), 6);
        assertThat(price.precision()).isEqualTo((byte) 6);
        assertThat(price.raw()).isEqualTo(123_456_789_000L);
        // Half to even.
        assertThat(Price.fromDecimalDp(Decimal.parse("1.005"), 2).raw()).isEqualTo(SCALAR);
        assertThat(Price.fromDecimalDp(Decimal.parse("1.015"), 2).raw()).isEqualTo(1_020_000_000L);
    }

    @Test
    void fromDecimalInfersPrecision() {
        assertThat(Price.fromDecimal(Decimal.parse("123.456")).precision()).isEqualTo((byte) 3);
        assertThat(Price.fromDecimal(Decimal.of(100)).precision()).isEqualTo((byte) 0);
        assertThat(Price.fromDecimal(Decimal.parse("1.23456789")).precision()).isEqualTo((byte) 8);
        // Trailing zeros count towards the scale until normalised.
        Decimal withZeros = Decimal.parse("1.230");
        assertThat(Price.fromDecimal(withZeros).precision()).isEqualTo((byte) 3);
        assertThat(Price.fromDecimal(withZeros.normalize()).precision()).isEqualTo((byte) 2);
        Price negative = Price.fromDecimal(Decimal.parse("-123.45"));
        assertThat(negative.precision()).isEqualTo((byte) 2);
        assertThat(negative.raw()).isEqualTo(-123_450_000_000L);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 0", "5, 0", "10, 1", "14, 1", "15, 2", "16, 2", "25, 2", "35, 4",
        "-1, 0", "-5, 0", "-14, -1", "-15, -2", "-16, -2", "-25, -2", "-35, -4"})
    void fromDecimalRoundsExcessPrecision(long mantissa, long expectedRaw) {
        for (int excess : new int[] {1, 10}) {
            Decimal decimal = Decimal.of(mantissa * FixedPoint.pow10(excess - 1), 9 + excess);
            Price price = Price.fromDecimal(decimal);
            assertThat(price.raw()).isEqualTo(expectedRaw);
            assertThat(price.precision()).isEqualTo((byte) 9);
        }
    }

    @Test
    void fromDecimalRoundingCarriesIntoInteger() {
        Price price = Price.fromDecimal(Decimal.of(FixedPoint.pow10(10) - 5, 10));
        assertThat(price.raw()).isEqualTo(SCALAR);
        assertThat(price.precision()).isEqualTo((byte) 9);
    }

    @Test
    void fromDecimalRejectsOverflow() {
        assertThatThrownBy(() -> Price.fromDecimal(Decimal.MAX)).hasMessage(
                "Decimal value exceeds PriceRaw range [" + Price.RAW_MIN + ", " + Price.RAW_MAX + "]");
        assertThatThrownBy(() -> Price.fromDecimalDp(Decimal.parse("99999999999999999999.99"), 2))
                .hasMessageContaining("PriceRaw range");
    }

    @Test
    void fromDecimalDpRejectsRawBetweenPriceAndRawBounds() {
        Decimal atMax = Decimal.of(9_223_372_036L);
        long expectedRaw = Price.RAW_MAX + 5 * FixedPoint.pow10(8);
        assertThatThrownBy(() -> Price.fromDecimalDp(atMax.add(Decimal.parse("0.5")), 1))
                .hasMessage("Raw value " + expectedRaw + " outside valid range [" + Price.RAW_MIN
                        + ", " + Price.RAW_MAX + "] for Price");
        assertThat(Price.fromDecimalDp(atMax, 1).raw()).isEqualTo(Price.RAW_MAX);
    }

    @Test
    void fromMantissaExponent() {
        assertThat(Price.fromMantissaExponent(12345, -2, 2)).isEqualTo(Price.parse("123.45"));
        assertThat(Price.fromMantissaExponent(12345, -3, 2).raw()).isEqualTo(12_340_000_000L);
        assertThat(Price.fromMantissaExponent(5, 2, 0).raw()).isEqualTo(500 * SCALAR);
        assertThatThrownBy(() -> Price.fromMantissaExponent(1, 200, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------------------------------------
    // Formatting and conversion
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"1234.5678, 4, Price(1234.5678), 1234.5678, 1_234.5678",
        "123.456789012345, 8, Price(123.45678901), 123.45678901, 123.45678901",
        "-1234567.5, 1, Price(-1234567.5), -1234567.5, -1_234_567.5"})
    void formatting(double value, int precision, String debug, String display, String formatted) {
        Price price = Price.of(value, precision);
        assertThat(price.toDebugString()).isEqualTo(debug);
        assertThat(price).hasToString(display);
        assertThat(price.toFormattedString()).isEqualTo(formatted);
    }

    @Test
    void decimalConversions() {
        assertThat(Price.of(123.456, 3).asDecimal()).hasToString("123.456");
        assertThat(Price.of(0.000001, 6).asDecimal()).hasToString("0.000001");
        assertThat(Price.of(1.5, 2).asDouble()).isEqualTo(1.5);
        assertThat(Price.of(0.0, 2).asDouble()).isEqualTo(0.0);
    }

    @ParameterizedTest
    @CsvSource({"1.50, 1", "1.00, 2", "0.125, 3", "0.000000001, 9", "100, 0", "-0.10, 1"})
    void minIncrementPrecision(String value, int expected) {
        assertThat(Price.parse(value).minIncrementPrecision()).isEqualTo(expected);
    }

    @Test
    void sentinelsFormatAtPrecisionZero() {
        // Upstream prints sentinels like any raw value: raw_at_precision, then the precision.
        assertThat(Price.UNDEF).hasToString("9223372036");
        assertThat(Price.fromRaw(Price.RAW_ERROR, 0)).hasToString("-9223372036");
        assertThat(Price.fromRaw(Price.RAW_ERROR, 9)).hasToString("-9223372036.854775808");
        assertThat(Price.fromRaw(Price.RAW_ERROR, 0).minIncrementPrecision()).isZero();
        assertThat(Price.fromRaw(Price.RAW_ERROR, 9).minIncrementPrecision()).isEqualTo(9);
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    @Test
    void basicArithmetic() {
        Price p1 = Price.parse("10.5");
        Price p2 = Price.parse("5.25");
        assertThat(p1.add(p2)).isEqualTo(Price.parse("15.75"));
        assertThat(p1.subtract(p2)).isEqualTo(Price.parse("5.25"));
        assertThat(p1.negate()).isEqualTo(Price.parse("-10.5"));
        assertThat(p1.add(p2).precision()).isEqualTo((byte) 2);
        assertThat(p1.subtract(p2).precision()).isEqualTo((byte) 2);
    }

    @ParameterizedTest
    @ValueSource(longs = {Price.RAW_ERROR, Price.RAW_UNDEF})
    void negatePreservesSentinels(long raw) {
        Price price = Price.fromRaw(raw, 0);
        assertThat(price.negate()).isEqualTo(price);
    }

    @Test
    void checkedArithmetic() {
        Price a = Price.of(11.0, 2);
        Price b = Price.of(4.0, 2);
        assertThat(a.checkedAdd(b)).isEqualTo(Price.of(15.0, 2));
        assertThat(a.checkedAdd(Price.of(-4.0, 2))).isEqualTo(Price.of(7.0, 2));
        assertThat(a.checkedSubtract(b)).isEqualTo(Price.of(7.0, 2));
        assertThat(b.checkedSubtract(a)).isEqualTo(Price.of(-7.0, 2));
        Price sum = Price.parse("10.5").checkedAdd(Price.parse("5.25"));
        assertThat(sum).isNotNull();
        assertThat(sum.precision()).isEqualTo((byte) 2);
    }

    @Test
    void checkedArithmeticRespectsBounds() {
        Price one = Price.of(1.0, 0);
        assertThat(Price.max(0).checkedAdd(one)).isNull();
        assertThat(Price.min(0).checkedSubtract(one)).isNull();
        assertThat(Price.max(0).checkedAdd(Price.max(0))).isNull();
        assertThat(Price.min(0).checkedSubtract(Price.max(0))).isNull();
        Price belowMax = Price.fromRaw(Price.RAW_MAX - SCALAR, 0);
        assertThat(belowMax.checkedAdd(one)).isEqualTo(Price.max(0));
        Price aboveMin = Price.fromRaw(Price.RAW_MIN + SCALAR, 0);
        assertThat(aboveMin.checkedSubtract(one)).isEqualTo(Price.min(0));
    }

    @Test
    void checkedArithmeticRejectsSentinels() {
        Price one = Price.of(1.0, 0);
        Price error = Price.fromRaw(Price.RAW_ERROR, 0);
        assertThat(Price.UNDEF.checkedAdd(one)).isNull();
        assertThat(one.checkedAdd(Price.UNDEF)).isNull();
        assertThat(Price.UNDEF.checkedSubtract(Price.of(-1.0, 0))).isNull();
        assertThat(Price.UNDEF.checkedSubtract(Price.max(0))).isNull();
        assertThat(error.checkedAdd(one)).isNull();
        assertThat(one.checkedAdd(error)).isNull();
        assertThat(error.checkedSubtract(one)).isNull();
        assertThat(one.checkedSubtract(error)).isNull();
    }

    @Test
    void arithmeticAllowsRawIntermediates() {
        Price unit = Price.fromRaw(1, 9);
        Price max = Price.max(9);
        Price min = Price.min(9);
        Price aboveMax = max.add(unit);
        Price belowMin = min.subtract(unit);
        assertThat(aboveMax.raw()).isEqualTo(Price.RAW_MAX + 1);
        assertThat(belowMin.raw()).isEqualTo(Price.RAW_MIN - 1);
        assertThat(aboveMax.subtract(unit)).isEqualTo(max);
        assertThat(belowMin.add(unit)).isEqualTo(min);
    }

    @Test
    void rawOverflowThrows() {
        Price unit = Price.fromRaw(1, 9);
        assertThatThrownBy(() -> Price.UNDEF.add(unit))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("Overflow occurred when adding `Price`");
        assertThatThrownBy(() -> Price.fromRaw(Price.RAW_ERROR, 0).subtract(unit))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("Underflow occurred when subtracting `Price`");
    }

    // ---------------------------------------------------------------------------------------------
    // Equality and ordering
    // ---------------------------------------------------------------------------------------------

    @Test
    void equalityAndOrderingUseRawOnly() {
        Price p1 = Price.of(1.1, 1);
        Price p2 = Price.of(1.11, 2);
        Price p3 = Price.of(1.10, 2);
        assertThat(p1).isLessThan(p2);
        assertThat(p2).isGreaterThan(p1);
        assertThat(p1).isEqualByComparingTo(p3);
        assertThat(p1).isEqualTo(p3);
        assertThat(p1.hashCode()).isEqualTo(p3.hashCode());
        assertThat(Price.parse("0.9")).isLessThan(Price.parse("1.0"));
        assertThat(Price.parse("1.0")).isEqualTo(Price.parse("1.00"));
        assertThat(Price.fromRaw(Price.RAW_ERROR, 0)).isLessThan(Price.min(9));
    }

    // ---------------------------------------------------------------------------------------------
    // Properties
    // ---------------------------------------------------------------------------------------------

    @Provide
    Arbitrary<Price> prices() {
        return Arbitraries.integers().between(0, 9).flatMap(precision -> {
            long step = FixedPoint.pow10(9 - precision);
            return Arbitraries.longs().between(Price.RAW_MIN / step, Price.RAW_MAX / step)
                    .map(units -> Price.fromRaw(units * step, precision));
        });
    }

    @Provide
    Arbitrary<Price[]> pricePairs() {
        return Combinators.combine(prices(), prices()).as((a, b) -> new Price[] {a, b});
    }

    @Property
    void parseFormatRoundTrip(@ForAll("prices") Price price) {
        Price parsed = Price.parse(price.toString());
        assertThat(parsed.raw()).isEqualTo(price.raw());
        assertThat(parsed.precision()).isEqualTo(price.precision());
        assertThat(Price.parse(price.toFormattedString())).isEqualTo(price);
    }

    @Property
    void formatAgreesWithBigDecimal(@ForAll("prices") Price price) {
        String expected = BigDecimal.valueOf(price.raw(), 9).setScale(price.precision())
                .toPlainString();
        assertThat(price).hasToString(expected);
        assertThat(price.asDecimal()).hasToString(expected);
    }

    @Property
    void addThenSubtractIsIdentity(@ForAll("pricePairs") Price[] pair) {
        Price a = pair[0];
        Price b = pair[1];
        // Both are within ±RAW_MAX, so the exact sum fits in 64 bits only as a BigInteger.
        java.math.BigInteger exactSum = java.math.BigInteger.valueOf(a.raw())
                .add(java.math.BigInteger.valueOf(b.raw()));
        if (exactSum.bitLength() < 64) {
            assertThat(a.add(b).subtract(b).raw()).isEqualTo(a.raw());
        } else {
            assertThatThrownBy(() -> a.add(b)).isInstanceOf(ArithmeticException.class);
        }
        Price sum = a.checkedAdd(b);
        long exact = exactSum.bitLength() < 64 ? exactSum.longValue() : Long.MAX_VALUE;
        if (exact >= Price.RAW_MIN && exact <= Price.RAW_MAX) {
            assertThat(sum).isNotNull();
            assertThat(sum.raw()).isEqualTo(exact);
        } else {
            assertThat(sum).isNull();
        }
    }

    @Property
    void orderingAgreesWithDecimal(@ForAll("pricePairs") Price[] pair) {
        assertThat(Integer.signum(pair[0].compareTo(pair[1])))
                .isEqualTo(Integer.signum(pair[0].asDecimal().compareTo(pair[1].asDecimal())));
    }

    @Property
    void fromDecimalRoundTrip(@ForAll("prices") Price price) {
        assertThat(Price.fromDecimalDp(price.asDecimal(), price.precision())).isEqualTo(price);
        assertThat(Price.fromDecimal(price.asDecimal()).precision()).isEqualTo(price.precision());
    }
}
