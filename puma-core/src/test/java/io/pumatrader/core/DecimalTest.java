// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.BigInteger;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Hand-written cases. {@link DecimalVectorTest} carries the bulk comparison with rust_decimal;
 * the properties here check exact results against {@link BigDecimal}, used only in tests.
 */
class DecimalTest {

    private static Decimal d(String value) {
        return Decimal.parse(value);
    }

    @Test
    void averagePriceQuotientMatchesUpstream() {
        // From NautilusTrader orders/mod.rs test_avg_px_keeps_a_quotient_no_f64_can_hold.
        assertThat(d("5").divide(d("3")).toString()).isEqualTo("1.6666666666666666666666666667");
        assertThat(d("1").divide(d("3")).toString()).isEqualTo("0.3333333333333333333333333333");
        assertThat(d("2.50").divide(d("1")).toString()).isEqualTo("2.50");
        assertThat(d("1").divide(d("8")).toString()).isEqualTo("0.125");
        assertThat(d("3").divide(d("4")).toString()).isEqualTo("0.75");
    }

    @Test
    void quotientKeepsATrailingZeroWhereRustDecimalDoes() {
        // rust_decimal's unscale only strips 10^8 at a time when the low 32 bits are zero, so these
        // keep one zero. Checked against rust_decimal 1.43.0 directly.
        assertThat(d("10").divide(d("4")).toString()).isEqualTo("2.50");
        assertThat(d("100").divide(d("8")).toString()).isEqualTo("12.50");
    }

    @ParameterizedTest
    @CsvSource({"1.5, 1.50", "0, 0.000", "-0.0, 0", "100, 1E2"})
    void equalityIsNumeric(String a, String b) {
        Decimal x = d(a);
        Decimal y = b.contains("E") ? Decimal.of(100) : d(b);
        assertThat(x).isEqualTo(y);
        assertThat(x.hashCode()).isEqualTo(y.hashCode());
        assertThat(x.compareTo(y)).isZero();
    }

    @Test
    void negativeZeroFormatsWithSignButEqualsZero() {
        Decimal negativeZero = Decimal.ZERO.negate();
        assertThat(negativeZero.toString()).isEqualTo("-0");
        assertThat(negativeZero).isEqualTo(Decimal.ZERO);
        assertThat(negativeZero.signum()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"-12.3400, -12.3400, 4", "+7, 7, 0", "1_000.5, 1000.5, 1", "0.0000000000000000000000000001, 0.0000000000000000000000000001, 28"})
    void parseKeepsScale(String input, String formatted, int scale) {
        assertThat(d(input).toString()).isEqualTo(formatted);
        assertThat(d(input).scale()).isEqualTo(scale);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-", ".", "1.2.3", "1e5", "abc", "0.00000000000000000000000000001", "79228162514264337593543950336"})
    void parseRejects(String input) {
        assertThatThrownBy(() -> d(input)).isInstanceOf(NumberFormatException.class);
    }

    @Test
    void overflowAndDivisionByZeroThrow() {
        assertThatThrownBy(() -> Decimal.MAX.add(Decimal.ONE)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Decimal.MAX.multiply(d("2"))).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Decimal.ONE.divide(Decimal.ZERO)).hasMessage("Division by zero");
        assertThat(Decimal.MAX.checkedAdd(Decimal.ONE)).isNull();
    }

    @Test
    void saturatingOperationsChooseBoundByRustRules() {
        assertThat(Decimal.MAX.saturatingAdd(Decimal.ONE)).isEqualTo(Decimal.MAX);
        assertThat(Decimal.MIN.saturatingSubtract(Decimal.ONE)).isEqualTo(Decimal.MIN);
        assertThat(Decimal.MAX.saturatingMultiply(d("-2"))).isEqualTo(Decimal.MIN);
        assertThat(Decimal.MIN.saturatingMultiply(d("-2"))).isEqualTo(Decimal.MAX);
    }

    @Test
    void roundDpUsesBankersRoundingByDefault() {
        assertThat(d("2.5").roundDp(0).toString()).isEqualTo("2");
        assertThat(d("3.5").roundDp(0).toString()).isEqualTo("4");
        assertThat(d("-2.5").roundDp(0).toString()).isEqualTo("-2");
        assertThat(d("2.51").roundDp(3).toString()).isEqualTo("2.51");
        assertThat(d("1.005").roundDp(2, Decimal.RoundingStrategy.MIDPOINT_AWAY_FROM_ZERO).toString())
                .isEqualTo("1.01");
    }

