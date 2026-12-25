// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//  Arithmetic ported from rust_decimal 1.43.0 (src/ops/{add,mul,div,cmp,common}.rs, src/decimal.rs),
//  Copyright (c) 2016 Paul Mason, MIT License. See NOTICE.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import org.jspecify.annotations.Nullable;

/**
 * A decimal number with a 96-bit unsigned mantissa, a sign and a scale of 0 to 28, giving the
 * same results as {@code rust_decimal} 1.43.0, which NautilusTrader uses for average prices,
 * notional values and PnL (ADR 0004).
 *
 * <p>Results match {@code rust_decimal} exactly, including its rounding when a result does not
 * fit (banker's rounding with a sticky bit), the number of digits a quotient keeps, and the
 * trailing zeros a quotient strips. Operations that fit in 64 bits take a {@code long} fast
 * path; the rest use small scratch arrays of 32-bit limbs, as {@code rust_decimal} does.
 *
 * <p>Equality and ordering are numeric: {@code 1.50} equals {@code 1.5}, and {@code -0} equals
 * {@code 0}. {@link #toString()} keeps the scale and the sign, as {@code rust_decimal}'s
 * {@code Display} does.
 *
 * <p>Deliberate difference: {@link #parse(String)} accepts only values that fit exactly. It does
 * not round long inputs as {@code rust_decimal::from_str} does.
 */
public final class Decimal implements Comparable<Decimal> {

    /** The largest scale (number of fractional digits) a {@code Decimal} can hold. */
    public static final int MAX_SCALE = 28;

    private static final int SIGN_MASK = 0x8000_0000;
    private static final int SCALE_SHIFT = 16;
    private static final int SCALE_MASK = 0x00FF_0000;
    private static final long M32 = 0xFFFF_FFFFL;
    private static final int[] POW10 = {
        1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000,
    };
    // 10^0 .. 10^19; 10^19 does not fit a signed long, so read the last entry as unsigned.
    private static final long[] POW10_LONG = new long[20];

    // Largest values that do not overflow 96 bits when multiplied by 10^(index + 1)
    // (rust_decimal ops/common.rs POWER_OVERFLOW_VALUES), as {lo, mid, hi}.
    private static final int[][] POWER_OVERFLOW_VALUES = {
        {(int) 2576980377L, (int) 2576980377L, 429496729},
        {687194767, (int) 4123168604L, 42949672},
        {(int) 2645699854L, 1271310319, 4294967},
        {694066715, (int) 3133608139L, 429496},
        {(int) 2216890319L, (int) 2890341191L, 42949},
        {(int) 2369172679L, (int) 4154504685L, 4294},
        {(int) 4102387834L, 2133437386, 429},
        {410238783, (int) 4078814305L, 42},
    };

    static {
        long p = 1;
        for (int i = 0; i < POW10_LONG.length; i++) {
            POW10_LONG[i] = p;
            p *= 10;
        }
    }

    public static final Decimal ZERO = new Decimal(0, 0, 0, 0);
    public static final Decimal ONE = new Decimal(1, 0, 0, 0);
    public static final Decimal NEGATIVE_ONE = new Decimal(1, 0, 0, SIGN_MASK);
    /** 79,228,162,514,264,337,593,543,950,335. */
    public static final Decimal MAX = new Decimal(-1, -1, -1, 0);
    /** −79,228,162,514,264,337,593,543,950,335. */
    public static final Decimal MIN = new Decimal(-1, -1, -1, SIGN_MASK);

    /** Rounding strategies, named as in {@code rust_decimal::RoundingStrategy}. */
    public enum RoundingStrategy {
        MIDPOINT_NEAREST_EVEN,
        MIDPOINT_AWAY_FROM_ZERO,
        MIDPOINT_TOWARD_ZERO,
        TO_ZERO,
        AWAY_FROM_ZERO,
        TO_NEGATIVE_INFINITY,
        TO_POSITIVE_INFINITY,
    }

    private final int lo;
    private final int mid;
    private final int hi;
    private final int flags;

    private Decimal(int lo, int mid, int hi, int flags) {
        this.lo = lo;
        this.mid = mid;
        this.hi = hi;
        this.flags = flags;
    }

    private static int flags(boolean negative, int scale) {
        return (scale << SCALE_SHIFT) | (negative ? SIGN_MASK : 0);
    }

    /** {@code rust_decimal::Decimal::from_parts}: a zero result is always positive. */
    private static Decimal fromParts(int lo, int mid, int hi, boolean negative, int scale) {
        boolean zero = (lo | mid | hi) == 0;
        return new Decimal(lo, mid, hi, flags(negative && !zero, scale));
    }

    /**
     * Returns {@code unscaled × 10^−scale}, as {@code rust_decimal::Decimal::new}.
     *
     * @throws IllegalArgumentException if {@code scale} is outside 0..28
     */
    public static Decimal of(long unscaled, int scale) {
        checkScale(scale);
        boolean negative = unscaled < 0;
        long magnitude = negative ? -unscaled : unscaled; // Long.MIN_VALUE stays correct unsigned
        return fromParts((int) magnitude, (int) (magnitude >>> 32), 0, negative, scale);
    }

    /** Returns the integer {@code value} with scale 0. */
    public static Decimal of(long value) {
        return of(value, 0);
    }

