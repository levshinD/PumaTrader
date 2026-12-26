// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/position.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static io.pumatrader.model.position.PositionTestKit.dec;
import static io.pumatrader.model.position.PositionTestKit.qty;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Quantity;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's tests of the checked position arithmetic. */
class PositionMathTest {

    private static final BigInteger MAX_MANTISSA = PositionMath.mantissa(Decimal.MAX);

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "0, 56, 0, 0",
        "123450000, 7, 12345, 3",
        "-123450000, 7, -12345, 3",
        "10, 29, 1, 28",
        "1, 29, null, null",
    })
    void rawConversionPreservesExactBounds(String raw, int scale, String mantissa,
            Integer expectedScale) {
        BigInteger value = new BigInteger(raw);
        if (mantissa == null) {
            assertThatThrownBy(() -> PositionMath.fromRaw(value, scale))
                    .hasMessage("position input exceeds exact Decimal representation");
            return;
        }
        Decimal actual = PositionMath.fromRaw(value, scale);

        assertThat(PositionMath.mantissa(actual)).isEqualTo(new BigInteger(mantissa));
        assertThat(actual.scale()).isEqualTo(expectedScale);
    }

    @Test
    void rawConversionStripsZerosFromAWideMantissa() {
        Decimal actual = PositionMath.fromRaw(MAX_MANTISSA.multiply(BigInteger.TEN), 1);

        assertThat(PositionMath.mantissa(actual)).isEqualTo(MAX_MANTISSA);
        assertThat(actual.scale()).isZero();
        assertThatThrownBy(() -> PositionMath.fromRaw(
                MAX_MANTISSA.multiply(BigInteger.TEN).add(BigInteger.ONE), 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
        "1.2300, 0.230, 2, 1.46, 1.00",
        "1.23, 0.004, 2, 1.234, 1.226",
        "2, 2, 3, 4.000, 0.000",
    })
    void quantityOperationsPreserveValueAndPrecision(String lhs, String rhs, int precision,
            String sum, String difference) {
        Quantity actualSum = PositionMath.quantityAdd(qty(lhs), qty(rhs), precision);
        Quantity actualDifference = PositionMath.quantitySub(qty(lhs), qty(rhs), precision);

        assertThat(actualSum.raw()).isEqualTo(qty(sum).raw());
        assertThat(actualSum.precision()).isEqualTo(qty(sum).precision());
        assertThat(actualDifference.raw()).isEqualTo(qty(difference).raw());
        assertThat(actualDifference.precision()).isEqualTo(qty(difference).precision());
    }

    @Test
    void domainOperationsPreserveFractionalRawUnits() {
        Quantity value = new Quantity(1, (byte) 2);
        Quantity zero = Quantity.zero(2);

        Quantity sum = PositionMath.quantityAdd(value, zero, 2);
        Quantity difference = PositionMath.quantitySub(value, zero, 2);

        assertThat(sum.raw()).isEqualTo(1);
        assertThat(sum.precision()).isEqualTo((byte) FixedPoint.FIXED_PRECISION);
        assertThat(difference.raw()).isEqualTo(1);
        assertThat(difference.precision()).isEqualTo((byte) FixedPoint.FIXED_PRECISION);
        assertThat(PositionMath.moneyFromQty(value, Currency.USD))
                .isEqualTo(Money.fromRaw(1, Currency.USD));
    }

    @Test
    void quantityOperationsRejectOverflowAndUnderflow() {
        Quantity max = Quantity.fromRaw(Quantity.RAW_MAX, FixedPoint.FIXED_PRECISION);
        Quantity unit = Quantity.fromRaw(1, FixedPoint.FIXED_PRECISION);

        assertThatThrownBy(() -> PositionMath.quantityAdd(max, unit, FixedPoint.FIXED_PRECISION))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PositionMath.quantitySub(unit, max, FixedPoint.FIXED_PRECISION))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"5, 0", "15, 2", "25, 2", "-5, 0", "-15, -2", "-25, -2"})
    void moneyRoundsNativeMidpointsToEven(long coefficient, long expected) {
        Decimal amount = Decimal.of(coefficient, FixedPoint.FIXED_PRECISION + 1);

        assertThat(PositionMath.money(amount, Currency.USD).asDecimal())
                .isEqualTo(Decimal.of(expected, FixedPoint.FIXED_PRECISION));
    }

    @Test
    void proportionPreservesExactCancellation() {
        Decimal allocated = PositionMath.proportion(dec("11382"), Decimal.ONE, dec("271"));

        assertThat(allocated).isEqualTo(dec("42"));
        assertThat(PositionMath.sub(dec("11382"), allocated)).isEqualTo(dec("11340"));
    }

    /** The wide path: the product overflows a {@link Decimal}, so the quotient is rounded. */
    @Test
    void proportionRoundsWhenTheProductIsTooWide() {
        Decimal value = dec("79228162514264337593543950335");
        Decimal allocated = PositionMath.proportion(value, dec("2"), dec("3"));

        assertThat(allocated).isEqualTo(dec("52818775009509558395695966890"));
        assertThatThrownBy(() -> PositionMath.proportion(Decimal.ONE, Decimal.ONE, Decimal.ZERO))
                .hasMessage("position proportion has zero denominator");
        assertThat(PositionMath.proportion(Decimal.ZERO, Decimal.ONE, dec("3")))
                .isEqualTo(Decimal.ZERO);
    }

    @Test
    void roundedArithmeticRejectsUnderflow() {
        assertThatThrownBy(() -> PositionMath.div(dec("0.0000000000000000000000000001"),
                dec("10"))).hasMessage("position Decimal division underflow");
        assertThatThrownBy(() -> PositionMath.mulRounded(dec("0.0000000000000001"),
                dec("0.0000000000000001")))
                .hasMessage("position proportional arithmetic underflow");
        assertThatThrownBy(() -> PositionMath.addRounded(Decimal.MAX, dec("0.1")))
                .hasMessage("position Decimal addition loses the entire increment");
        assertThatThrownBy(() -> PositionMath.addRounded(dec("0.1"), Decimal.MAX))
                .hasMessage("position Decimal addition loses the entire increment");
        assertThatThrownBy(() -> PositionMath.div(Decimal.ONE, Decimal.ZERO))
                .hasMessage("position Decimal division overflow or zero divisor");
        assertThatThrownBy(() -> PositionMath.mulRounded(Decimal.MAX, dec("2")))
                .hasMessage("position proportional arithmetic overflow");
        assertThatThrownBy(() -> PositionMath.addRounded(Decimal.MAX, Decimal.MAX))
                .hasMessage("position Decimal addition overflow");
    }

    @ParameterizedTest
    @CsvSource({"false, 1", "false, -1", "true, 1", "true, -1"})
    void pnlSumBoundsLostResidual(boolean reverse, int sign) {
        Currency currency = Currency.USD;
        Decimal unit = PositionMath.amount(Money.fromRaw(1, currency)).multiply(Decimal.of(sign));
        Decimal residual = unit.divide(dec("10"));
        Decimal lhs = reverse ? unit : Decimal.MAX;
        Decimal rhs = reverse ? Decimal.MAX : unit;
        Decimal lhsResidual = reverse ? residual : Decimal.MAX;
        Decimal rhsResidual = reverse ? Decimal.MAX : residual;

        assertThatThrownBy(() -> PositionMath.addPnl(lhs, rhs, currency))
                .hasMessage("position PnL addition loses at least one native Money unit");
        assertThat(PositionMath.addPnl(lhsResidual, rhsResidual, currency))
                .isEqualTo(Decimal.MAX);
        assertThat(PositionMath.addPnl(Decimal.ONE, residual, currency))
                .isEqualTo(Decimal.ONE.add(residual));
    }

    @Test
    void checkedProductRejectsSilentUnderflow() {
        assertThatThrownBy(() -> PositionMath.mul(dec("0.0000000000000001"),
                dec("0.0000000000000001")))
                .hasMessage("position input exceeds exact Decimal representation");
        assertThat(PositionMath.mul(dec("1.2345"), dec("0.01"))).isEqualTo(dec("0.012345"));
        assertThatThrownBy(() -> PositionMath.mul(Decimal.MAX, Decimal.MAX))
                .hasMessage("position Decimal arithmetic overflow");
    }

    @Test
    void checkedSumRejectsLostIncrement() {
        assertThatThrownBy(() -> PositionMath.add(Decimal.MAX, dec("0.1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(PositionMath.sub(dec("1.000001"), Decimal.ONE)).isEqualTo(dec("0.000001"));
        assertThat(PositionMath.money(dec("0.000001"), Currency.USD).asDecimal())
                .isEqualTo(dec("0.000001"));
        assertThat(PositionMath.add(dec("1000000000"), dec("0.000001")))
                .isEqualTo(dec("1000000000.000001"));
    }

    /** The exact sum's two error paths: a sum too fine to hold, and one too wide for i128. */
    @Test
    void exactSumReportsBothErrorPaths() {
        assertThatThrownBy(() -> PositionMath.add(dec("0.0000000001"),
                dec("10000000000000000000")))
                .hasMessage("position exact sum 0.0000000001 + 10000000000000000000: position"
                        + " input exceeds exact Decimal representation");
        assertThatThrownBy(() -> PositionMath.add(Decimal.MAX, dec("0.0000000000000000000000000001")))
                .hasMessage("position Decimal arithmetic overflow");
        assertThatThrownBy(() -> PositionMath.add(Decimal.MAX, dec("1")))
                .hasMessageStartingWith("position exact sum 79228162514264337593543950335 + 1: ");
    }

    @Test
    void quantityConversionRejectsPrecisionLoss() {
        assertThat(PositionMath.toQuantity(dec("1.5"), 0)).isEqualTo(qty("1.5"));
        assertThat(PositionMath.toQuantity(dec("1.5"), 0).precision()).isEqualTo((byte) 1);
        assertThatThrownBy(() -> PositionMath.toQuantity(dec("1.0000000001"), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Expected values from rust_decimal 1.43.0's {@code as_f64}. */
    @ParameterizedTest
    @CsvSource({
        "1.00011, 1.00011",
        "-2.5, -2.5",
        "12000, 12000",
        "0.1428571428571428571428571429, 0.14285714285714288",
        "79228162514264337593543950335, 7.922816251426434E28",
        "0.1338842975206611570247933884, 0.13388429752066117",
        "1234567.891234567891234, 1234567.8912345679",
        "0.0000000000000000000000000001, 1.0000000000000001E-28",
    })
    void asF64MatchesRustDecimal(String value, double expected) {
        assertThat(PositionMath.asF64(dec(value))).isEqualTo(expected);
    }

    @Test
    void powiSquaresAndMultiplies() {
        assertThat(PositionMath.powi(10.0, 0)).isEqualTo(1.0);
        assertThat(PositionMath.powi(10.0, 5)).isEqualTo(100_000.0);
        assertThat(PositionMath.powi(2.0, 10)).isEqualTo(1024.0);
    }
}