    @Test
    void unscaledValue() {
        assertThat(d("-12.34").unscaledValueExact()).isEqualTo(-1234);
        assertThat(Decimal.of(Long.MIN_VALUE, 0).toString()).isEqualTo(Long.toString(Long.MIN_VALUE));
        assertThatThrownBy(Decimal.MAX::unscaledValueExact).isInstanceOf(ArithmeticException.class);
    }

    // Division paths that random operands almost never reach. Inputs found by fuzzing an
    // instrumented copy, or built by hand; results from rust_decimal 1.43.0 directly.

    @ParameterizedTest(name = "{0} / {1} = {2}")
    @CsvSource({
        // Long division guesses a digit one too high and adds the divisor back (Knuth D6).
        "7922816.2495817593519834398720, 792281.62495817593521981882367, 9.999999999999999999728949457",
        "396140.81275578912868334043135, 39614.081275578912868334043136, 10.00000000000000000000",
        "39614.081257132168794624491530, 396140.81257132168796771975167, 0.0999999999999999999945789892",
        "39614081.266355540833626750976, 3961408126635554083577423462.3, 0.000000000000000000010",
        // Hacker's Delight's divmnu test case for the add-back step.
        "604462910088780974129152, 140737488420863, 4294967295.9999694824218892106",
        // The quotient passes 2^96 while taking in more digits, and is scaled back by ten.
        "396.14081257132168796771975168, 0.000000000000005, 79228162514264337.59354395034",
        "396140.81257132168796771975169, 0.0000000000000000005, 792281625142643375935439.5034",
        "396140812571321.68796771975168, 0.0000000005, 792281625142643375935439.5034",
        // The quotient is 2^96 − 1 at scale 28 and rounds up past it.
        "7.9228162514264337593543950328, 0.9999999999999999999999999999, 7.922816251426433759354395034",
        "7.9228162514264337593543950320, 0.9999999999999999999999999998, 7.922816251426433759354395034",
    })
    void rareDivisionPathsMatchRustDecimal(String a, String b, String expected) {
        assertThat(d(a).divide(d(b)).toString()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "79228162514264337593543950335, 0.1",
        "79228162514264337593543950335, 0.9999999999999999999999999999",
    })
    void divisionOverflowIsReported(String a, String b) {
        assertThat(d(a).checkedDivide(d(b))).isNull();
        assertThatThrownBy(() -> d(a).divide(d(b))).isInstanceOf(ArithmeticException.class);
    }

    @ParameterizedTest(name = "{0} at {1} dp")
    @CsvSource({
        // value, dp, AWAY_FROM_ZERO, TO_ZERO, MIDPOINT_AWAY_FROM_ZERO, MIDPOINT_TOWARD_ZERO
        "2.5, 0, 3, 2, 3, 2",
        "-2.5, 0, -3, -2, -3, -2",
        "1.0001, 2, 1.01, 1.00, 1.00, 1.00",
        "-1.0001, 2, -1.01, -1.00, -1.00, -1.00",
        "1.20, 1, 1.2, 1.2, 1.2, 1.2",
        "0.000, 1, 0.0, 0.0, 0.0, 0.0",
    })
    void roundingStrategiesMatchRustDecimal(String value, int dp, String away, String toZero,
            String midAway, String midToward) {
        Decimal x = d(value);
        assertThat(x.roundDp(dp, Decimal.RoundingStrategy.AWAY_FROM_ZERO).toString()).isEqualTo(away);
        assertThat(x.roundDp(dp, Decimal.RoundingStrategy.TO_ZERO).toString()).isEqualTo(toZero);
        assertThat(x.roundDp(dp, Decimal.RoundingStrategy.MIDPOINT_AWAY_FROM_ZERO).toString())
                .isEqualTo(midAway);
        assertThat(x.roundDp(dp, Decimal.RoundingStrategy.MIDPOINT_TOWARD_ZERO).toString())
                .isEqualTo(midToward);
    }

