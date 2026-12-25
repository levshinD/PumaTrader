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

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import java.math.BigInteger;
import org.jspecify.annotations.Nullable;

/**
 * A price with a declared number of decimals. The value is a signed {@code long} raw value scaled
 * by 10^9; prices can be negative (some option prices are). Equality, ordering and hashing use the
 * raw value only, so {@code 1.0} equals {@code 1.00}.
 *
 * <p>Build prices with the factories, which apply upstream's checks. The canonical constructor
 * checks only the precision, because arithmetic results may pass the range limits, as upstream
 * allows.
 *
 * @param raw the value × 10^9, or one of the sentinels {@link #RAW_UNDEF} and {@link #RAW_ERROR}
 * @param precision the number of decimals, 0 to 9
 */
public record Price(long raw, byte precision) implements Comparable<Price> {

    /** The largest price: 9,223,372,036. */
    public static final double MAX = 9_223_372_036.0;
    /** The smallest price: −9,223,372,036. */
    public static final double MIN = -9_223_372_036.0;
    /** The raw value of {@link #MAX}. */
    public static final long RAW_MAX = 9_223_372_036L * FixedPoint.FIXED_SCALAR;
    /** The raw value of {@link #MIN}. */
    public static final long RAW_MIN = -9_223_372_036L * FixedPoint.FIXED_SCALAR;
    /** The raw sentinel for an undefined price; only valid at precision 0. */
    public static final long RAW_UNDEF = Long.MAX_VALUE;
    /** The raw sentinel for an error price; it sorts below every price. */
    public static final long RAW_ERROR = Long.MIN_VALUE;

    /** The undefined price. */
    public static final Price UNDEF = new Price(RAW_UNDEF, (byte) 0);

    public Price {
        FixedPoint.checkFixedPrecision(precision);
    }

    // ---------------------------------------------------------------------------------------------
    // Factories
    // ---------------------------------------------------------------------------------------------

    /**
     * A price from a {@code double}, at the edges only ({@code new_checked}): {@code value} is
     * rounded half away from zero to {@code precision} decimals.
     *
     * @throws IllegalArgumentException if the value is not finite or out of range, or the
     *     precision is invalid
     */
    public static Price of(double value, int precision) {
        Check.inRangeInclusive(value, MIN, MAX, "value");
        FixedPoint.checkFixedPrecision(precision);
        return new Price(FixedPoint.doubleToRaw(value, precision), (byte) precision);
    }

    /**
     * A price from its raw value ({@code from_raw_checked}).
     *
     * @throws IllegalArgumentException if the raw value is out of range or has digits beyond the
     *     precision, or {@link #RAW_UNDEF} is given with a precision other than 0
     */
    public static Price fromRaw(long raw, int precision) {
        if (raw == RAW_UNDEF && precision != 0) {
            throw new IllegalArgumentException("`precision` must be 0 when `raw` is PRICE_UNDEF");
        }
        if (raw != RAW_ERROR && raw != RAW_UNDEF && (raw < RAW_MIN || raw > RAW_MAX)) {
            throw new IllegalArgumentException(
                    "raw value " + raw + " outside valid range [" + RAW_MIN + ", " + RAW_MAX + "]");
        }
        FixedPoint.checkFixedPrecision(precision);
        if (raw != RAW_ERROR && raw != RAW_UNDEF) {
            FixedPoint.checkFixedRaw(raw, precision);
        }
        return new Price(raw, (byte) precision);
    }

    /** Zero at {@code precision}. */
    public static Price zero(int precision) {
        FixedPoint.checkFixedPrecision(precision);
        return new Price(0, (byte) precision);
    }

    /** The largest price at {@code precision}. */
    public static Price max(int precision) {
        FixedPoint.checkFixedPrecision(precision);
        return new Price(RAW_MAX, (byte) precision);
    }

