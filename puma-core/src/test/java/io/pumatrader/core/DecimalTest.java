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
