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

import io.pumatrader.core.Decimal;
import java.math.BigInteger;
import org.jspecify.annotations.Nullable;

/**
 * Fixed-point helpers shared by {@link Price}, {@link Quantity} and {@link Money}: raw values are
 * {@code long}s scaled by 10^9 (standard precision, ADR 0002). Only standard precision is ported,
 * so the multi-scale paths upstream keeps for the {@code defi} feature reduce to plain
 * {@code long} comparison.
 */
public final class FixedPoint {

    /** Decimal places in every raw value. */
    public static final int FIXED_PRECISION = 9;

    /** 10^9: the raw value of one unit. */
    public static final long FIXED_SCALAR = 1_000_000_000L;

    private static final long[] POWERS_OF_10 = new long[19];

    /** Bits in the magnitude of Rust's {@code i128}; {@link BigInteger#bitLength} excludes the sign. */
    private static final int I128_BITS = 127;

    /** Returned by the {@code long} path when the value needs the {@link BigInteger} path. */
    private static final long NEEDS_WIDE = Long.MIN_VALUE;

    static {
        long power = 1;
        for (int i = 0; i < POWERS_OF_10.length; i++) {
            POWERS_OF_10[i] = power;
            power *= 10;
        }
    }

    private FixedPoint() {}

    static long pow10(int exponent) {
        return POWERS_OF_10[exponent];
    }

    /**
     * Checks that {@code precision} is 0 to 9 ({@code check_fixed_precision}).
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    public static void checkFixedPrecision(int precision) {
        if (precision < 0 || precision > FIXED_PRECISION) {
            throw new IllegalArgumentException("`precision` exceeded maximum `FIXED_PRECISION` ("
                    + FIXED_PRECISION + "), was " + precision);
        }
    }

    /**
     * Checks that a raw value has no digits beyond {@code precision}: it must be a multiple of
     * 10^(9 − precision) ({@code check_fixed_raw_i64}).
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    public static void checkFixedRaw(long raw, int precision) {
        if (precision >= FIXED_PRECISION) {
            return;
        }
        long scale = POWERS_OF_10[FIXED_PRECISION - precision];
        long remainder = raw % scale;
        if (remainder != 0) {
            throw new IllegalArgumentException("Invalid fixed-point raw value " + raw
                    + " for precision " + precision + ": remainder " + remainder
                    + " when divided by scale " + scale + ". Raw value should be a multiple of "
                    + scale + ". This indicates data corruption or incorrect precision/scaling"
                    + " upstream");
        }
    }

    /**
     * Rounds a raw value half away from zero to a multiple of 10^(9 − precision), falling back
     * towards zero if rounding away would overflow ({@code correct_raw_i64}).
     */
    public static long correctRaw(long raw, int precision) {
        if (precision >= FIXED_PRECISION) {
            return raw;
        }
        long scale = POWERS_OF_10[FIXED_PRECISION - precision];
        long halfScale = scale / 2;
        long remainder = raw % scale;
        if (remainder == 0) {
            return raw;
        }
        try {
            if (raw >= 0) {
                return remainder >= halfScale ? Math.addExact(raw, scale - remainder) : raw - remainder;
            }
            return Math.abs(remainder) >= halfScale
                    ? Math.subtractExact(raw, scale + remainder)
                    : raw - remainder;
        } catch (ArithmeticException overflow) {
            return raw - remainder;
        }
    }

    /**
     * Converts a {@code double} at the edge: {@code value × 10^precision} rounded half away from
     * zero, then scaled up to nine decimals ({@code f64_to_fixed_i64}).
     *
     * @throws ArithmeticException if the scaled value overflows
     */
    static long doubleToRaw(double value, int precision) {
        checkFixedPrecision(precision);
        long rounded = (long) roundHalfAwayFromZero(value * POWERS_OF_10[precision]);
        try {
            return Math.multiplyExact(rounded, POWERS_OF_10[FIXED_PRECISION - precision]);
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Overflow when scaling f64 to fixed-point i64");
        }
    }

