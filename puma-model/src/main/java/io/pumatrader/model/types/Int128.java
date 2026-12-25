// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import io.pumatrader.core.Decimal;
import org.jspecify.annotations.Nullable;

/**
 * A signed 128-bit integer with the range of Rust's {@code i128}, as a sign and an unsigned
 * magnitude. NautilusTrader converts mantissas to fixed-point raw values in {@code i128}; this type
 * carries those steps exactly, including the overflow points that choose its error messages. It
 * runs when values are built from strings, decimals and mantissas, never on market data paths.
 *
 * @param negative whether the value is below zero; always false for zero
 * @param hi the upper 64 bits of the magnitude, unsigned
 * @param lo the lower 64 bits of the magnitude, unsigned
 */
record Int128(boolean negative, long hi, long lo) {

    /** {@code i128::MAX} is 2^127 − 1; {@code i128::MIN} is −2^127. */
    private static final long SIGN_BIT = Long.MIN_VALUE;

    static final Int128 ZERO = new Int128(false, 0, 0);

    Int128 {
        if (hi == 0 && lo == 0) {
            negative = false;
        }
        if (Long.compareUnsigned(hi, SIGN_BIT) > 0 || (hi == SIGN_BIT && (lo != 0 || !negative))) {
            throw new ArithmeticException("outside the i128 range");
        }
    }

    static Int128 of(long value) {
        if (value == Long.MIN_VALUE) {
            return new Int128(true, 0, Long.MIN_VALUE);
        }
        return new Int128(value < 0, 0, Math.abs(value));
    }

    /** The signed mantissa of a {@link Decimal}, as rust_decimal's {@code mantissa()}. */
    static Int128 ofMantissa(Decimal value) {
        long low = (value.lo() & 0xFFFF_FFFFL) | ((long) value.mid() << 32);
        long high = value.hi() & 0xFFFF_FFFFL;
        return new Int128(value.isSignNegative(), high, low);
    }

    boolean isZero() {
        return hi == 0 && lo == 0;
    }

    int signum() {
        return isZero() ? 0 : negative ? -1 : 1;
    }

    Int128 negate() {
        return new Int128(!negative, hi, lo);
    }

    /** Whether the value fits a {@code long}. */
    boolean fitsLong() {
        if (hi != 0) {
            return false;
        }
        return lo >= 0 || (negative && lo == Long.MIN_VALUE);
    }

    long toLong() {
        if (!fitsLong()) {
            throw new ArithmeticException("outside the long range: " + this);
        }
        return negative ? -lo : lo;
    }

    /**
     * {@code magnitude × 10 + digit} with the given sign, or null past the i128 range. The sign is
     * explicit because a zero magnitude carries none: parsing {@code -0.5} starts from zero.
     */
    @Nullable Int128 timesTenPlus(int digit, boolean resultNegative) {
        Int128 magnitude = new Int128(resultNegative, hi, lo);
        return magnitude.mulAdd(10, digit, resultNegative);
    }

    /** {@code this × 10^exponent}, or null past the i128 range. */
    @Nullable Int128 timesPow10(int exponent) {
        Int128 result = this;
        for (int i = 0; i < exponent && !result.isZero(); i++) {
            result = result.mulAdd(10, 0, result.negative);
            if (result == null) {
                return null;
            }
        }
        return result;
    }

    private @Nullable Int128 mulAdd(int multiplier, int addend, boolean resultNegative) {
        long m = multiplier;
        long lowProduct = lo * m;
        long carry = Math.unsignedMultiplyHigh(lo, m);
        long newLo = lowProduct + addend;
        if (Long.compareUnsigned(newLo, lowProduct) < 0) {
            carry++;
        }
        long highProduct = hi * m;
        if (Math.unsignedMultiplyHigh(hi, m) != 0) {
            return null;
        }
        long newHi = highProduct + carry;
        if (Long.compareUnsigned(newHi, highProduct) < 0) {
            return null;
        }
        return checked(resultNegative, newHi, newLo);
    }

