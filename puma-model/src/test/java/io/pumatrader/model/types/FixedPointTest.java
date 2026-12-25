// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/fixed.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.math.RoundingMode;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class FixedPointTest {

    private static final String I128_MAX = "170141183460469231731687303715884105727";
    private static final String I128_MIN = "-170141183460469231731687303715884105728";

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 5, 9})
    void validPrecisions(int precision) {
        FixedPoint.checkFixedPrecision(precision);
    }

    @Test
    void invalidPrecision() {
        assertThatThrownBy(() -> FixedPoint.checkFixedPrecision(10))
                .hasMessage("`precision` exceeded maximum `FIXED_PRECISION` (9), was 10");
    }

    @ParameterizedTest
    @CsvSource({
        // From test_bankers_round, including the negative cases.
        "-65, 1, -6", "-150, 2, -2", "-250, 2, -2", "-350, 2, -4", "-14, 1, -1", "-16, 1, -2",
        "-24, 1, -2", "-26, 1, -3", "0, 1, 0", "0, 2, 0", "0, 5, 0", "123456789, 3, 123457",
        "123456500, 3, 123456", "123457500, 3, 123458", "100005, 1, 10000", "100015, 1, 10002",
        "999999999999999995, 1, 100000000000000000", "1000000000000000005, 1, 100000000000000000",
        "65, 1, 6", "75, 1, 8", "5, 0, 5", "12345, 39, 0",
    })
    void bankersRound(long mantissa, int excess, long expected) {
        assertThat(FixedPoint.bankersRound(Int128.of(mantissa), excess)).isEqualTo(Int128.of(expected));
        assertThat(FixedPoint.bankersRound(Int128.of(-mantissa), excess)).isEqualTo(Int128.of(-expected));
    }

    @Property
    void bankersRoundMatchesHalfEvenOnBigIntegers(
            @ForAll long mantissa, @ForAll @IntRange(min = 0, max = 25) int excess) {
        BigInteger expected = new java.math.BigDecimal(BigInteger.valueOf(mantissa), excess)
                .setScale(0, RoundingMode.HALF_EVEN).toBigIntegerExact();
        assertThat(FixedPoint.bankersRound(Int128.of(mantissa), excess).toString())
                .isEqualTo(expected.toString());
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0", "14, 10", "15, 20", "16, 20", "-14, -10", "-15, -20", "-16, -20",
        // Rounding away would overflow, so it rounds towards zero instead.
        "9223372036854775807, 9223372036854775800", "-9223372036854775808, -9223372036854775800",
    })
    void correctRawRoundsHalfAwayFromZero(long raw, long expected) {
        assertThat(FixedPoint.correctRaw(raw, 8)).isEqualTo(expected);
    }

    @Test
    void correctRawIsIdentityAtNineDecimals() {
        assertThat(FixedPoint.correctRaw(123_456_789, 9)).isEqualTo(123_456_789);
    }

    @ParameterizedTest
    @CsvSource({
        "0, 5.5, 6000000000", "1, 5.55, 5600000000", "2, 5.555, 5560000000",
        "3, 5.5555, 5556000000", "6, 5.5555555, 5555556000", "9, 5.5555555555, 5555555556",
        "0, -5.5, -6000000000", "1, -5.55, -5600000000", "2, -5.555, -5560000000",
        "9, -5.5555555555, -5555555556", "0, 1.4, 1000000000", "1, 1.45, 1500000000",
        "2, 1.445, 1450000000",
    })
    void doubleToRawRoundsHalfAwayFromZero(int precision, double value, long expected) {
        assertThat(FixedPoint.doubleToRaw(value, precision)).isEqualTo(expected);
    }

    @Test
    void doubleToRawOverflowThrows() {
        assertThatThrownBy(() -> FixedPoint.doubleToRaw(1e19, 0))
                .hasMessage("Overflow when scaling f64 to fixed-point i64");
    }

    @Test
    void roundHalfAwayFromZeroIsRustRound() {
        assertThat(FixedPoint.roundHalfAwayFromZero(2.5)).isEqualTo(3.0);
        assertThat(FixedPoint.roundHalfAwayFromZero(-2.5)).isEqualTo(-3.0);
        assertThat(FixedPoint.roundHalfAwayFromZero(0.49999999999999994)).isEqualTo(0.0);
        assertThat(FixedPoint.roundHalfAwayFromZero(-0.4)).isEqualTo(-0.0);
    }

    @ParameterizedTest
    @CsvSource({"9, 1", "8, 10", "0, 1000000000", "3, 7000000"})
    void checkFixedRawAcceptsMultiples(int precision, long raw) {
        FixedPoint.checkFixedRaw(raw, precision);
        FixedPoint.checkFixedRaw(-raw, precision);
    }

    @Test
    void checkFixedRawRejectsSpuriousDigits() {
        assertThatThrownBy(() -> FixedPoint.checkFixedRaw(11, 8)).hasMessage(
                "Invalid fixed-point raw value 11 for precision 8: remainder 1 when divided by scale"
                        + " 10. Raw value should be a multiple of 10. This indicates data corruption or"
                        + " incorrect precision/scaling upstream");
    }

    @Test
    void mantissaExponentAllowsTheLargestScaleFactor() {
        assertThat(FixedPoint.mantissaExponentToFixed(Int128.of(1), 29, 0).toString())
                .isEqualTo("1" + "0".repeat(38));
        assertThatThrownBy(() -> FixedPoint.mantissaExponentToFixed(Int128.of(1), 30, 0))
                .hasMessage("Exponent 30 produces scale factor 10^39 which exceeds i128 range");
    }

    @ParameterizedTest
    @CsvSource({
        "1.00, 100, 2", "+1.00, 100, 2", "-1.00, -100, 2", "-0.00, 0, 2", ".5, 5, 1", "-.5, -5, 1",
        "1., 1, 0", "0001.0200, 10200, 4", "-999999999.9999999999, -9999999999999999999, 10",
        "1844674407370955161.6, 18446744073709551616, 1",
        I128_MAX + ", " + I128_MAX + ", 0", I128_MIN + ", " + I128_MIN + ", 0",
    })
    void parseDecimalMantissa(String input, String mantissa, int precision) {
        FixedPoint.Mantissa parsed = FixedPoint.parseDecimalMantissa(input);
        assertThat(parsed.value().toString()).isEqualTo(mantissa);
        assertThat(parsed.precision()).isEqualTo(precision);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", ".", "+", "-", "1.2.3", " 1", "1 ", "1 2", "\uFF11",
        "170141183460469231731687303715884105728x", "-+1.00", "+-1.00", "--1.00", "++1.00",
        "-+0.00",
    })
    void parseDecimalMantissaRejectsInvalidSyntax(String input) {
        assertThatThrownBy(() -> FixedPoint.parseDecimalMantissa(input))
                .hasMessage("Invalid decimal value '" + input + "'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"170141183460469231731687303715884105728",
        "-170141183460469231731687303715884105729"})
    void parseDecimalMantissaRejectsOverflow(String input) {
        assertThatThrownBy(() -> FixedPoint.parseDecimalMantissa(input))
                .hasMessage("Decimal value '" + input + "' exceeds i128 range");
    }

    @Test
    void parseDecimalMantissaLimitsFractionLength() {
        String input = "0." + "0".repeat(255) + "1";
        assertThatThrownBy(() -> FixedPoint.parseDecimalMantissa(input))
                .hasMessage("Decimal value '" + input + "' has too many fractional digits");
        assertThat(FixedPoint.parseDecimalMantissa("0." + "0".repeat(254) + "1").precision())
                .isEqualTo(255);
    }

    @ParameterizedTest
    @CsvSource({"1_000, 1000", "1_000.000_1, 1000.0001", "1000, 1000"})
    void removeUnderscores(String input, String expected) {
        assertThat(FixedPoint.removeUnderscores(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "1234.5678, 1_234.5678", "-1234567.123456, -1_234_567.123456", "0.000001, 0.000001",
        "123, 123", "1234, 1_234", "-0.00, -0.00", "1234567890.123456789, 1_234_567_890.123456789",
    })
    void separateWithUnderscores(String input, String expected) {
        assertThat(FixedPoint.separateWithUnderscores(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0, 2, 0.00", "-5, 1, -0.5", "123456, 3, 123.456", "-9223372036854775808, 0,"
        + " -9223372036854775808", "7, 0, 7"})
    void formatScaled(long raw, int precision, String expected) {
        assertThat(FixedPoint.formatScaled(raw, precision)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0, 2, 2", "150, 2, 1", "100, 2, 2", "125, 3, 3", "1200, 3, 1"})
    void minIncrementPrecision(long rawAtPrecision, int precision, int expected) {
        assertThat(FixedPoint.minIncrementPrecision(rawAtPrecision, precision)).isEqualTo(expected);
    }

    @Property
    void checkedMulDivMatchesExactArithmetic(
            @ForAll @LongRange(min = 0, max = Quantity.RAW_MAX) long lhs,
            @ForAll @LongRange(min = 0, max = 100_000_000_000L) long rhs) {
        BigInteger exact = BigInteger.valueOf(lhs).multiply(BigInteger.valueOf(rhs))
                .divide(BigInteger.valueOf(FixedPoint.FIXED_SCALAR));
        long result = FixedPoint.checkedMulDiv(lhs, rhs, FixedPoint.FIXED_SCALAR);
        // lhs·rhs/s = lW·rhs + lR·rW + lR·rR/s, so the split is exact: floor(lhs·rhs/s), or −1
        // when that does not fit a long.
        assertThat(result).isEqualTo(exact.bitLength() < 64 ? exact.longValue() : -1);
    }

    @Test
    void checkedMulDivReportsOverflow() {
        assertThat(FixedPoint.checkedMulDiv(Quantity.RAW_MAX, 3 * FixedPoint.FIXED_SCALAR,
                FixedPoint.FIXED_SCALAR)).isEqualTo(-1);
    }

    @Test
    void int128ArithmeticAtTheLimits() {
        Int128 max = FixedPoint.parseDecimalMantissa(I128_MAX).value();
        assertThat(max.timesTenPlus(0, false)).isNull();
        assertThat(max.toString()).isEqualTo(I128_MAX);
        assertThat(max.fitsLong()).isFalse();
        assertThat(Int128.of(Long.MIN_VALUE).fitsLong()).isTrue();
        assertThat(Int128.of(Long.MIN_VALUE).toLong()).isEqualTo(Long.MIN_VALUE);
        assertThat(Int128.of(-120).divideByTen()).isEqualTo(Int128.of(-12));
        assertThat(Int128.of(-123).lastDigit()).isEqualTo(3);
        assertThat(Int128.of(0).negate()).isEqualTo(Int128.ZERO);
    }

    @Property
    void int128MatchesBigInteger(@ForAll long a, @ForAll @IntRange(min = 0, max = 19) int exponent) {
        Int128 scaled = Int128.of(a).timesPow10(exponent);
        BigInteger expected = BigInteger.valueOf(a).multiply(BigInteger.TEN.pow(exponent));
        assertThat(scaled).isNotNull();
        assertThat(scaled.toString()).isEqualTo(expected.toString());
        assertThat(scaled.fitsLong()).isEqualTo(expected.bitLength() < 64);
    }
}
