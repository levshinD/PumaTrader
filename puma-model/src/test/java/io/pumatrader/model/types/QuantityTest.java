// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/quantity.rs @ 3bc9d273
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
import java.math.BigInteger;
import java.util.List;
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

/**
 * Upstream's tests for the {@code u64} range and for 18 decimals ({@code high-precision}) are
 * scaled to this type's range and nine decimals; each such case says so.
 */
class QuantityTest {

    private static final long SCALAR = FixedPoint.FIXED_SCALAR;

    // ---------------------------------------------------------------------------------------------
    // Construction
    // ---------------------------------------------------------------------------------------------

    @Test
    void maxQuantityRoundTripsThroughRaw() {
        Quantity quantity = Quantity.of(Quantity.MAX, 0);
        assertThat(quantity.raw()).isEqualTo(Quantity.RAW_MAX);
        assertThatCode(() -> Quantity.fromRaw(quantity.raw(), 0)).doesNotThrowAnyException();
        assertThat(quantity.checkedAdd(Quantity.zero(0))).isNotNull();
    }

    @Test
    void checkPositive() {
        assertThatCode(() -> Quantity.checkPositive(Quantity.of(10.0, 0), "qty"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Quantity.checkPositive(Quantity.of(0.0, 0), "qty"))
                .hasMessage("invalid `Quantity` for 'qty' not positive, was 0");
    }

    @Test
    void invalidPrecisionIsRejectedEverywhere() {
        String message = "`precision` exceeded maximum `FIXED_PRECISION` (9), was 17";
        assertThatThrownBy(() -> Quantity.of(1.0, 17)).hasMessage(message);
        assertThatThrownBy(() -> Quantity.fromRaw(1, 10))
                .hasMessage("`precision` exceeded maximum `FIXED_PRECISION` (9), was 10");
        assertThatThrownBy(() -> Quantity.zero(10))
                .hasMessage("`precision` exceeded maximum `FIXED_PRECISION` (9), was 10");
    }

    @Test
    void negativeRawIsRejectedEvenThroughTheCanonicalConstructor() {
        assertThatThrownBy(() -> new Quantity(-1, (byte) 9))
                .hasMessage("Quantity raw value must be non-negative, was -1");
        assertThatThrownBy(() -> Quantity.fromRaw(-1, 9)).hasMessage("raw value -1 is negative");
    }

    @Test
    void newFromDouble() {
        Quantity quantity = Quantity.of(0.00812, 8);
        assertThat(quantity.raw()).isEqualTo(Quantity.parse("0.00812").raw());
        assertThat(quantity.precision()).isEqualTo((byte) 8);
        assertThat(quantity).isEqualTo(Quantity.parse("0.00812000"));
        assertThat(quantity.asDecimal()).hasToString("0.00812000");
        assertThat(quantity).hasToString("0.00812000");
        assertThat(quantity.nonZero()).isTrue();
        assertThat(quantity.isPositive()).isTrue();
        assertThat(Quantity.of(1.0, 2)).hasToString("1.00");
        assertThat(Quantity.of(-0.0, 2).raw()).isZero();
    }

    @Test
    void outOfRangeDoublesAreRejected() {
        assertThatThrownBy(() -> Quantity.of(-1.0, 9))
                .hasMessage("invalid f64 for 'value' not in range [0, 9223372036], was -1");
        assertThatThrownBy(() -> Quantity.of(Quantity.MAX + 1.0, 9))
                .hasMessage("invalid f64 for 'value' not in range [0, 9223372036], was 9223372037");
        assertThatCode(() -> Quantity.of(Quantity.MAX, 0)).doesNotThrowAnyException();
    }

    @Test
    void extremes() {
        Quantity smallest = Quantity.of(0.000000001, 9);
        assertThat(smallest.raw()).isEqualTo(1);
        assertThat(smallest).hasToString("0.000000001");
        assertThat(smallest.asDecimal()).hasToString("0.000000001");
        Quantity zero = Quantity.of(Quantity.MIN, 9);
        assertThat(zero.raw()).isZero();
        assertThat(zero).hasToString("0.000000000");
    }

    @Test
    void fromRawRules() {
        assertThatThrownBy(() -> Quantity.fromRaw(Quantity.RAW_UNDEF, 3))
                .hasMessage("`precision` must be 0 when `raw` is QUANTITY_UNDEF");
        assertThat(Quantity.fromRaw(Quantity.RAW_UNDEF, 0).raw()).isEqualTo(Quantity.RAW_UNDEF);
        assertThatThrownBy(() -> Quantity.fromRaw(Quantity.RAW_MAX + 1, 0)).hasMessage(
                "raw value " + (Quantity.RAW_MAX + 1) + " exceeds QUANTITY_RAW_MAX=" + Quantity.RAW_MAX);
    }

    @ParameterizedTest
    @CsvSource({"1, 0", "11, 8"})
    void fromRawRejectsSpuriousDigits(long raw, int precision) {
        assertThatThrownBy(() -> Quantity.fromRaw(raw, precision))
                .hasMessageStartingWith("Invalid fixed-point raw value " + raw);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0, 9", "10, 8", "1, 9", "9223372036854775807, 0", "2500, 9",
        "9223372036000000000, 9"})
    void fromRawPreservesAlignedValues(long raw, int precision) {
        Quantity quantity = Quantity.fromRaw(raw, precision);
        assertThat(quantity.raw()).isEqualTo(raw);
        assertThat(quantity.precision()).isEqualTo((byte) precision);
    }