    @Test
    void roundDpRejectsNegativePlaces() {
        assertThatThrownBy(() -> d("1.5").roundDp(-1)).hasMessage("`dp` must be non-negative, was -1");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        // From rust_decimal 1.43.0 Decimal::from_scientific: input, result, scale.
        "1e7, 10000000, 0", "1.5e3, 1500, 0", "1.234e-2, 0.01234, 5", "5E-3, 0.005, 3",
        "1.50e1, 15.0, 1", "1e+5, 100000, 0", "1.2E10, 12000000000, 0",
        "7.9e28, 79000000000000000000000000000, 0",
    })
    void parseScientificMatchesRustDecimal(String input, String expected, int scale) {
        Decimal value = Decimal.parseScientific(input);
        assertThat(value.toString()).isEqualTo(expected);
        assertThat(value.scale()).isEqualTo(scale);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "1e-29|Scale exceeds the maximum precision allowed: 29 > 28",
        "1e29|Scale exceeds the maximum precision allowed: 29 > 28",
        "8e28|Number exceeds maximum value that can be represented.",
        "1e|Failed to parse", "1e1.5|Failed to parse", "abc|Failed to parse",
    })
    void parseScientificErrorsMatchRustDecimal(String input, String message) {
        assertThatThrownBy(() -> Decimal.parseScientific(input))
                .isInstanceOf(NumberFormatException.class).hasMessage(message);
    }

    // Properties against BigDecimal, for results that rust_decimal computes exactly.

    @Provide
    Arbitrary<Decimal> prices() {
        return Arbitraries.longs().between(-1_000_000_000_000L, 1_000_000_000_000L)
                .flatMap(m -> Arbitraries.integers().between(0, 9).map(s -> Decimal.of(m, s)));
    }

    @Property
    void addAndSubtractAreExactForPrices(@ForAll("prices") Decimal a, @ForAll("prices") Decimal b) {
        assertThat(big(a.add(b))).isEqualByComparingTo(big(a).add(big(b)));
        assertThat(big(a.subtract(b))).isEqualByComparingTo(big(a).subtract(big(b)));
        assertThat(a.add(b).subtract(b)).isEqualTo(a);
    }

    @Property
    void multiplyIsExactForPrices(@ForAll("prices") Decimal a, @ForAll("prices") Decimal b) {
        assertThat(big(a.multiply(b))).isEqualByComparingTo(big(a).multiply(big(b)));
    }

    @Property
    void orderingAgreesWithBigDecimal(@ForAll("prices") Decimal a, @ForAll("prices") Decimal b) {
        assertThat(Integer.signum(a.compareTo(b))).isEqualTo(Integer.signum(big(a).compareTo(big(b))));
    }

    @Property
    void divideIsWithinHalfAUnitOfTheLastDigit(@ForAll("prices") Decimal a, @ForAll("prices") Decimal b) {
        if (b.isZero()) {
            return;
        }
        Decimal q = a.divide(b);
        BigDecimal exact = big(a).divide(big(b), 60, java.math.RoundingMode.HALF_EVEN);
        BigDecimal halfUlp = BigDecimal.ONE.movePointLeft(q.scale()).divide(BigDecimal.valueOf(2));
        assertThat(big(q).subtract(exact).abs()).isLessThanOrEqualTo(halfUlp);
    }

    @Property
    void parseAndFormatRoundTrip(@ForAll("prices") Decimal a) {
        Decimal parsed = Decimal.parse(a.toString());
        assertThat(parsed.toString()).isEqualTo(a.toString());
    }

    @Property
    void roundDpMatchesBigDecimalHalfEven(@ForAll("prices") Decimal a, @ForAll @IntRange(min = 0, max = 9) int dp) {
        BigDecimal expected = big(a).setScale(Math.min(dp, a.scale()), java.math.RoundingMode.HALF_EVEN);
        assertThat(big(a.roundDp(dp))).isEqualByComparingTo(expected);
    }

    private static BigDecimal big(Decimal value) {
        BigInteger mantissa = BigInteger.valueOf(value.hi() & 0xFFFF_FFFFL).shiftLeft(64)
                .or(BigInteger.valueOf(value.mid() & 0xFFFF_FFFFL).shiftLeft(32))
                .or(BigInteger.valueOf(value.lo() & 0xFFFF_FFFFL));
        BigDecimal result = new BigDecimal(mantissa, value.scale());
        return value.isSignNegative() ? result.negate() : result;
    }
}
