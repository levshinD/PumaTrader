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

import io.pumatrader.core.Decimal;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigInteger;
import org.jspecify.annotations.Nullable;

/**
 * Upstream's checked position arithmetic, the free functions at the end of {@code position.rs}.
 *
 * <ul>
 *   <li>Input conversions ({@link #price}, {@link #qty}, {@link #amount}) are exact. With standard
 *       precision a raw value always fits a {@link Decimal}, so they cannot fail.
 *   <li>Exact operations ({@link #add}, {@link #sub}, {@link #mul}) reject a result that the
 *       {@link Decimal} cannot hold exactly.
 *   <li>Rounded operations ({@link #mulRounded}, {@link #addRounded}, {@link #div}) round at
 *       {@link Decimal} precision, and reject a non-zero operand or result that would vanish.
 *   <li>{@link #addPnl} lets a sum absorb a residual smaller than one raw {@link Money} unit.
 * </ul>
 *
 * <p>Every failure is an {@link IllegalArgumentException} with upstream's message.
 */
final class PositionMath {

    private static final BigInteger MAX_MANTISSA = BigInteger.ONE.shiftLeft(96).subtract(
            BigInteger.ONE);
    private static final BigInteger U128_MAX = BigInteger.ONE.shiftLeft(128).subtract(
            BigInteger.ONE);
    private static final BigInteger I128_MAX = BigInteger.ONE.shiftLeft(127).subtract(
            BigInteger.ONE);
    private static final BigInteger TWO = BigInteger.TWO;
    /** One raw {@link Money} unit, 10^-9, whatever the currency's precision. */
    private static final Decimal ONE_RAW_UNIT = Decimal.of(1, FixedPoint.FIXED_PRECISION);

    private PositionMath() {}