    @ParameterizedTest
    @CsvSource({"0, false", "1000000000, true", "9223372036854775807, true"})
    void nonZero(long raw, boolean expected) {
        assertThat(Quantity.fromRaw(raw, 0).nonZero()).isEqualTo(expected);
    }

    @Test
    void zero() {
        Quantity quantity = Quantity.zero(8);
        assertThat(quantity.raw()).isZero();
        assertThat(quantity.precision()).isEqualTo((byte) 8);
        assertThat(quantity.isZero()).isTrue();
        assertThat(quantity.isPositive()).isFalse();
        assertThat(quantity).isEqualTo(Quantity.parse("0.00000000"));
        assertThat(quantity).hasToString("0.00000000");
    }

    @Test
    void fromLong() {
        for (long value : new long[] {0, 1, 42, 9_223_372_036L}) {
            Quantity quantity = Quantity.of(value);
            assertThat(quantity.raw()).isEqualTo(value * SCALAR);
            assertThat(quantity.precision()).isZero();
        }
        assertThatThrownBy(() -> Quantity.of(-1L)).hasMessage(
                "Cannot create Quantity from negative i64: -1. Use u64 or check value is non-negative.");
        // Upstream's u64 overflow case, at this type's maximum.
        assertThatThrownBy(() -> Quantity.of(9_223_372_037L))
                .hasMessageContaining("exceeds QuantityRaw range");
    }