    /**
     * Returns {@code (negative ? −1 : 1) × (hi·2^64 + mid·2^32 + lo) × 10^−scale}, with the limbs
     * read as unsigned 32-bit values.
     */
    public static Decimal ofParts(int lo, int mid, int hi, boolean negative, int scale) {
        checkScale(scale);
        return fromParts(lo, mid, hi, negative, scale);
    }

    private static void checkScale(int scale) {
        if (scale < 0 || scale > MAX_SCALE) {
            throw new IllegalArgumentException(
                    "`scale` must be in range [0, 28], was " + scale);
        }
    }

    /**
     * Parses a plain decimal string such as {@code "-12.3400"}: an optional sign, digits, an
     * optional point and fractional digits. Underscores between digits are ignored. The scale is
     * the number of fractional digits.
     *
     * @throws NumberFormatException if the string is malformed, has more than 28 fractional
     *     digits, or its mantissa does not fit in 96 bits
     */
    public static Decimal parse(String value) {
        int i = 0;
        int length = value.length();
        boolean negative = false;
        if (i < length && (value.charAt(i) == '-' || value.charAt(i) == '+')) {
            negative = value.charAt(i) == '-';
            i++;
        }
        int[] mantissa = new int[4];
        int digits = 0;
        int scale = 0;
        boolean point = false;
        for (; i < length; i++) {
            char c = value.charAt(i);
            if (c == '_') {
                continue;
            }
            if (c == '.') {
                if (point) {
                    throw new NumberFormatException("Invalid decimal: two decimal points: " + value);
                }
                point = true;
                continue;
            }
            if (c < '0' || c > '9') {
                throw new NumberFormatException("Invalid decimal: unknown character: " + value);
            }
            mulAdd(mantissa, 10, c - '0');
            if (mantissa[3] != 0) {
                throw new NumberFormatException("Invalid decimal: overflow: " + value);
            }
            digits++;
            if (point) {
                scale++;
            }
        }
        if (digits == 0) {
            throw new NumberFormatException("Invalid decimal: no digits: " + value);
        }
        if (scale > MAX_SCALE) {
            throw new NumberFormatException(
                    "Invalid decimal: more than 28 fractional digits: " + value);
        }
        return fromParts(mantissa[0], mantissa[1], mantissa[2], negative, scale);
    }

    /**
     * Parses scientific notation such as {@code "1.5e3"} or {@code "5E-3"}, as rust_decimal's
     * {@code Decimal::from_scientific} does. A negative exponent raises the scale. A positive
     * exponent lowers it, or multiplies the mantissa by ten when the scale runs out; the result is
     * then normalized. The base is parsed by {@link #parse}, which rejects inputs that rust_decimal
     * would round.
     *
     * @throws NumberFormatException with rust_decimal's message if the string is malformed or
     *     the result does not fit
     */
    public static Decimal parseScientific(String value) {
        int e = indexOfExponent(value);
        if (e < 0) {
            throw new NumberFormatException("Failed to parse");
        }
        Decimal base = parse(value.substring(0, e));
        String exponent = value.substring(e + 1);
        int scale = base.scale();
        if (exponent.startsWith("-")) {
            long exp = parseU32(exponent.substring(1));
            if (exp > MAX_SCALE) {
                throw scaleExceeds(exp);
            }
            return base.withScale(scale + exp);
        }
        long exp = parseU32(exponent);
        if (exp <= scale) {
            return base.withScale(scale - exp);
        }
        if (exp > MAX_SCALE) {
            throw scaleExceeds(exp);
        }
        Decimal result = base;
        long remaining = exp;
        while (remaining > 0) {
            // rust_decimal BIG_POWERS_10 holds 10^1 to 10^19.
            int step = (int) Math.min(remaining, 19);
            remaining -= step;
            Decimal power = Decimal.ofParts(
                    (int) POW10_LONG[step], (int) (POW10_LONG[step] >>> 32), 0, false, 0);
            Decimal product = result.checkedMultiply(power);
            if (product == null) {
                throw new NumberFormatException(
                        "Number exceeds maximum value that can be represented.");
            }
            result = product;
        }
        return result.normalize();
    }