    static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }

    static void check(boolean predicate, String message) {
        if (!predicate) {
            throw invalid(message);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Conversions
    // ---------------------------------------------------------------------------------------------

    /**
     * The value {@code raw × 10^-scale}, normalized ({@code from_raw}). If {@code raw} is too wide
     * or the scale too large, trailing zeros are stripped first.
     */
    static Decimal fromRaw(BigInteger raw, int scale) {
        @Nullable Decimal value = tryFromI128WithScale(raw, scale);
        if (value != null) {
            return value.normalize();
        }
        BigInteger mantissa = raw;
        int s = scale;
        while (s > 0 && mantissa.mod(BigInteger.TEN).signum() == 0) {
            mantissa = mantissa.divide(BigInteger.TEN);
            s--;
        }
        value = tryFromI128WithScale(mantissa, s);
        if (value == null) {
            throw invalid("position input exceeds exact Decimal representation");
        }
        return value;
    }

    /** rust_decimal's {@code try_from_i128_with_scale}, or null where it fails. */
    private static @Nullable Decimal tryFromI128WithScale(BigInteger raw, int scale) {
        if (scale > Decimal.MAX_SCALE || raw.abs().compareTo(MAX_MANTISSA) > 0) {
            return null;
        }
        BigInteger magnitude = raw.abs();
        return Decimal.ofParts(magnitude.intValue(), magnitude.shiftRight(32).intValue(),
                magnitude.shiftRight(64).intValue(), raw.signum() < 0, scale);
    }

    static BigInteger mantissa(Decimal value) {
        BigInteger magnitude = BigInteger.valueOf(value.hi() & 0xFFFF_FFFFL).shiftLeft(64)
                .or(BigInteger.valueOf(value.mid() & 0xFFFF_FFFFL).shiftLeft(32))
                .or(BigInteger.valueOf(value.lo() & 0xFFFF_FFFFL));
        return value.isSignNegative() ? magnitude.negate() : magnitude;
    }

    private static Decimal fromRaw(long raw) {
        return fromRaw(BigInteger.valueOf(raw), FixedPoint.FIXED_PRECISION);
    }

    /** The exact price ({@code price}). */
    static Decimal price(Price value) {
        return fromRaw(value.raw());
    }

    /** The exact quantity ({@code qty}). */
    static Decimal qty(Quantity value) {
        return fromRaw(value.raw());
    }

    /** The exact amount ({@code amount}). */
    static Decimal amount(Money value) {
        return fromRaw(value.raw());
    }

    /**
     * A quantity holding {@code value} exactly, at {@code precision} or more decimals ({@code
     * quantity}).
     */
    static Quantity toQuantity(Decimal value, int precision) {
        int p = Math.max(precision, value.normalize().scale());
        Quantity quantity = Quantity.fromDecimalDp(value, p);
        if (!qty(quantity).equals(value)) {
            throw invalid("position quantity loses instrument precision");
        }
        return quantity;
    }

    /** The sum of two quantities, at {@code precision} where it fits ({@code quantity_add}). */
    static Quantity quantityAdd(Quantity lhs, Quantity rhs, int precision) {
        @Nullable Quantity sum = lhs.checkedAdd(rhs);
        if (sum != null) {
            @Nullable Quantity value = quantityNative(sum, precision);
            if (value != null) {
                return value;
            }
        }
        return toQuantity(add(qty(lhs), qty(rhs)), precision);
    }

    /**
     * The difference of two quantities, at {@code precision} where it fits ({@code
     * quantity_sub}).
     *
     * @throws IllegalArgumentException if the difference is negative
     */
    static Quantity quantitySub(Quantity lhs, Quantity rhs, int precision) {
        @Nullable Quantity difference = lhs.checkedSubtract(rhs);
        if (difference != null) {
            @Nullable Quantity value = quantityNative(difference, precision);
            if (value != null) {
                return value;
            }
        }
        return toQuantity(sub(qty(lhs), qty(rhs)), precision);
    }

    /** A quantity's raw value as money ({@code money_from_qty}); both scales are nine decimals. */
    static Money moneyFromQty(Quantity value, Currency currency) {
        return Money.fromRaw(value.raw(), currency);
    }

    private static @Nullable Quantity quantityNative(Quantity value, int precision) {
        // Both raw scales are nine decimals in standard precision, so they always match.
        long step = pow10(FixedPoint.FIXED_PRECISION - precision);
        if (value.raw() % step != 0) {
            return null;
        }
        try {
            return Quantity.fromRaw(value.raw(), precision);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static long pow10(int exponent) {
        long result = 1;
        for (int i = 0; i < exponent; i++) {
            result *= 10;
        }
        return result;
    }

    /** {@code amount} as money, rounded half to even beyond nine decimals ({@code money}). */
    static Money money(Decimal amount, Currency currency) {
        return Money.fromDecimalNative(amount, currency);
    }

    /** rust_decimal's {@code as_f64}, for the reporting ratio {@code realized_return}. */
    static double asF64(Decimal value) {
        BigInteger mantissa = mantissa(value).abs();
        int scale = value.scale();
        if (scale == 0) {
            double integral = mantissa.doubleValue();
            return value.isSignNegative() ? -integral : integral;
        }
        BigInteger precision = BigInteger.TEN.pow(scale);
        BigInteger[] parts = mantissa.divideAndRemainder(precision);
        double frac = parts[1].doubleValue() / precision.doubleValue();
        double integral = parts[0].doubleValue();
        if (frac == 0.0) {
            return value.isSignNegative() ? -integral : integral;
        }
        double roundTo = powi(10.0, scale);
        double rounded = roundHalfAwayFromZero((integral + frac) * roundTo) / roundTo;
        return value.isSignNegative() ? -rounded : rounded;
    }

    /** LLVM's {@code powi} ({@code __powidf2}): square and multiply, as Rust's {@code powi}. */
    static double powi(double base, int exponent) {
        double a = base;
        int b = exponent;
        double r = 1.0;
        while (true) {
            if ((b & 1) != 0) {
                r *= a;
            }
            b /= 2;
            if (b == 0) {
                break;
            }
            a *= a;
        }
        return r;
    }

    /** Rust's {@code f64::round}: half away from zero. */
    private static double roundHalfAwayFromZero(double value) {
        double truncated = value < 0 ? Math.ceil(value) : Math.floor(value);
        if (Math.abs(value - truncated) >= 0.5) {
            return truncated + Math.signum(value);
        }
        return truncated;
    }

    // ---------------------------------------------------------------------------------------------
    // Exact arithmetic
    // ---------------------------------------------------------------------------------------------

    /** The exact sum ({@code add}). */
    static Decimal add(Decimal lhs, Decimal rhs) {
        int scale = Math.max(lhs.scale(), rhs.scale());
        BigInteger left = mantissa(lhs).multiply(BigInteger.TEN.pow(scale - lhs.scale()));
        BigInteger right = mantissa(rhs).multiply(BigInteger.TEN.pow(scale - rhs.scale()));
        BigInteger sum = left.add(right);
        if (fitsI128(left) && fitsI128(right) && fitsI128(sum)) {
            try {
                return fromRaw(sum, scale);
            } catch (IllegalArgumentException e) {
                throw invalid("position exact sum " + lhs + " + " + rhs + ": " + e.getMessage());
            }
        }
        return fromWide(sum.abs(), scale, wideSign(lhs, rhs, left, right));
    }

    /** The sign upstream gives a wide sum: the larger magnitude's, or the left's on a tie. */
    private static boolean wideSign(Decimal lhs, Decimal rhs, BigInteger left, BigInteger right) {
        if (lhs.isSignNegative() == rhs.isSignNegative()) {
            return lhs.isSignNegative();
        }
        return left.abs().compareTo(right.abs()) >= 0 ? lhs.isSignNegative()
                : rhs.isSignNegative();
    }

    /** The exact difference ({@code sub}). */
    static Decimal sub(Decimal lhs, Decimal rhs) {
        return add(lhs, rhs.negate());
    }

    /** The exact product ({@code mul}). */
    static Decimal mul(Decimal lhs, Decimal rhs) {
        int scale = lhs.scale() + rhs.scale();
        BigInteger product = mantissa(lhs).multiply(mantissa(rhs));
        if (fitsI128(product)) {
            return fromRaw(product, scale);
        }
        return fromWide(product.abs(), scale, lhs.isSignNegative() != rhs.isSignNegative());
    }

    private static boolean fitsI128(BigInteger value) {
        return value.bitLength() <= 127;
    }

    private static Decimal fromWide(BigInteger magnitude, int scale, boolean negative) {
        BigInteger raw = magnitude;
        int s = scale;
        while (s > 0 && raw.mod(BigInteger.TEN).signum() == 0) {
            raw = raw.divide(BigInteger.TEN);
            s--;
        }
        if (raw.compareTo(I128_MAX) > 0) {
            throw invalid("position Decimal arithmetic overflow");
        }
        return fromRaw(negative ? raw.negate() : raw, s);
    }

    /**
     * {@code value × numerator ÷ denominator}, exact where it can be and otherwise rounded half to
     * even at the largest scale that keeps {@code value − result} representable ({@code
     * proportion}).
     */
    static Decimal proportion(Decimal value, Decimal numerator, Decimal denominator) {
        if (denominator.isZero()) {
            throw invalid("position proportion has zero denominator");
        }
        if (value.isZero() || numerator.isZero()) {
            return Decimal.ZERO;
        }
        @Nullable Decimal fast = proportionFast(value, numerator, denominator);
        if (fast != null) {
            return fast;
        }
        BigInteger raw = mantissa(value).abs().multiply(mantissa(numerator).abs());
        BigInteger divisor = mantissa(denominator).abs();
        boolean negative = value.isSignNegative() ^ numerator.isSignNegative()
                ^ denominator.isSignNegative();
        for (int scale = Decimal.MAX_SCALE; scale >= 0; scale--) {
            int exponent = scale + denominator.scale() - value.scale() - numerator.scale();
            BigInteger dividend = exponent >= 0 ? raw.multiply(BigInteger.TEN.pow(exponent)) : raw;
            BigInteger div = exponent >= 0 ? divisor : divisor.multiply(BigInteger.TEN.pow(
                    -exponent));
            @Nullable Decimal result = decimalQuotient(dividend, div, scale, negative);
            if (result == null) {
                continue;
            }
            if (result.isZero()) {
                throw invalid("position proportional allocation underflow");
            }
            if (subSucceeds(value, result)) {
                return result;
            }
        }
        throw invalid("position proportional allocation overflow");
    }

    private static @Nullable Decimal proportionFast(Decimal value, Decimal numerator,
            Decimal denominator) {
        try {
            Decimal result = div(mul(value, numerator), denominator);
            sub(value, result);
            return result;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean subSucceeds(Decimal lhs, Decimal rhs) {
        try {
            sub(lhs, rhs);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static @Nullable Decimal decimalQuotient(BigInteger dividend, BigInteger divisor,
            int scale, boolean negative) {
        BigInteger mantissa = roundedQuotient(dividend, divisor);
        if (mantissa.compareTo(U128_MAX) > 0 || mantissa.compareTo(I128_MAX) > 0) {
            return null;
        }
        try {
            return fromRaw(negative ? mantissa.negate() : mantissa, scale);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** {@code dividend ÷ divisor}, rounded half to even. */
    static BigInteger roundedQuotient(BigInteger dividend, BigInteger divisor) {
        BigInteger[] parts = dividend.divideAndRemainder(divisor);
        BigInteger quotient = parts[0];
        int order = parts[1].multiply(TWO).compareTo(divisor);
        if (order > 0 || (order == 0 && quotient.testBit(0))) {
            quotient = quotient.add(BigInteger.ONE);
        }
        return quotient;
    }

    // ---------------------------------------------------------------------------------------------
    // Rounded arithmetic
    // ---------------------------------------------------------------------------------------------

    /** The product, rounded at {@link Decimal} precision and normalized ({@code mul_rounded}). */
    static Decimal mulRounded(Decimal lhs, Decimal rhs) {
        @Nullable Decimal value = lhs.checkedMultiply(rhs);
        if (value == null) {
            throw invalid("position proportional arithmetic overflow");
        }
        if (!lhs.isZero() && !rhs.isZero() && value.isZero()) {
            throw invalid("position proportional arithmetic underflow");
        }
        return value.normalize();
    }

    /** The sum, rounded at {@link Decimal} precision ({@code add_rounded}). */
    static Decimal addRounded(Decimal lhs, Decimal rhs) {
        @Nullable Decimal result = lhs.checkedAdd(rhs);
        if (result == null) {
            throw invalid("position Decimal addition overflow");
        }
        if ((!rhs.isZero() && result.equals(lhs)) || (!lhs.isZero() && result.equals(rhs))) {
            throw invalid("position Decimal addition loses the entire increment");
        }
        return result;
    }

    /**
     * A PnL sum, rounded at {@link Decimal} precision. It may lose an operand smaller than one raw
     * {@link Money} unit ({@code add_pnl}).
     */
    static Decimal addPnl(Decimal lhs, Decimal rhs, Currency currency) {
        @Nullable Decimal result = lhs.checkedAdd(rhs);
        if (result == null) {
            throw invalid("position Decimal addition overflow");
        }
        Decimal lost = result.equals(lhs) ? rhs : result.equals(rhs) ? lhs : Decimal.ZERO;
        if (!lost.isZero() && lost.abs().compareTo(ONE_RAW_UNIT) >= 0) {
            throw invalid("position PnL addition loses at least one native Money unit");
        }
        return result;
    }

    /** The quotient, rounded at {@link Decimal} precision ({@code div}). */
    static Decimal div(Decimal lhs, Decimal rhs) {
        @Nullable Decimal value = lhs.checkedDivide(rhs);
        if (value == null) {
            throw invalid("position Decimal division overflow or zero divisor");
        }
        if (!lhs.isZero() && value.isZero()) {
            throw invalid("position Decimal division underflow");
        }
        return value;
    }

    /**
     * The notional value of {@code quantity} at {@code last}: quantity times multiplier, times or
     * divided by the price ({@code notional}).
     */
    static Money notional(Quantity quantity, Price last, Quantity multiplier,
            boolean dividesByPrice, Currency currency) {
        Decimal product = mulRounded(qty(quantity), qty(multiplier));
        Decimal price = price(last);
        Decimal amount;
        if (dividesByPrice) {
            if (price.signum() <= 0) {
                throw invalid("price must be positive for inverse notional valuation");
            }
            amount = div(product, price);
        } else {
            amount = mulRounded(product, price);
        }
        return money(amount, currency);
    }
}