    // ---------------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"0, 0", "1.1, 1", "1.123456789, 9"})
    void parsing(String input, int precision) {
        Quantity quantity = Quantity.parse(input);
        assertThat(quantity.precision()).isEqualTo((byte) precision);
        assertThat(quantity.asDecimal()).isEqualTo(Decimal.parse(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "12.34.56", "", "-1", "-0.001"})
    void parsingErrors(String input) {
        assertThatThrownBy(() -> Quantity.parse(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parsingNegativeReportsUpstreamMessage() {
        assertThatThrownBy(() -> Quantity.parse("-0.001"))
                .hasMessage("Decimal value '-0.001' is negative, Quantity must be non-negative");
        assertThat(Quantity.parse("-0.00").raw()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"1e7, 0, 10000000000000000", "2.5e3, 0, 2500000000000", "1.234e-2, 5, 12340000",
        "5E-3, 3, 5000000", "1.0e6, 0, 1000000000000000"})
    void parsingScientificNotation(String input, int precision, long raw) {
        Quantity quantity = Quantity.parse(input);
        assertThat(quantity.precision()).isEqualTo((byte) precision);
        assertThat(quantity.raw()).isEqualTo(raw);
    }

    @ParameterizedTest
    @CsvSource({"1_234.56, 2, 1234560000000", "1000000, 0, 1000000000000000",
        "99_999.999_99, 5, 99999999990000"})
    void parsingWithUnderscores(String input, int precision, long raw) {
        Quantity quantity = Quantity.parse(input);
        assertThat(quantity.precision()).isEqualTo((byte) precision);
        assertThat(quantity.raw()).isEqualTo(raw);
    }

    @ParameterizedTest
    @CsvSource({"1.00, 2", "1.0, 1", "1.000, 3", "100.00, 2", "0.10, 2", "0.100, 3"})
    void parsingPreservesTrailingZeros(String input, int precision) {
        assertThat(Quantity.parse(input).precision()).isEqualTo((byte) precision);
    }

    // ---------------------------------------------------------------------------------------------
    // From Decimal
    // ---------------------------------------------------------------------------------------------

    @Test
    void fromDecimalDp() {
        Quantity quantity = Quantity.fromDecimalDp(Decimal.parse("123.456789"), 6);
        assertThat(quantity.precision()).isEqualTo((byte) 6);
        assertThat(quantity.raw()).isEqualTo(123_456_789_000L);
        assertThat(Quantity.fromDecimalDp(Decimal.parse("1.005"), 2).raw()).isEqualTo(SCALAR);
        assertThat(Quantity.fromDecimalDp(Decimal.parse("1.015"), 2).raw())
                .isEqualTo(1_020_000_000L);
    }

    @Test
    void fromDecimalInfersPrecision() {
        assertThat(Quantity.fromDecimal(Decimal.parse("123.456")).precision()).isEqualTo((byte) 3);
        assertThat(Quantity.fromDecimal(Decimal.of(100)).precision()).isEqualTo((byte) 0);
        assertThat(Quantity.fromDecimal(Decimal.parse("1.23456789")).precision())
                .isEqualTo((byte) 8);
        Decimal withZeros = Decimal.parse("5.670");
        assertThat(Quantity.fromDecimal(withZeros).precision()).isEqualTo((byte) 3);
        assertThat(Quantity.fromDecimal(withZeros.normalize()).precision()).isEqualTo((byte) 2);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 0", "5, 0", "10, 1", "14, 1", "15, 2", "16, 2", "25, 2", "35, 4"})
    void fromDecimalRoundsExcessPrecision(long mantissa, long expectedRaw) {
        for (int excess : new int[] {1, 10}) {
            Decimal decimal = Decimal.of(mantissa * FixedPoint.pow10(excess - 1), 9 + excess);
            Quantity quantity = Quantity.fromDecimal(decimal);
            assertThat(quantity.raw()).isEqualTo(expectedRaw);
            assertThat(quantity.precision()).isEqualTo((byte) 9);
        }
    }

    @Test
    void fromDecimalRoundingCarriesIntoInteger() {
        Quantity quantity = Quantity.fromDecimal(Decimal.of(FixedPoint.pow10(10) - 5, 10));
        assertThat(quantity.raw()).isEqualTo(SCALAR);
        assertThat(quantity.precision()).isEqualTo((byte) 9);
    }

    @Test
    void fromDecimalRejectsNegatives() {
        Decimal tiny = Decimal.of(-1, 10);
        assertThatThrownBy(() -> Quantity.fromDecimal(tiny)).hasMessage(
                "Decimal value '" + tiny + "' is negative, Quantity must be non-negative");
        assertThatThrownBy(() -> Quantity.fromDecimal(Decimal.parse("-123.45")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Quantity.fromDecimalDp(Decimal.parse("-1.5"), 2))
                .hasMessage("Decimal value '-1.5' is negative, Quantity must be non-negative");
    }

    @Test
    void fromDecimalRejectsOverflow() {
        String message = "Decimal value exceeds QuantityRaw range [0, " + Quantity.RAW_MAX + "]";
        assertThatThrownBy(() -> Quantity.fromDecimal(Decimal.MAX)).hasMessage(message);
        assertThatThrownBy(() -> Quantity.fromDecimalDp(Decimal.of(20_000_000_000L), 0))
                .hasMessage(message);
        // Fits a long but not the quantity range (upstream's high-precision case, scaled).
        Decimal aboveMax = Decimal.parse("9223372036.5");
        assertThatThrownBy(() -> Quantity.fromDecimalDp(aboveMax, 1)).hasMessage("Raw value "
                + 9_223_372_036_500_000_000L + " exceeds QUANTITY_RAW_MAX=" + Quantity.RAW_MAX
                + " for Quantity");
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    @Test
    void mixedPrecisionArithmetic() {
        Quantity sum = Quantity.of(1.0, 1).add(Quantity.of(1.0, 2));
        assertThat(sum.precision()).isEqualTo((byte) 2);
        assertThat(sum.asDouble()).isEqualTo(2.0);
        Quantity difference = Quantity.of(2.0, 1).subtract(Quantity.of(1.0, 2));
        assertThat(difference.precision()).isEqualTo((byte) 2);
        assertThat(difference.asDouble()).isEqualTo(1.0);
        Quantity product = Quantity.of(2.0, 1).multiply(Quantity.of(3.0, 2));
        assertThat(product.precision()).isEqualTo((byte) 2);
        assertThat(product.asDouble()).isEqualTo(6.0);
        assertThat(Quantity.of(1.0, 0).add(Quantity.of(2.0, 0)).raw())
                .isEqualTo(Quantity.of(3.0, 0).raw());
        assertThat(Quantity.of(3.0, 0).subtract(Quantity.of(2.0, 0)).raw())
                .isEqualTo(Quantity.of(1.0, 0).raw());
        assertThat(Quantity.of(2.0, 1).multiply(Quantity.of(2.0, 1)).raw())
                .isEqualTo(Quantity.of(4.0, 0).raw());
    }

    @Test
    void subtractRejectsNegativeResults() {
        assertThatThrownBy(() -> Quantity.of(1.0, 0).subtract(Quantity.of(2.0, 0)))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("Underflow occurred when subtracting `Quantity`");
    }

    @Test
    void sum() {
        assertThat(Quantity.sum(List.of(Quantity.of(1.25, 2), Quantity.of(2.75, 2))).asDecimal())
                .hasToString("4.00");
        Quantity mixed = Quantity.sum(
                List.of(Quantity.of(1.2, 1), Quantity.of(3.45, 2), Quantity.of(0.006, 3)));
        assertThat(mixed.asDecimal()).hasToString("4.656");
        assertThat(mixed.precision()).isEqualTo((byte) 3);
        Quantity empty = Quantity.sum(List.of());
        assertThat(empty.asDecimal()).hasToString("0");
        assertThat(empty.precision()).isZero();
    }

    @Test
    void multiplyRetainsPrecisionAndFinerRawDigits() {
        Quantity result = Quantity.parse("1.5").multiply(Quantity.parse("1.5"));
        long raw = Quantity.parse("2.25").raw();
        assertThat(result.raw()).isEqualTo(raw);
        assertThat(result.precision()).isEqualTo((byte) 1);
        assertThat(result.asDecimal()).hasToString("2.2");
        assertThat(result).hasToString("2.2");
        Quantity reconstructed = Quantity.fromRaw(raw, 2);
        assertThat(reconstructed.asDecimal()).hasToString("2.25");
        assertThatThrownBy(() -> Quantity.fromRaw(result.raw(), result.precision()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void multiplyAvoidsIntermediateOverflow() {
        // Upstream uses 9e9 × (2 + 1e-9) on its u64 range; this is the same shape at half size.
        long lhsRaw = 4_000_000_000L * SCALAR;
        long rhsRaw = 2 * SCALAR + 1;
        Quantity result = Quantity.fromRaw(lhsRaw, 9).multiply(Quantity.fromRaw(rhsRaw, 9));
        assertThatThrownBy(() -> Math.multiplyExact(lhsRaw, rhsRaw))
                .isInstanceOf(ArithmeticException.class);
        assertThat(result.raw()).isEqualTo(8_000_000_004L * SCALAR);
        assertThat(result.precision()).isEqualTo((byte) 9);
    }

    @Test
    void multiplyRejectsResultsAboveMax() {
        assertThatThrownBy(() -> Quantity.fromRaw(Quantity.RAW_MAX, 9).multiply(Quantity.of(2L)))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("Overflow occurred when multiplying `Quantity`");
    }

    @Test
    void arithmeticAllowsRawIntermediates() {
        Quantity unit = Quantity.fromRaw(1, 9);
        Quantity max = Quantity.fromRaw(Quantity.RAW_MAX, 9);
        Quantity aboveMax = max.add(unit).add(unit);
        Quantity remainder = aboveMax.subtract(unit);
        assertThat(aboveMax.raw()).isEqualTo(Quantity.RAW_MAX + 2);
        assertThat(remainder.raw()).isEqualTo(Quantity.RAW_MAX + 1);
        assertThat(remainder.subtract(unit)).isEqualTo(max);
        assertThatThrownBy(() -> Quantity.UNDEF.add(unit))
                .hasMessage("Overflow occurred when adding `Quantity`");
    }

    @Test
    void checkedArithmetic() {
        assertThat(Quantity.of(10.0, 2).checkedAdd(Quantity.of(5.0, 2)))
                .isEqualTo(Quantity.of(15.0, 2));
        assertThat(Quantity.fromRaw(Quantity.RAW_MAX, 0).checkedAdd(Quantity.of(1.0, 0))).isNull();
        assertThat(Quantity.fromRaw(Quantity.RAW_MAX - 1, 9).checkedAdd(Quantity.fromRaw(1, 9)))
                .isEqualTo(Quantity.fromRaw(Quantity.RAW_MAX, 9));
        assertThat(Quantity.of(10.0, 2).checkedSubtract(Quantity.of(3.0, 2)))
                .isEqualTo(Quantity.of(7.0, 2));
        assertThat(Quantity.of(3.0, 2).checkedSubtract(Quantity.of(10.0, 2))).isNull();
        assertThat(Quantity.of(5.0, 2).checkedSubtract(Quantity.of(5.0, 2)))
                .isEqualTo(Quantity.zero(2));
        Quantity one = Quantity.of(1.0, 0);
        assertThat(Quantity.UNDEF.checkedAdd(one)).isNull();
        assertThat(one.checkedAdd(Quantity.UNDEF)).isNull();
        assertThat(Quantity.UNDEF.checkedSubtract(one)).isNull();
        assertThat(one.checkedSubtract(Quantity.UNDEF)).isNull();
        Quantity sum = Quantity.of(10.5, 1).checkedAdd(Quantity.of(2.25, 2));
        Quantity difference = Quantity.of(10.5, 1).checkedSubtract(Quantity.of(2.25, 2));
        assertThat(sum).isNotNull();
        assertThat(difference).isNotNull();
        assertThat(sum.precision()).isEqualTo((byte) 2);
        assertThat(sum.asDouble()).isEqualTo(12.75);
        assertThat(difference.precision()).isEqualTo((byte) 2);
        assertThat(difference.asDouble()).isEqualTo(8.25);
    }

    @Test
    void saturatingArithmetic() {
        Quantity q100 = Quantity.of(100.0, 2);
        assertThat(q100.saturatingSubtract(Quantity.of(50.0, 2))).isEqualTo(Quantity.of(50.0, 2));
        Quantity clamped = q100.saturatingSubtract(Quantity.of(150.0, 2));
        assertThat(clamped).isEqualTo(Quantity.zero(2));
        assertThat(clamped.raw()).isZero();
        long scale = FixedPoint.pow10(6);
        assertThat(Quantity.fromRaw(79 * scale, 3).saturatingSubtract(Quantity.fromRaw(80 * scale, 3)))
                .isEqualTo(Quantity.zero(3));
        assertThat(Quantity.fromRaw(Quantity.RAW_MAX, 0).saturatingAdd(Quantity.of(1.0, 0)).raw())
                .isEqualTo(Quantity.RAW_MAX);
        assertThat(Quantity.UNDEF.saturatingAdd(Quantity.UNDEF).raw()).isEqualTo(Quantity.RAW_MAX);
    }

    @Test
    void checkedRescaleAtNativePrecision() {
        Quantity quantity = Quantity.parse("1.25");
        Quantity rescaled = quantity.checkedRescale(4);
        assertThat(rescaled).isNotNull();
        assertThat(rescaled.raw()).isEqualTo(quantity.raw());
        assertThat(rescaled.precision()).isEqualTo((byte) 4);
        assertThat(rescaled.asDecimal()).hasToString("1.2500");
        assertThat(quantity.checkedRescale(0)).isNull();
        assertThat(Quantity.UNDEF.checkedRescale(0)).isNull();
        assertThat(quantity.checkedRescale(255)).isNull();
        assertThat(Quantity.fromRaw(Quantity.RAW_MAX, 0).checkedRescale(10)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"1.25, 9, 1.250000000", "1.250000000, 2, ", "1.250000001, 2, ",
        "1.25000001, 9, 1.250000010", "1.250000001, 8, "})
    void checkedRescaleAtMixedScales(String value, int precision, String expected) {
        Quantity actual = Quantity.parse(value).checkedRescale(precision);
        if (expected == null) {
            assertThat(actual).isNull();
        } else {
            assertThat(actual).isEqualTo(Quantity.parse(expected));
            assertThat(actual.precision()).isEqualTo((byte) precision);
        }
    }

    @ParameterizedTest
    @CsvSource({"0.749, 0.50, 0.50", "0.49, 0.50, 0.00", "1.23456789, 0.000001, 1.234567",
        "0, 0.5, 0.0", "0.59999999, 0.005000, 0.595000", "0.600000, 0.00000001, 0.60000000",
        "0.59999999, 0.000000001, 0.599999990"})
    void checkedFloorToIncrement(String value, String increment, String expected) {
        Quantity step = Quantity.parse(increment);
        Quantity actual = Quantity.parse(value).checkedFloorToIncrement(step);
        assertThat(actual).isEqualTo(Quantity.parse(expected));
        assertThat(actual.precision()).isEqualTo(step.precision());
    }

    @Test
    void checkedFloorNeedsExplicitPrecisionForFinerRawDigits() {
        Quantity product = Quantity.parse("1.5").multiply(Quantity.parse("1.5"));
        Quantity increment = Quantity.parse("0.1");
        assertThat(product.checkedRescale(1)).isNull();
        assertThat(product.checkedFloorToIncrement(increment)).isNull();
        Quantity rescaled = product.checkedRescale(2);
        assertThat(rescaled).isNotNull();
        assertThat(rescaled.raw()).isEqualTo(product.raw());
        Quantity floored = rescaled.checkedFloorToIncrement(increment);
        assertThat(floored).isNotNull();
        assertThat(floored.raw()).isEqualTo(Quantity.parse("2.2").raw());
        assertThat(floored.precision()).isEqualTo((byte) 1);
    }

    @Test
    void checkedFloorRejectsInvalidOperands() {
        Quantity one = Quantity.of(1L);
        assertThat(one.checkedFloorToIncrement(Quantity.of(0L))).isNull();
        assertThat(one.checkedFloorToIncrement(Quantity.UNDEF)).isNull();
        assertThat(Quantity.UNDEF.checkedFloorToIncrement(one)).isNull();
        assertThat(Quantity.fromRaw(Quantity.RAW_MAX, 0)
                .checkedFloorToIncrement(Quantity.parse("0.000000001"))).isNotNull();
    }

    // ---------------------------------------------------------------------------------------------
    // Formatting, equality and ordering
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"44.12, 2, Quantity(44.12), 44.12, 44.12",
        "1234.567, 8, Quantity(1234.56700000), 1234.56700000, 1_234.56700000",
        "1234.5678, 4, Quantity(1234.5678), 1234.5678, 1_234.5678"})
    void formatting(double value, int precision, String debug, String display, String formatted) {
        Quantity quantity = Quantity.of(value, precision);
        assertThat(quantity.toDebugString()).isEqualTo(debug);
        assertThat(quantity).hasToString(display);
        assertThat(quantity.toFormattedString()).isEqualTo(formatted);
        assertThat(Quantity.parse("44.12").toDebugString()).isEqualTo("Quantity(44.12)");
    }

    @Test
    void conversions() {
        assertThat(Quantity.of(2.5, 1).asDouble()).isEqualTo(2.5);
        assertThat(Quantity.of(0.0, 1).asDouble()).isEqualTo(0.0);
        assertThat(Quantity.rawAsDecimal(2_250_000_000L)).hasToString("2.250000000");
        assertThat(Quantity.parse("0.0500").minIncrementPrecision()).isEqualTo(2);
        assertThat(Quantity.parse("1").minIncrementPrecision()).isZero();
    }

    @Test
    void comparisons() {
        assertThat(Quantity.of(1.0, 1)).isEqualTo(Quantity.of(1.0, 2));
        assertThat(Quantity.of(1.1, 1)).isNotEqualTo(Quantity.of(1.0, 1));
        assertThat(Quantity.of(1.0, 1)).isLessThanOrEqualTo(Quantity.of(1.0, 2));
        assertThat(Quantity.of(1.1, 1)).isGreaterThan(Quantity.of(1.0, 1));
        assertThat(Quantity.of(0.9, 1)).isLessThan(Quantity.of(1.0, 1));
        assertThat(Quantity.of(100.0, 1).hashCode()).isEqualTo(Quantity.of(100.0, 1).hashCode());
    }

    // ---------------------------------------------------------------------------------------------
    // Properties
    // ---------------------------------------------------------------------------------------------

    @Provide
    Arbitrary<Quantity> quantities() {
        return Arbitraries.integers().between(0, 9).flatMap(precision -> {
            long step = FixedPoint.pow10(9 - precision);
            return Arbitraries.longs().between(0, Quantity.RAW_MAX / step)
                    .map(units -> Quantity.fromRaw(units * step, precision));
        });
    }

    @Provide
    Arbitrary<Quantity[]> quantityPairs() {
        return Combinators.combine(quantities(), quantities()).as((a, b) -> new Quantity[] {a, b});
    }

    @Property
    void parseFormatRoundTrip(@ForAll("quantities") Quantity quantity) {
        Quantity parsed = Quantity.parse(quantity.toString());
        assertThat(parsed.raw()).isEqualTo(quantity.raw());
        assertThat(parsed.precision()).isEqualTo(quantity.precision());
        assertThat(quantity).hasToString(BigDecimal.valueOf(quantity.raw(), 9)
                .setScale(quantity.precision()).toPlainString());
    }

    @Property
    void neverNegative(@ForAll("quantityPairs") Quantity[] pair) {
        Quantity a = pair[0];
        Quantity b = pair[1];
        assertThat(a.saturatingSubtract(b).raw()).isNotNegative();
        assertThat(a.saturatingAdd(b).raw()).isBetween(0L, Quantity.RAW_MAX);
        Quantity difference = a.checkedSubtract(b);
        if (a.raw() >= b.raw()) {
            assertThat(difference).isNotNull();
            assertThat(difference.raw()).isEqualTo(a.raw() - b.raw());
        } else {
            assertThat(difference).isNull();
            assertThatThrownBy(() -> a.subtract(b)).isInstanceOf(ArithmeticException.class);
        }
    }

    @Property
    void addThenSubtractIsIdentity(@ForAll("quantityPairs") Quantity[] pair) {
        Quantity a = pair[0];
        Quantity b = pair[1];
        if (BigInteger.valueOf(a.raw()).add(BigInteger.valueOf(b.raw())).bitLength() < 64) {
            assertThat(a.add(b).subtract(b).raw()).isEqualTo(a.raw());
        }
    }

    @Property
    void multiplyMatchesExactArithmetic(@ForAll("quantityPairs") Quantity[] pair) {
        BigInteger exact = BigInteger.valueOf(pair[0].raw())
                .multiply(BigInteger.valueOf(pair[1].raw())).divide(BigInteger.valueOf(SCALAR));
        if (exact.compareTo(BigInteger.valueOf(Quantity.RAW_MAX)) <= 0) {
            assertThat(pair[0].multiply(pair[1]).raw()).isEqualTo(exact.longValueExact());
        } else {
            assertThatThrownBy(() -> pair[0].multiply(pair[1]))
                    .isInstanceOf(ArithmeticException.class);
        }
    }

    @Property
    void orderingAgreesWithDecimal(@ForAll("quantityPairs") Quantity[] pair) {
        assertThat(Integer.signum(pair[0].compareTo(pair[1])))
                .isEqualTo(Integer.signum(pair[0].asDecimal().compareTo(pair[1].asDecimal())));
    }
}