    private static @Nullable Int128 checked(boolean negative, long hi, long lo) {
        if (Long.compareUnsigned(hi, SIGN_BIT) > 0) {
            return null;
        }
        if (hi == SIGN_BIT && (lo != 0 || !negative)) {
            return null;
        }
        return new Int128(negative, hi, lo);
    }

    /** The last decimal digit of the magnitude. */
    int lastDigit() {
        return (int) remainderUnsigned(10);
    }

    /** The magnitude divided by ten, truncated, keeping the sign. */
    Int128 divideByTen() {
        return divide(10);
    }

    /**
     * Rust's {@code bankers_round(mantissa, excess)} from {@code types/fixed.rs}: drops
     * {@code excess} decimal digits, rounding half to even, away from zero when rounding up.
     */
    Int128 bankersRound(int excess) {
        if (excess == 0) {
            return this;
        }
        if (excess >= 39) {
            return ZERO;
        }
        // Drop digits one at a time: the last one dropped is the most significant, and any
        // non-zero digit before it is the sticky part of the remainder.
        Int128 quotient = this;
        int lastDropped = 0;
        boolean sticky = false;
        for (int i = 0; i < excess; i++) {
            if (lastDropped != 0) {
                sticky = true;
            }
            lastDropped = quotient.lastDigit();
            quotient = quotient.divideByTen();
        }
        boolean aboveHalf = lastDropped > 5 || (lastDropped == 5 && sticky);
        boolean atHalf = lastDropped == 5 && !sticky;
        boolean odd = (quotient.lo & 1) != 0;
        if (aboveHalf || (atHalf && odd)) {
            Int128 magnitude = new Int128(false, quotient.hi, quotient.lo).mulAdd(1, 1, false);
            if (magnitude == null) {
                throw new ArithmeticException("i128 overflow in bankers_round");
            }
            return new Int128(negative, magnitude.hi, magnitude.lo);
        }
        return quotient.isZero() ? ZERO : new Int128(negative, quotient.hi, quotient.lo);
    }

    private long remainderUnsigned(long divisor) {
        long highRemainder = Long.remainderUnsigned(hi, divisor);
        // (highRemainder × 2^64 + lo) mod divisor, with divisor < 2^32.
        long upper = (highRemainder << 32) | (lo >>> 32);
        long upperRemainder = Long.remainderUnsigned(upper, divisor);
        long lower = (upperRemainder << 32) | (lo & 0xFFFF_FFFFL);
        return Long.remainderUnsigned(lower, divisor);
    }

    private Int128 divide(long divisor) {
        long newHi = Long.divideUnsigned(hi, divisor);
        long highRemainder = Long.remainderUnsigned(hi, divisor);
        long upper = (highRemainder << 32) | (lo >>> 32);
        long upperQuotient = Long.divideUnsigned(upper, divisor);
        long upperRemainder = Long.remainderUnsigned(upper, divisor);
        long lower = (upperRemainder << 32) | (lo & 0xFFFF_FFFFL);
        long lowerQuotient = Long.divideUnsigned(lower, divisor);
        return new Int128(negative, newHi, (upperQuotient << 32) | lowerQuotient);
    }

    /** Decimal digits with a minus sign when negative, as Rust prints an {@code i128}. */
    @Override
    public String toString() {
        if (hi == 0) {
            return (negative ? "-" : "") + Long.toUnsignedString(lo);
        }
        StringBuilder digits = new StringBuilder();
        // Keep the sign while dividing: 2^127 is a valid magnitude only for a negative value.
        Int128 rest = this;
        while (!rest.isZero()) {
            digits.append((char) ('0' + rest.lastDigit()));
            rest = rest.divideByTen();
        }
        if (negative) {
            digits.append('-');
        }
        return digits.reverse().toString();
    }
}