    private static int indexOfExponent(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == 'e' || c == 'E') {
                return i;
            }
        }
        return -1;
    }

    /** Rust's {@code u32::from_str}: digits with an optional leading {@code +}. */
    private static long parseU32(String text) {
        String digits = text.startsWith("+") ? text.substring(1) : text;
        if (digits.isEmpty() || digits.length() > 10) {
            throw new NumberFormatException("Failed to parse");
        }
        long value = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                throw new NumberFormatException("Failed to parse");
            }
            value = value * 10 + (c - '0');
        }
        if (value > 0xFFFF_FFFFL) {
            throw new NumberFormatException("Failed to parse");
        }
        return value;
    }

    private static NumberFormatException scaleExceeds(long scale) {
        return new NumberFormatException(
                "Scale exceeds the maximum precision allowed: " + scale + " > " + MAX_SCALE);
    }

    /** rust_decimal's {@code set_scale}: the same mantissa and sign at another scale. */
    private Decimal withScale(long scale) {
        if (scale > MAX_SCALE) {
            throw scaleExceeds(scale);
        }
        return new Decimal(lo, mid, hi, flags(isSignNegative(), (int) scale));
    }

    // ---------------------------------------------------------------------------------------------
    // Accessors
    // ---------------------------------------------------------------------------------------------

    /** The number of fractional digits, 0 to 28. */
    public int scale() {
        return (flags & SCALE_MASK) >>> SCALE_SHIFT;
    }

    /** Whether the sign bit is set. True for negative values, and for a negative zero. */
    public boolean isSignNegative() {
        return flags < 0;
    }

    public boolean isZero() {
        return (lo | mid | hi) == 0;
    }

    /** −1, 0 or 1. */
    public int signum() {
        if (isZero()) {
            return 0;
        }
        return isSignNegative() ? -1 : 1;
    }

    /** The low 32 bits of the mantissa, unsigned. */
    public int lo() {
        return lo;
    }

    /** The middle 32 bits of the mantissa, unsigned. */
    public int mid() {
        return mid;
    }

    /** The high 32 bits of the mantissa, unsigned. */
    public int hi() {
        return hi;
    }

    /** Whether the mantissa fits in 63 bits. */
    private boolean fitsLong() {
        return hi == 0 && mid >= 0;
    }

    private long low64() {
        return ((long) mid << 32) | (lo & M32);
    }

    /**
     * Returns the signed mantissa as a {@code long}.
     *
     * @throws ArithmeticException if the mantissa does not fit in 63 bits
     */
    public long unscaledValueExact() {
        if (!fitsLong()) {
            throw new ArithmeticException("Decimal mantissa does not fit in a long: " + this);
        }
        long magnitude = low64();
        return isSignNegative() ? -magnitude : magnitude;
    }

    // ---------------------------------------------------------------------------------------------
    // Sign
    // ---------------------------------------------------------------------------------------------

    /** Flips the sign bit, as {@code rust_decimal}'s {@code Neg} does (so {@code -0} is possible). */
    public Decimal negate() {
        return new Decimal(lo, mid, hi, flags ^ SIGN_MASK);
    }

    public Decimal abs() {
        return isSignNegative() ? new Decimal(lo, mid, hi, flags & ~SIGN_MASK) : this;
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    /**
     * Returns the sum.
     *
     * @throws ArithmeticException on overflow
     */
    public Decimal add(Decimal other) {
        return orThrow(checkedAdd(other), "addition");
    }

    /**
     * Returns the difference.
     *
     * @throws ArithmeticException on overflow
     */
    public Decimal subtract(Decimal other) {
        return orThrow(checkedSubtract(other), "subtraction");
    }

    /**
     * Returns the product.
     *
     * @throws ArithmeticException on overflow
     */
    public Decimal multiply(Decimal other) {
        return orThrow(checkedMultiply(other), "multiplication");
    }

    /**
     * Returns the quotient.
     *
     * @throws ArithmeticException on overflow or division by zero
     */
    public Decimal divide(Decimal other) {
        if (other.isZero()) {
            throw new ArithmeticException("Division by zero");
        }
        return orThrow(checkedDivide(other), "division");
    }

    private static Decimal orThrow(@Nullable Decimal result, String operation) {
        if (result == null) {
            throw new ArithmeticException("Decimal overflow in " + operation);
        }
        return result;
    }

    /** Returns the sum, or {@code null} on overflow. */
    public @Nullable Decimal checkedAdd(Decimal other) {
        return addSub(this, other, false);
    }

    /** Returns the difference, or {@code null} on overflow. */
    public @Nullable Decimal checkedSubtract(Decimal other) {
        return addSub(this, other, true);
    }

    /** Returns the product, or {@code null} on overflow. */
    public @Nullable Decimal checkedMultiply(Decimal other) {
        return mul(this, other);
    }

    /** Returns the quotient, or {@code null} on overflow or division by zero. */
    public @Nullable Decimal checkedDivide(Decimal other) {
        return div(this, other);
    }

    /** The sum, or {@link #MAX} or {@link #MIN} on overflow, chosen by this value's sign. */
    public Decimal saturatingAdd(Decimal other) {
        Decimal result = checkedAdd(other);
        if (result != null) {
            return result;
        }
        return isSignNegative() ? MIN : MAX;
    }

    /** The difference, or {@link #MAX} or {@link #MIN} on overflow, chosen by this value's sign. */
    public Decimal saturatingSubtract(Decimal other) {
        Decimal result = checkedSubtract(other);
        if (result != null) {
            return result;
        }
        return isSignNegative() ? MIN : MAX;
    }

    /** The product, or {@link #MAX} if the signs agree and {@link #MIN} if not, on overflow. */
    public Decimal saturatingMultiply(Decimal other) {
        Decimal result = checkedMultiply(other);
        if (result != null) {
            return result;
        }
        return isSignNegative() == other.isSignNegative() ? MAX : MIN;
    }

    // rust_decimal ops/add.rs add_sub_internal, by its results: an exact sum at the larger scale,
    // rounded by Buf24::rescale when it does not fit in 96 bits.
    private static @Nullable Decimal addSub(Decimal d1, Decimal d2, boolean subtract) {
        if (d1.isZero()) {
            if (subtract && !d2.isZero()) {
                return d2.negate();
            }
            return d2;
        }
        if (d2.isZero()) {
            return d1;
        }
        boolean negative2 = d2.isSignNegative() ^ subtract;
        int s1 = d1.scale();
        int s2 = d2.scale();
        int scale = Math.max(s1, s2);

        if (d1.fitsLong() && d2.fitsLong() && Math.abs(s1 - s2) <= 18) {
            try {
                long a = s1 == scale ? d1.low64() : Math.multiplyExact(d1.low64(), POW10_LONG[scale - s1]);
                long b = s2 == scale ? d2.low64() : Math.multiplyExact(d2.low64(), POW10_LONG[scale - s2]);
                long sum = Math.addExact(
                        d1.isSignNegative() ? -a : a, negative2 ? -b : b);
                boolean negative = sum < 0;
                long magnitude = negative ? -sum : sum;
                if (magnitude >= 0) {
                    return fromParts((int) magnitude, (int) (magnitude >>> 32), 0, negative, scale);
                }
            } catch (ArithmeticException overflow) {
                // Fall through to the wide path.
            }
        }

        int[] a = new int[6];
        int[] b = new int[6];
        load(d1, a);
        load(d2, b);
        scaleUp(a, scale - s1);
        scaleUp(b, scale - s2);
        boolean negative;
        if (d1.isSignNegative() == negative2) {
            addInPlace(a, b);
            negative = d1.isSignNegative();
        } else if (compare(a, b) >= 0) {
            subInPlace(a, b);
            negative = d1.isSignNegative();
        } else {
            subInPlace(b, a);
            a = b;
            negative = negative2;
        }
        int upper = upperWord(a);
        if (upper > 2) {
            scale = rescale(a, upper, scale);
            if (scale < 0) {
                return null;
            }
        }
        return fromParts(a[0], a[1], a[2], negative, scale);
    }

    // rust_decimal ops/mul.rs mul_impl.
    private static @Nullable Decimal mul(Decimal d1, Decimal d2) {
        if (d1.isZero() || d2.isZero()) {
            return ZERO;
        }
        int scale = d1.scale() + d2.scale();
        boolean negative = d1.isSignNegative() ^ d2.isSignNegative();

        if ((d1.hi | d2.hi | d1.mid | d2.mid) == 0) {
            // Both mantissas fit in 32 bits.
            long product = (d1.lo & M32) * (d2.lo & M32);
            if (scale > MAX_SCALE) {
                if (scale > MAX_SCALE + 19) {
                    return ZERO;
                }
                long power = POW10_LONG[scale - MAX_SCALE];
                long quotient = Long.divideUnsigned(product, power);
                long remainder = product - quotient * power;
                long half = power >>> 1;
                if (Long.compareUnsigned(remainder, half) >= 0
                        && (Long.compareUnsigned(remainder, half) > 0 || (quotient & 1) != 0)) {
                    quotient++;
                }
                product = quotient;
                scale = MAX_SCALE;
            }
            return fromParts((int) product, (int) (product >>> 32), 0, negative, scale);
        }

        if (d1.hi == 0 && d2.hi == 0 && scale <= MAX_SCALE) {
            long a = d1.low64();
            long b = d2.low64();
            long high = Math.unsignedMultiplyHigh(a, b);
            if (high >>> 32 == 0) {
                long low = a * b;
                return new Decimal((int) low, (int) (low >>> 32), (int) high, flags(negative, scale));
            }
        }

        int[] product = new int[6];
        int[] x = {d1.lo, d1.mid, d1.hi};
        int[] y = {d2.lo, d2.mid, d2.hi};
        for (int i = 0; i < 3; i++) {
            long carry = 0;
            long xi = x[i] & M32;
            for (int j = 0; j < 3; j++) {
                long t = xi * (y[j] & M32) + (product[i + j] & M32) + carry;
                product[i + j] = (int) t;
                carry = t >>> 32;
            }
            product[i + 3] = (int) carry;
        }
        // finish_mul keeps the sign even when rounding leaves zero.
        int upper = upperWord(product);
        if (upper > 2 || scale > MAX_SCALE) {
            scale = rescale(product, upper, scale);
            if (scale < 0) {
                return null;
            }
        }
        return new Decimal(product[0], product[1], product[2], flags(negative, scale));
    }

    // rust_decimal ops/div.rs div_impl and div_remainder_{32,64,96}, which share one loop: grow
    // the quotient by the largest power of ten that keeps it in 96 bits, then round the rest.
    private static @Nullable Decimal div(Decimal dividend, Decimal divisor) {
        if (divisor.isZero()) {
            return null;
        }
        if (dividend.isZero()) {
            return ZERO;
        }
        int scale = dividend.scale() - divisor.scale();
        boolean negative = dividend.isSignNegative() ^ divisor.isSignNegative();

        Divider divider = new Divider(divisor.lo, divisor.mid, divisor.hi);
        // q: the 96-bit quotient; r: the remainder, with room for remainder × 10^9.
        int[] q = new int[4];
        int[] r = {dividend.lo, dividend.mid, dividend.hi, 0};
        divider.divide(r, q);
        q[3] = 0;

        boolean requireUnscale = false;
        if (!divider.remainderIsZero(r) || scale < 0) {
            int powerScale = 0;
            int[] step = new int[4];
            while (true) {
                if (divider.remainderIsZero(r)) {
                    if (scale >= 0) {
                        break;
                    }
                    powerScale = Math.min(9, -scale);
                } else {
                    requireUnscale = true;
                    boolean willOverflow;
                    if (scale == MAX_SCALE) {
                        willOverflow = true;
                    } else {
                        powerScale = findScale(q, scale);
                        if (powerScale < 0) {
                            return null;
                        }
                        willOverflow = powerScale == 0;
                    }
                    if (willOverflow) {
                        // Round half to even on the remainder: compare 2r with the divisor.
                        int order = divider.compareTwiceRemainder(r);
                        if (order > 0 || (order == 0 && (q[0] & 1) != 0)) {
                            scale = roundUp(q, scale);
                            if (scale < 0) {
                                return null;
                            }
                        }
                        break;
                    }
                }

                int power = POW10[powerScale];
                scale += powerScale;
                if (mulAdd96(q, power) != 0) {
                    return null;
                }
                mulAdd(r, power, 0);
                divider.divide(r, step);
                if (add32(q, step[0])) {
                    scale = unscaleFromOverflow(q, scale, !divider.remainderIsZero(r));
                    if (scale < 0) {
                        return null;
                    }
                    break;
                }
            }
        }
        if (requireUnscale) {
            scale = unscale(q, scale);
        }
        return fromParts(q[0], q[1], q[2], negative, scale);
    }

    /** {@code value[0..3) = value × multiplier}; returns the carry out of 96 bits. */
    private static int mulAdd96(int[] value, int multiplier) {
        long carry = 0;
        long m = multiplier & M32;
        for (int i = 0; i < 3; i++) {
            long t = (value[i] & M32) * m + carry;
            value[i] = (int) t;
            carry = t >>> 32;
        }
        return (int) carry;
    }

    /**
     * Long division by one fixed divisor of up to 96 bits (Knuth, Algorithm D, as in Hacker's
     * Delight {@code divmnu}), normalized once and reused for every step of a quotient. Works on
     * dividends of up to four limbs, in place: {@link #divide} leaves the remainder in the
     * dividend's array.
     */
    private static final class Divider {
        private final int n;
        private final int shift;
        private final int[] vn = new int[3];
        private final int[] divisor;
        private final int[] un = new int[5];

        Divider(int lo, int mid, int hi) {
            divisor = new int[] {lo, mid, hi};
            int length = hi != 0 ? 3 : mid != 0 ? 2 : 1;
            n = length;
            shift = Integer.numberOfLeadingZeros(divisor[n - 1]);
            for (int i = n - 1; i > 0; i--) {
                vn[i] = (int) (((divisor[i] & M32) << shift) | ((divisor[i - 1] & M32) >>> (32 - shift)));
            }
            vn[0] = divisor[0] << shift;
        }

        boolean remainderIsZero(int[] r) {
            return (r[0] | r[1] | r[2] | r[3]) == 0;
        }

        /** Compares 2 × remainder with the divisor. */
        int compareTwiceRemainder(int[] r) {
            // r < divisor < 2^96, so 2r fits in 97 bits.
            int top = r[2] >>> 31;
            if (top != 0) {
                return 1;
            }
            for (int i = 2; i >= 0; i--) {
                int twice = (r[i] << 1) | (i > 0 ? r[i - 1] >>> 31 : 0);
                if (twice != divisor[i]) {
                    return Integer.compareUnsigned(twice, divisor[i]);
                }
            }
            return 0;
        }

        /** {@code quotient = u / divisor} and {@code u = u % divisor}, for a four-limb {@code u}. */
        void divide(int[] u, int[] quotient) {
            quotient[0] = 0;
            quotient[1] = 0;
            quotient[2] = 0;
            quotient[3] = 0;
            int m = 4;
            while (m > 0 && u[m - 1] == 0) {
                m--;
            }
            if (m < n) {
                return; // quotient 0, remainder u
            }
            if (n == 1) {
                long d = divisor[0] & M32;
                long k = 0;
                for (int j = m - 1; j >= 0; j--) {
                    long num = (k << 32) | (u[j] & M32);
                    quotient[j] = (int) Long.divideUnsigned(num, d);
                    k = Long.remainderUnsigned(num, d);
                    u[j] = 0;
                }
                u[0] = (int) k;
                return;
            }
            int s = shift;
            un[m] = (int) ((u[m - 1] & M32) >>> (32 - s));
            for (int i = m - 1; i > 0; i--) {
                un[i] = (int) (((u[i] & M32) << s) | ((u[i - 1] & M32) >>> (32 - s)));
            }
            un[0] = u[0] << s;

            long vTop = vn[n - 1] & M32;
            long vNext = vn[n - 2] & M32;
            for (int j = m - n; j >= 0; j--) {
                long num = ((un[j + n] & M32) << 32) | (un[j + n - 1] & M32);
                long qhat = Long.divideUnsigned(num, vTop);
                long rhat = Long.remainderUnsigned(num, vTop);
                while (qhat >= (1L << 32)
                        || Long.compareUnsigned(qhat * vNext, (rhat << 32) | (un[j + n - 2] & M32)) > 0) {
                    qhat--;
                    rhat += vTop;
                    if (rhat >= (1L << 32)) {
                        break;
                    }
                }
                long k = 0;
                long t;
                for (int i = 0; i < n; i++) {
                    long p = qhat * (vn[i] & M32);
                    t = (un[i + j] & M32) - k - (p & M32);
                    un[i + j] = (int) t;
                    k = (p >>> 32) - (t >> 32);
                }
                t = (un[j + n] & M32) - k;
                un[j + n] = (int) t;
                quotient[j] = (int) qhat;
                if (t < 0) {
                    quotient[j]--;
                    k = 0;
                    for (int i = 0; i < n; i++) {
                        t = (un[i + j] & M32) + (vn[i] & M32) + k;
                        un[i + j] = (int) t;
                        k = t >>> 32;
                    }
                    un[j + n] = (int) ((un[j + n] & M32) + k);
                }
            }
            u[0] = 0;
            u[1] = 0;
            u[2] = 0;
            u[3] = 0;
            for (int i = 0; i < n - 1; i++) {
                u[i] = (int) (((un[i] & M32) >>> s) | ((un[i + 1] & M32) << (32 - s)));
            }
            u[n - 1] = (int) ((un[n - 1] & M32) >>> s);
            for (int i = 0; i <= m; i++) {
                un[i] = 0;
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rounding
    // ---------------------------------------------------------------------------------------------

    /** Banker's rounding to {@code dp} decimal places. */
    public Decimal roundDp(int dp) {
        return roundDp(dp, RoundingStrategy.MIDPOINT_NEAREST_EVEN);
    }

    /**
     * Rounds to {@code dp} decimal places, as {@code rust_decimal}'s
     * {@code round_dp_with_strategy}. A value with {@code dp} or fewer decimal places is returned
     * unchanged.
     */
    public Decimal roundDp(int dp, RoundingStrategy strategy) {
        if (dp < 0) {
            throw new IllegalArgumentException("`dp` must be non-negative, was " + dp);
        }
        int oldScale = scale();
        if (oldScale <= dp) {
            return this;
        }
        boolean negative = isSignNegative();
        if (isZero()) {
            return new Decimal(0, 0, 0, flags(negative, dp));
        }
        int drop = oldScale - dp;
        int[] value;
        int order;
        boolean hasFraction;
        if (fitsLong() && drop <= 18) {
            long power = POW10_LONG[drop];
            long mantissa = low64();
            long quotient = mantissa / power;
            long rest = mantissa - quotient * power;
            order = Long.compare(rest, power >>> 1); // 10^drop / 2 = 5 × 10^(drop − 1)
            hasFraction = rest != 0;
            value = new int[] {(int) quotient, (int) (quotient >>> 32), 0};
        } else {
            // Exact quotient and remainder of mantissa / 10^drop.
            int[] power = pow10Wide(drop);
            Divider divider = new Divider(power[0], power[1], power[2]);
            int[] remainder = {lo, mid, hi, 0};
            int[] quotient = new int[4];
            divider.divide(remainder, quotient);
            value = new int[] {quotient[0], quotient[1], quotient[2]};
            shiftRight1(power);
            order = compare(remainder, power);
            hasFraction = !isZero(remainder);
        }
        boolean roundUp = switch (strategy) {
            case MIDPOINT_NEAREST_EVEN -> order > 0 || (order == 0 && (value[0] & 1) == 1);
            case MIDPOINT_AWAY_FROM_ZERO -> order >= 0;
            case MIDPOINT_TOWARD_ZERO -> order > 0;
            case AWAY_FROM_ZERO -> hasFraction;
            case TO_POSITIVE_INFINITY -> !negative && hasFraction;
            case TO_NEGATIVE_INFINITY -> negative && hasFraction;
            case TO_ZERO -> false;
        };
        if (roundUp) {
            add32(value, 1);
        }
        return fromParts(value[0], value[1], value[2], negative, dp);
    }

    /** Removes trailing fractional zeros. A zero becomes positive with scale 0. */
    public Decimal normalize() {
        if (isZero()) {
            return ZERO;
        }
        int[] value = {lo, mid, hi};
        int scale = scale();
        while (scale > 0 && divRemSmall(value, 10, true) == 0) {
            divRemSmall(value, 10, false);
            scale--;
        }
        return new Decimal(value[0], value[1], value[2], flags(isSignNegative(), scale));
    }

    // ---------------------------------------------------------------------------------------------
    // Comparison
    // ---------------------------------------------------------------------------------------------

    @Override
    public int compareTo(Decimal other) {
        if (other.isZero()) {
            if (isZero()) {
                return 0;
            }
            return isSignNegative() ? -1 : 1;
        }
        if (isZero()) {
            return other.isSignNegative() ? 1 : -1;
        }
        if (isSignNegative() != other.isSignNegative()) {
            return isSignNegative() ? -1 : 1;
        }
        int magnitudeOrder = compareMagnitude(this, other);
        return isSignNegative() ? -magnitudeOrder : magnitudeOrder;
    }

    private static int compareMagnitude(Decimal d1, Decimal d2) {
        int[] a = new int[6];
        int[] b = new int[6];
        load(d1, a);
        load(d2, b);
        int s1 = d1.scale();
        int s2 = d2.scale();
        if (s1 < s2) {
            scaleUp(a, s2 - s1);
        } else if (s2 < s1) {
            scaleUp(b, s1 - s2);
        }
        return compare(a, b);
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj instanceof Decimal other && compareTo(other) == 0;
    }

    @Override
    public int hashCode() {
        Decimal n = normalize();
        int h = n.lo;
        h = 31 * h + n.mid;
        h = 31 * h + n.hi;
        h = 31 * h + n.flags;
        return h;
    }

    /** The value with all its fractional digits, and a minus sign if the sign bit is set. */
    @Override
    public String toString() {
        int[] value = {lo, mid, hi};
        StringBuilder digits = new StringBuilder(32);
        while (!isZero(value)) {
            digits.append((char) ('0' + divRemSmall(value, 10, false)));
        }
        int scale = scale();
        while (digits.length() < scale) {
            digits.append('0');
        }
        if (digits.length() == scale) {
            digits.append('0');
        }
        digits.reverse();
        if (scale > 0) {
            digits.insert(digits.length() - scale, '.');
        }
        if (isSignNegative()) {
            digits.insert(0, '-');
        }
        return digits.toString();
    }

    // ---------------------------------------------------------------------------------------------
    // Limb arithmetic (little-endian arrays of unsigned 32-bit limbs)
    // ---------------------------------------------------------------------------------------------

    private static void load(Decimal d, int[] target) {
        target[0] = d.lo;
        target[1] = d.mid;
        target[2] = d.hi;
    }

    private static boolean isZero(int[] value) {
        for (int limb : value) {
            if (limb != 0) {
                return false;
            }
        }
        return true;
    }

    private static int upperWord(int[] value) {
        for (int i = value.length - 1; i > 0; i--) {
            if (value[i] != 0) {
                return i;
            }
        }
        return 0;
    }

    private static int compare(int[] a, int[] b) {
        int length = Math.max(a.length, b.length);
        for (int i = length - 1; i >= 0; i--) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return Integer.compareUnsigned(x, y);
            }
        }
        return 0;
    }

    /** {@code value = value × multiplier + addend}; returns the carry out of the top limb. */
    private static int mulAdd(int[] value, int multiplier, int addend) {
        long carry = addend & M32;
        long m = multiplier & M32;
        for (int i = 0; i < value.length; i++) {
            long t = (value[i] & M32) * m + carry;
            value[i] = (int) t;
            carry = t >>> 32;
        }
        return (int) carry;
    }

    /** {@code value ×= 10^exponent}, assuming the result fits the array. */
    private static void scaleUp(int[] value, int exponent) {
        while (exponent > 0) {
            int step = Math.min(exponent, 9);
            mulAdd(value, POW10[step], 0);
            exponent -= step;
        }
    }

    private static void addInPlace(int[] a, int[] b) {
        long carry = 0;
        for (int i = 0; i < a.length; i++) {
            long t = (a[i] & M32) + (i < b.length ? b[i] & M32 : 0) + carry;
            a[i] = (int) t;
            carry = t >>> 32;
        }
    }

    /** {@code a −= b}, assuming {@code a ≥ b}. */
    private static void subInPlace(int[] a, int[] b) {
        long borrow = 0;
        for (int i = 0; i < a.length; i++) {
            long t = (a[i] & M32) - (i < b.length ? b[i] & M32 : 0) - borrow;
            a[i] = (int) t;
            borrow = t < 0 ? 1 : 0;
        }
    }

    /** Adds a 32-bit value to a 96-bit value; returns true if it wrapped past 96 bits. */
    private static boolean add32(int[] value, int addend) {
        long t = (value[0] & M32) + (addend & M32);
        value[0] = (int) t;
        for (int i = 1; i < 3 && (t >>> 32) != 0; i++) {
            t = (value[i] & M32) + 1;
            value[i] = (int) t;
        }
        return (t >>> 32) != 0;
    }

    private static void shiftRight1(int[] value) {
        for (int i = 0; i < value.length; i++) {
            int next = i + 1 < value.length ? value[i + 1] : 0;
            value[i] = (value[i] >>> 1) | (next << 31);
        }
    }

    /**
     * Divides by a small divisor and returns the remainder. With {@code peek}, leaves the value
     * unchanged.
     */
    private static int divRemSmall(int[] value, int divisor, boolean peek) {
        long remainder = 0;
        long d = divisor & M32;
        for (int i = value.length - 1; i >= 0; i--) {
            long num = (remainder << 32) | (value[i] & M32);
            long q = num / d;
            remainder = num - q * d;
            if (!peek) {
                value[i] = (int) q;
            }
        }
        return (int) remainder;
    }

    /** 10^exponent as a 96-bit value, for exponent 0..28. */
    private static int[] pow10Wide(int exponent) {
        int[] value = {1, 0, 0};
        scaleUp(value, exponent);
        return value;
    }

    // rust_decimal ops/common.rs Buf24::rescale: scale a value down by powers of ten until it fits
    // in 96 bits (and the scale is at most 28), rounding half to even with a sticky bit. Returns the
    // new scale, or −1 on overflow.
    private static int rescale(int[] data, int upperWord, int scale) {
        int upper = upperWord;
        int rescaleTarget = 0;
        if (upper > 2) {
            rescaleTarget = upper * 32 - 64 - 1;
            rescaleTarget -= Integer.numberOfLeadingZeros(data[upper]);
            rescaleTarget = ((rescaleTarget * 77) >> 8) + 1;
            if (rescaleTarget > scale) {
                return -1;
            }
        }
        if (rescaleTarget < scale - MAX_SCALE) {
            rescaleTarget = scale - MAX_SCALE;
        }
        if (rescaleTarget > 0) {
            scale -= rescaleTarget;
            int sticky = 0;
            int remainder = 0;
            while (true) {
                sticky |= remainder;
                int power = rescaleTarget > 8 ? POW10[9] : POW10[rescaleTarget];
                long p = power & M32;
                long high = data[upper] & M32;
                long highQuotient = high / p;
                remainder = (int) (high - highQuotient * p);
                for (int i = upper - 1; i >= 0; i--) {
                    long num = (data[i] & M32) + ((remainder & M32) << 32);
                    long q = num / p;
                    data[i] = (int) q;
                    remainder = (int) (num - q * p);
                }
                data[upper] = (int) highQuotient;
                if (highQuotient == 0 && upper > 0) {
                    upper--;
                }
                if (rescaleTarget > 9) {
                    rescaleTarget -= 9;
                    continue;
                }
                if (upper > 2) {
                    if (scale == 0) {
                        return -1;
                    }
                    rescaleTarget = 1;
                    scale -= 1;
                    continue;
                }
                int half = power >>> 1;
                boolean carried = false;
                if (half <= remainder) {
                    if (half < remainder || ((data[0] & 1) | sticky) != 0) {
                        data[0] += 1;
                        carried = data[0] == 0;
                    }
                }
                if (carried) {
                    int pos = 0;
                    for (int i = 1; i < data.length; i++) {
                        pos = i;
                        data[i] += 1;
                        if (data[i] != 0) {
                            break;
                        }
                    }
                    if (pos > 2) {
                        if (scale == 0) {
                            return -1;
                        }
                        upper = pos;
                        sticky = 0;
                        remainder = 0;
                        rescaleTarget = 1;
                        scale -= 1;
                        continue;
                    }
                }
                break;
            }
        }
        return scale;
    }

    // rust_decimal ops/common.rs Buf12::find_scale: the largest power of ten (at most 9, and at
    // most 28 − scale) that keeps the quotient within 96 bits. Returns −1 for rust's None.
    private static int findScale(int[] q, int scale) {
        int high = q[2];
        long low64 = ((q[1] & M32) << 32) | (q[0] & M32);
        int x;
        if (Integer.compareUnsigned(high, 429496729) > 0) {
            return scale < 0 ? -1 : 0;
        }
        if (scale > MAX_SCALE - 9) {
            x = MAX_SCALE - scale;
            if (Integer.compareUnsigned(high, POWER_OVERFLOW_VALUES[x - 1][2]) < 0) {
                return x + scale < 0 ? -1 : x;
            }
        } else if (Integer.compareUnsigned(high, 4) < 0
                || (high == 4 && Long.compareUnsigned(low64, 5441186219426131129L) <= 0)) {
            return 9;
        }
        if (Integer.compareUnsigned(high, 42949) > 0) {
            if (Integer.compareUnsigned(high, 4294967) > 0) {
                x = Integer.compareUnsigned(high, 42949672) > 0 ? 1 : 2;
            } else {
                x = Integer.compareUnsigned(high, 429496) > 0 ? 3 : 4;
            }
        } else if (Integer.compareUnsigned(high, 429) > 0) {
            x = Integer.compareUnsigned(high, 4294) > 0 ? 5 : 6;
        } else {
            x = Integer.compareUnsigned(high, 42) > 0 ? 7 : 8;
        }
        int[] limit = POWER_OVERFLOW_VALUES[x - 1];
        long limitLow64 = ((limit[1] & M32) << 32) | (limit[0] & M32);
        if (high == limit[2] && Long.compareUnsigned(low64, limitLow64) > 0) {
            x -= 1;
        }
        return x + scale < 0 ? -1 : x;
    }

    // rust_decimal ops/div.rs round_up.
    private static int roundUp(int[] q, int scale) {
        if (add32(q, 1)) {
            return unscaleFromOverflow(q, scale, true);
        }
        return scale;
    }

    // rust_decimal ops/div.rs unscale_from_overflow: the quotient wrapped past 2^96 by less than
    // 2^32; divide 2^96 + q by ten, rounding half to even with a sticky bit.
    private static int unscaleFromOverflow(int[] q, int scale, boolean sticky) {
        scale -= 1;
        if (scale < 0) {
            return -1;
        }
        final long highBit = 1L << 32;
        q[2] = (int) (highBit / 10);
        long tmp = ((highBit % 10) << 32) + (q[1] & M32);
        long val = tmp / 10;
        q[1] = (int) val;
        tmp = ((tmp - val * 10) << 32) + (q[0] & M32);
        val = tmp / 10;
        q[0] = (int) val;
        long remainder = tmp - val * 10;
        if (remainder > 5 || (remainder == 5 && (sticky || (q[0] & 1) != 0))) {
            add32(q, 1);
        }
        return scale;
    }

    // rust_decimal ops/div.rs unscale: strip trailing zeros from a quotient. It only tries 10^8
    // steps when the low 32 bits are all zero, so some zeros can remain; that is kept on purpose.
    private static int unscale(int[] q, int scale) {
        while (q[0] == 0 && scale >= 8 && div32Const(q, 100_000_000)) {
            scale -= 8;
        }
        if ((q[0] & 0xF) == 0 && scale >= 4 && div32Const(q, 10_000)) {
            scale -= 4;
        }
        if ((q[0] & 0x3) == 0 && scale >= 2 && div32Const(q, 100)) {
            scale -= 2;
        }
        if ((q[0] & 0x1) == 0 && scale >= 1 && div32Const(q, 10)) {
            scale -= 1;
        }
        return scale;
    }

    /** Divides by {@code pow} if it divides exactly, and reports whether it did. */
    private static boolean div32Const(int[] q, int pow) {
        long p = pow & M32;
        long high64 = ((q[2] & M32) << 32) | (q[1] & M32);
        long div64 = Long.divideUnsigned(high64, p);
        long rem = high64 - div64 * p;
        long div = (((rem << 32) + (q[0] & M32)) / p) & M32;
        if (q[0] == (int) (div * p)) {
            q[2] = (int) (div64 >>> 32);
            q[1] = (int) div64;
            q[0] = (int) div;
            return true;
        }
        return false;
    }
}