    /** The smallest price at {@code precision}. */
    public static Price min(int precision) {
        FixedPoint.checkFixedPrecision(precision);
        return new Price(RAW_MIN, (byte) precision);
    }

    /**
     * Parses a price ({@code FromStr}). Underscores are ignored, the precision is the number of
     * fractional digits, and scientific notation is accepted, taking the precision from the
     * decimal's scale.
     *
     * @throws IllegalArgumentException with upstream's message if the string is not a valid price
     */
    public static Price parse(String value) {
        String clean = FixedPoint.removeUnderscores(value);
        if (FixedPoint.isScientific(clean)) {
            Decimal decimal;
            try {
                decimal = Decimal.parseScientific(clean);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Error parsing `input` string '" + value
                        + "' as Decimal: " + e.getMessage(), e);
            }
            return fromDecimalDp(decimal, decimal.scale());
        }
        FixedPoint.Mantissa parsed;
        try {
            parsed = FixedPoint.parseDecimalMantissa(clean);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Error parsing `input` string '" + value
                    + "' as Decimal: " + e.getMessage(), e);
        }
        int exponent = -FixedPoint.checkExponent(parsed.precision());
        long raw = parsed.toRaw(exponent, parsed.precision(),
                "Price::from_str", "PriceRaw", "Price", false);
        return fromRaw(raw, parsed.precision());
    }

    /**
     * A price from a {@link Decimal}, rounded half to even to {@code precision} decimals
     * ({@code from_decimal_dp}).
     *
     * @throws IllegalArgumentException if the precision is invalid or the result is out of range
     */
    public static Price fromDecimalDp(Decimal decimal, int precision) {
        BigInteger raw = FixedPoint.mantissaExponentToFixed(
                FixedPoint.mantissaOf(decimal), -decimal.scale(), precision);
        if (!FixedPoint.fitsLong(raw)) {
            throw new IllegalArgumentException(
                    "Decimal value exceeds PriceRaw range [" + RAW_MIN + ", " + RAW_MAX + "]");
        }
        long value = raw.longValue();
        if (value < RAW_MIN || value > RAW_MAX) {
            throw new IllegalArgumentException("Raw value " + value + " outside valid range ["
                    + RAW_MIN + ", " + RAW_MAX + "] for Price");
        }
        return new Price(value, (byte) precision);
    }

    /**
     * A price from a {@link Decimal} at the decimal's own scale, capped at 9 ({@code
     * from_decimal}).
     */
    public static Price fromDecimal(Decimal decimal) {
        return fromDecimalDp(decimal, Math.min(decimal.scale(), FixedPoint.FIXED_PRECISION));
    }

    /**
     * A price from {@code mantissa × 10^exponent}, rounded half to even to {@code precision}
     * decimals. This is upstream's {@code from_mantissa_exponent_checked}; the unchecked
     * {@code from_mantissa_exponent} differs only in its error messages, so it is not repeated.
     *
     * @throws IllegalArgumentException if the precision or exponent is invalid or the result is
     *     out of range
     */
    public static Price fromMantissaExponent(long mantissa, int exponent, int precision) {
        long raw = FixedPoint.mantissaExponentToRaw(mantissa,
                FixedPoint.checkExponent(exponent), precision, "Price::from_mantissa_exponent",
                "PriceRaw", "Price", false);
        return fromRaw(raw, precision);
    }

    /**
     * Checks that a price is defined and positive ({@code check_positive_price}).
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    public static void checkPositive(Price value, String param) {
        if (value.raw == RAW_UNDEF) {
            throw new IllegalArgumentException(
                    "invalid `Price` for '" + param + "', was PRICE_UNDEF");
        }
        if (!value.isPositive()) {
            throw new IllegalArgumentException(
                    "invalid `Price` for '" + param + "' not positive, was " + value);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    /**
     * The sum at the larger precision. Like upstream's {@code Add}, the result may pass the price
     * range; only {@code long} overflow throws.
     *
     * @throws ArithmeticException on overflow
     */
    public Price add(Price other) {
        try {
            return new Price(Math.addExact(raw, other.raw), maxPrecision(other));
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Overflow occurred when adding `Price`");
        }
    }

    /**
     * The difference at the larger precision; see {@link #add}.
     *
     * @throws ArithmeticException on overflow
     */
    public Price subtract(Price other) {
        try {
            return new Price(Math.subtractExact(raw, other.raw), maxPrecision(other));
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Underflow occurred when subtracting `Price`");
        }
    }

    /** The sum, or null if either is a sentinel or the result leaves the price range. */
    public @Nullable Price checkedAdd(Price other) {
        if (isSentinel() || other.isSentinel()) {
            return null;
        }
        long sum = raw + other.raw;
        if (((raw ^ sum) & (other.raw ^ sum)) < 0 || sum < RAW_MIN || sum > RAW_MAX) {
            return null;
        }
        return new Price(sum, maxPrecision(other));
    }

    /** The difference, or null if either is a sentinel or the result leaves the price range. */
    public @Nullable Price checkedSubtract(Price other) {
        if (isSentinel() || other.isSentinel()) {
            return null;
        }
        long difference = raw - other.raw;
        if (((raw ^ other.raw) & (raw ^ difference)) < 0
                || difference < RAW_MIN || difference > RAW_MAX) {
            return null;
        }
        return new Price(difference, maxPrecision(other));
    }

    /** The negated price; sentinels are returned unchanged. */
    public Price negate() {
        if (raw == RAW_ERROR || raw == RAW_UNDEF) {
            return this;
        }
        return new Price(-raw, precision);
    }

    private byte maxPrecision(Price other) {
        return (byte) Math.max(precision, other.precision);
    }

    // ---------------------------------------------------------------------------------------------
    // Queries and conversions
    // ---------------------------------------------------------------------------------------------

    /** Whether this is the undefined or the error sentinel. */
    public boolean isSentinel() {
        return raw == RAW_UNDEF || raw == RAW_ERROR;
    }

    public boolean isUndefined() {
        return raw == RAW_UNDEF;
    }

    public boolean isError() {
        return raw == RAW_ERROR;
    }

    public boolean isZero() {
        return raw == 0;
    }

    public boolean isPositive() {
        return raw != RAW_UNDEF && raw > 0;
    }

    public boolean isNegative() {
        return raw != RAW_UNDEF && raw < 0;
    }

    /** The value as a {@code double}, for display and the Python boundary only. */
    public double asDouble() {
        return FixedPoint.rawToDouble(raw);
    }

    /** The value at its declared precision, as a {@link Decimal} ({@code as_decimal}). */
    public Decimal asDecimal() {
        return FixedPoint.scaledRawToDecimal(FixedPoint.rawAtPrecision(raw, precision), precision);
    }

    /** The fewest decimals that still show the smallest non-zero digit. */
    public int minIncrementPrecision() {
        long atPrecision = FixedPoint.rawAtPrecision(raw, precision);
        // Rust's unsigned_abs: Long.MIN_VALUE's magnitude, 2^63, reads correctly as unsigned.
        return FixedPoint.minIncrementPrecision(atPrecision < 0 ? -atPrecision : atPrecision, precision);
    }

    /** The value with its integer part grouped by underscores, such as {@code 1_234.5678}. */
    public String toFormattedString() {
        return FixedPoint.separateWithUnderscores(toString());
    }

    /** The value with exactly {@code precision} decimals, as upstream's {@code Display}. */
    @Override
    public String toString() {
        return FixedPoint.formatScaled(FixedPoint.rawAtPrecision(raw, precision), precision);
    }

    /** Upstream's {@code Debug} form, such as {@code Price(1234.5678)}. */
    public String toDebugString() {
        return "Price(" + this + ")";
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Price price && raw == price.raw;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(raw);
    }

    @Override
    public int compareTo(Price other) {
        return Long.compare(raw, other.raw);
    }
}