    /** Rust's {@code f64::round}: half away from zero. */
    static double roundHalfAwayFromZero(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return value;
        }
        double magnitude = Math.abs(value);
        double floor = Math.floor(magnitude);
        double rounded = magnitude - floor >= 0.5 ? floor + 1 : floor;
        return Math.copySign(rounded, value);
    }

    /** A raw value as a {@code double}, for display and the Python boundary only. */
    static double rawToDouble(long raw) {
        return raw / (double) FIXED_SCALAR;
    }

    /**
     * Rust's {@code mantissa_exponent_to_fixed_i128}: rounds {@code mantissa × 10^exponent} to
     * {@code precision} decimals with banker's rounding and returns the raw value at nine
     * decimals. The range checks keep upstream's {@code i128} overflow points.
     *
     * @throws IllegalArgumentException with upstream's message if the precision is invalid or the
     *     result leaves the i128 range
     */
    static BigInteger mantissaExponentToFixed(BigInteger mantissa, int exponent, int precision) {
        checkFixedPrecision(precision);
        int fractionDigits = -exponent;
        BigInteger value = mantissa;
        if (fractionDigits > precision) {
            value = bankersRound(value, fractionDigits - precision);
        }
        int scaleExponent = FIXED_PRECISION - Math.min(fractionDigits, precision);
        if (scaleExponent == 0) {
            return value;
        }
        if (scaleExponent > 38) {
            throw new IllegalArgumentException("Exponent " + exponent + " produces scale factor 10^"
                    + scaleExponent + " which exceeds i128 range");
        }
        BigInteger scaled = value.multiply(BigInteger.TEN.pow(scaleExponent));
        if (scaled.bitLength() > I128_BITS) {
            throw new IllegalArgumentException("Overflow when scaling mantissa to fixed precision");
        }
        return scaled;
    }

    /**
     * {@link #mantissaExponentToFixed} in {@code long} arithmetic, or {@link #NEEDS_WIDE} when a
     * step does not fit. A genuine result of {@code Long.MIN_VALUE} also takes the wide path.
     */
    private static long mantissaExponentToFixedLong(long mantissa, int exponent, int precision) {
        int fractionDigits = -exponent;
        long value = mantissa;
        if (fractionDigits > precision) {
            int excess = fractionDigits - precision;
            if (excess >= POWERS_OF_10.length) {
                return NEEDS_WIDE;
            }
            value = bankersRound(value, excess);
        }
        int scaleExponent = FIXED_PRECISION - Math.min(fractionDigits, precision);
        if (scaleExponent >= POWERS_OF_10.length) {
            return NEEDS_WIDE;
        }
        long scale = POWERS_OF_10[scaleExponent];
        long low = value * scale;
        return Math.multiplyHigh(value, scale) == low >> 63 ? low : NEEDS_WIDE;
    }

    /**
     * Rust's {@code mantissa_exponent_to_raw_checked} for a {@code long} raw type: converts, then
     * requires the result to fit. Falls back to {@link BigInteger} when a step overflows a
     * {@code long}, and for every error.
     */
    static long mantissaExponentToRaw(long mantissa, int exponent, int precision,
            String context, String rawTypeName, String valueTypeName, boolean unsigned) {
        checkFixedPrecision(precision);
        if (mantissa == 0) {
            return 0;
        }
        long raw = mantissaExponentToFixedLong(mantissa, exponent, precision);
        if (raw != NEEDS_WIDE && !(unsigned && raw < 0)) {
            return raw;
        }
        return mantissaExponentToRaw(BigInteger.valueOf(mantissa), exponent, precision, context,
                rawTypeName, valueTypeName, unsigned);
    }

    /** As the {@code long} overload, for a mantissa of any i128 size. */
    static long mantissaExponentToRaw(BigInteger mantissa, int exponent, int precision,
            String context, String rawTypeName, String valueTypeName, boolean unsigned) {
        checkFixedPrecision(precision);
        if (mantissa.signum() == 0) {
            return 0;
        }
        BigInteger raw;
        try {
            raw = mantissaExponentToFixed(mantissa, exponent, precision);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Overflow in " + context + " (mantissa="
                    + mantissa + ", exponent=" + exponent + ", precision=" + precision + ")", e);
        }
        if (!fitsLong(raw) || (unsigned && raw.signum() < 0)) {
            throw new IllegalArgumentException(
                    "Raw value " + raw + " exceeds " + rawTypeName + " range for " + valueTypeName);
        }
        return raw.longValue();
    }

    static boolean fitsLong(BigInteger value) {
        return value.bitLength() < Long.SIZE;
    }

    /** The signed mantissa of a {@link Decimal}, as rust_decimal's {@code mantissa()}. */
    static BigInteger mantissaOf(Decimal value) {
        long low = (value.lo() & 0xFFFF_FFFFL) | ((long) value.mid() << 32);
        BigInteger magnitude;
        if (value.hi() == 0 && low >= 0) {
            magnitude = BigInteger.valueOf(low);
        } else {
            magnitude = BigInteger.valueOf(value.hi() & 0xFFFF_FFFFL).shiftLeft(32)
                    .or(BigInteger.valueOf(low >>> 32)).shiftLeft(32)
                    .or(BigInteger.valueOf(low & 0xFFFF_FFFFL));
        }
        return value.isSignNegative() ? magnitude.negate() : magnitude;
    }

    /** Checks Rust's {@code i8} range for an exponent. */
    static int checkExponent(int exponent) {
        if (exponent < Byte.MIN_VALUE || exponent > Byte.MAX_VALUE) {
            throw new IllegalArgumentException("out of range integral type conversion attempted");
        }
        return exponent;
    }

    /**
     * A parsed decimal string: the signed mantissa and the number of fractional digits.
     *
     * @param small the mantissa when {@code wide} is null, otherwise zero
     * @param wide the mantissa when it does not fit a {@code long}, otherwise null
     * @param precision the number of fractional digits
     */
    record Mantissa(long small, @Nullable BigInteger wide, int precision) {

        static Mantissa of(BigInteger value, int precision) {
            return fitsLong(value)
                    ? new Mantissa(value.longValue(), null, precision)
                    : new Mantissa(0, value, precision);
        }

        BigInteger value() {
            return wide != null ? wide : BigInteger.valueOf(small);
        }

        int signum() {
            return wide != null ? wide.signum() : Long.signum(small);
        }

        /** {@link FixedPoint#mantissaExponentToRaw} with this mantissa. */
        long toRaw(int exponent, int targetPrecision, String context, String rawTypeName,
                String valueTypeName, boolean unsigned) {
            return wide != null
                    ? mantissaExponentToRaw(wide, exponent, targetPrecision, context, rawTypeName,
                            valueTypeName, unsigned)
                    : mantissaExponentToRaw(small, exponent, targetPrecision, context, rawTypeName,
                            valueTypeName, unsigned);
        }
    }

    /**
     * Rust's {@code parse_decimal_mantissa}: an optional sign, digits, and an optional point and
     * fraction, read exactly into an i128 mantissa.
     *
     * @throws IllegalArgumentException with upstream's message if the string is malformed
     */
    static Mantissa parseDecimalMantissa(String value) {
        boolean negative = value.startsWith("-");
        String unsigned = negative ? value.substring(1) : value;
        if (!negative && unsigned.startsWith("+")) {
            unsigned = unsigned.substring(1);
        }
        int point = unsigned.indexOf('.');
        String whole = point < 0 ? unsigned : unsigned.substring(0, point);
        String fraction = point < 0 ? "" : unsigned.substring(point + 1);
        String digits = whole + fraction;
        // Rust measures UTF-8 bytes; any non-ASCII byte is invalid on both paths.
        int length = utf8Length(whole) + utf8Length(fraction);
        boolean shortForm = length <= 19;
        if (length == 0 || (!shortForm && !allAsciiDigits(digits))) {
            throw new IllegalArgumentException("Invalid decimal value '" + value + "'");
        }
        int precision = utf8Length(fraction);
        if (precision > 255) {
            throw new IllegalArgumentException(
                    "Decimal value '" + value + "' has too many fractional digits");
        }
        if (shortForm && !allAsciiDigits(digits)) {
            throw new IllegalArgumentException("Invalid decimal value '" + value + "'");
        }
        int start = 0;
        while (start < digits.length() && digits.charAt(start) == '0') {
            start++;
        }
        int significant = digits.length() - start;
        if (significant < POWERS_OF_10.length) {
            long mantissa = 0;
            for (int i = start; i < digits.length(); i++) {
                mantissa = mantissa * 10 + (digits.charAt(i) - '0');
            }
            return new Mantissa(negative ? -mantissa : mantissa, null, precision);
        }
        // i128 holds at most 39 digits; checking first keeps very long input cheap.
        BigInteger mantissa = significant > 39 ? null : new BigInteger(digits.substring(start));
        if (mantissa != null && negative) {
            mantissa = mantissa.negate();
        }
        if (mantissa == null || mantissa.bitLength() > I128_BITS) {
            throw new IllegalArgumentException("Decimal value '" + value + "' exceeds i128 range");
        }
        return Mantissa.of(mantissa, precision);
    }

    private static boolean allAsciiDigits(String digits) {
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static int utf8Length(String text) {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes += 1;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c)) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /** Rust's {@code remove_underscores}. */
    static String removeUnderscores(String value) {
        return value.indexOf('_') < 0 ? value : value.replace("_", "");
    }

    /** Whether {@code value} uses scientific notation, as upstream decides it. */
    static boolean isScientific(String value) {
        return value.indexOf('e') >= 0 || value.indexOf('E') >= 0;
    }

    /**
     * Rust's {@code format_scaled_i128}: a raw value already divided down to {@code precision}
     * decimals, printed with exactly that many fractional digits.
     */
    static String formatScaled(long rawAtPrecision, int precision) {
        String sign = rawAtPrecision < 0 ? "-" : "";
        // Long.MIN_VALUE has no positive counterpart; its magnitude prints as unsigned.
        long magnitude = rawAtPrecision < 0 ? -rawAtPrecision : rawAtPrecision;
        if (precision == 0) {
            return sign + Long.toUnsignedString(magnitude);
        }
        long scale = POWERS_OF_10[precision];
        String fraction = Long.toUnsignedString(Long.remainderUnsigned(magnitude, scale));
        return sign + Long.toUnsignedString(Long.divideUnsigned(magnitude, scale)) + "."
                + "0".repeat(precision - fraction.length()) + fraction;
    }

    /**
     * Rust's {@code min_increment_precision}: the fewest decimals that still show the value's
     * smallest non-zero digit, given its magnitude at {@code precision} decimals.
     */
    static int minIncrementPrecision(long magnitudeAtPrecision, int precision) {
        long fraction = Long.remainderUnsigned(magnitudeAtPrecision, POWERS_OF_10[precision]);
        if (fraction == 0) {
            return precision;
        }
        int result = precision;
        while (fraction % 10 == 0) {
            fraction /= 10;
            result--;
        }
        return result;
    }

    /**
     * Rust's {@code checked_mul_div_raw} for non-negative raws: {@code lhs × rhs ÷ scalar}, split
     * into whole and fractional parts so the product cannot overflow in the middle.
     *
     * @return the result, or −1 if it overflows
     */
    static long checkedMulDiv(long lhs, long rhs, long scalar) {
        long lhsWhole = lhs / scalar;
        long lhsRemainder = lhs % scalar;
        long rhsWhole = rhs / scalar;
        long rhsRemainder = rhs % scalar;
        try {
            long whole = Math.multiplyExact(lhsWhole, rhs);
            long mixed = Math.multiplyExact(lhsRemainder, rhsWhole);
            long fractional = Math.multiplyExact(lhsRemainder, rhsRemainder) / scalar;
            return Math.addExact(Math.addExact(whole, mixed), fractional);
        } catch (ArithmeticException overflow) {
            return -1;
        }
    }

    /** A raw value divided down to its declared precision, truncating towards zero. */
    static long rawAtPrecision(long raw, int precision) {
        return raw / POWERS_OF_10[FIXED_PRECISION - Math.min(precision, FIXED_PRECISION)];
    }

    /** Rust's {@code scaled_raw_to_decimal} for raw values that fit a {@code long}. */
    static Decimal scaledRawToDecimal(long rawAtPrecision, int precision) {
        return Decimal.of(rawAtPrecision, precision);
    }

    /**
     * {@code nautilus_core::string::formatting::separate_with}: groups the integer part, after an
     * optional minus sign and before the first point, in threes.
     */
    static String separateWithUnderscores(String text) {
        boolean negative = text.startsWith("-");
        String digits = negative ? text.substring(1) : text;
        int point = digits.indexOf('.');
        String integer = point < 0 ? digits : digits.substring(0, point);
        StringBuilder out = new StringBuilder(text.length() + integer.length() / 3);
        if (negative) {
            out.append('-');
        }
        int count = integer.codePointCount(0, integer.length());
        int index = 0;
        for (int i = 0; i < integer.length(); ) {
            int c = integer.codePointAt(i);
            if (index > 0 && (count - index) % 3 == 0) {
                out.append('_');
            }
            out.appendCodePoint(c);
            i += Character.charCount(c);
            index++;
        }
        return out.append(digits, integer.length(), digits.length()).toString();
    }

    /**
     * Rust's {@code bankers_round(mantissa, excess)}: drops {@code excess} decimal digits, rounding
     * half to even.
     */
    static BigInteger bankersRound(BigInteger mantissa, int excess) {
        if (excess == 0) {
            return mantissa;
        }
        if (excess >= 39) {
            return BigInteger.ZERO;
        }
        BigInteger divisor = BigInteger.TEN.pow(excess);
        BigInteger[] parts = mantissa.divideAndRemainder(divisor);
        int half = parts[1].abs().shiftLeft(1).compareTo(divisor);
        boolean roundAway = half > 0 || (half == 0 && parts[0].testBit(0));
        return roundAway ? parts[0].add(BigInteger.valueOf(mantissa.signum())) : parts[0];
    }

    /** {@link #bankersRound(BigInteger, int)} for {@code excess} from 0 to 18. */
    static long bankersRound(long mantissa, int excess) {
        if (excess == 0) {
            return mantissa;
        }
        long divisor = POWERS_OF_10[excess];
        long quotient = mantissa / divisor;
        long remainder = Math.abs(mantissa % divisor);
        long half = divisor / 2;
        boolean roundAway = remainder > half || (remainder == half && (quotient & 1) != 0);
        return roundAway ? quotient + Long.signum(mantissa) : quotient;
    }
}
