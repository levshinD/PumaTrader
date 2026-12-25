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

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import org.jspecify.annotations.Nullable;

/**
 * A non-negative quantity with a declared number of decimals, as a raw {@code long} scaled by
 * 10^9. Equality, ordering and hashing use the raw value only.
 *
 * <p>Upstream stores a {@code u64}, with a maximum of 18,446,744,073. This type stores a
 * {@code long}, so its maximum is 9,223,372,036: half the upstream range (spec, deliberate
 * differences). Every result is checked to stay at or above zero.
 *
 * <p>A product can hold finer raw digits than its declared precision, as upstream: {@code 1.5 ×
 * 1.5} has precision 1 and raw value 2.25, and prints as {@code 2.2}.
 *
 * @param raw the value × 10^9, or {@link #RAW_UNDEF}
 * @param precision the number of decimals, 0 to 9
 */
public record Quantity(long raw, byte precision) implements Comparable<Quantity> {

    /** The largest quantity: 9,223,372,036 (upstream: 18,446,744,073). */
    public static final double MAX = 9_223_372_036.0;
    /** The smallest quantity: 0. */
    public static final double MIN = 0.0;
    /** The raw value of {@link #MAX}. */
    public static final long RAW_MAX = 9_223_372_036L * FixedPoint.FIXED_SCALAR;
    /** The raw sentinel for an undefined quantity; only valid at precision 0. */
    public static final long RAW_UNDEF = Long.MAX_VALUE;

    /** The undefined quantity. */
    public static final Quantity UNDEF = new Quantity(RAW_UNDEF, (byte) 0);

    public Quantity {
        FixedPoint.checkFixedPrecision(precision);
        if (raw < 0) {
            throw new IllegalArgumentException("Quantity raw value must be non-negative, was " + raw);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Factories
    // ---------------------------------------------------------------------------------------------

    /**
     * A quantity from a {@code double}, at the edges only ({@code new_checked}).
     *
     * @throws IllegalArgumentException if the value is not finite or out of range, or the
     *     precision is invalid
     */
    public static Quantity of(double value, int precision) {
        Check.inRangeInclusive(value, MIN, MAX, "value");
        FixedPoint.checkFixedPrecision(precision);
        // Range-checked above, so the result is at least zero; −0.0 rounds to 0.
        return new Quantity(Math.max(0, FixedPoint.doubleToRaw(value, precision)), (byte) precision);
    }

    /**
     * A quantity from its raw value ({@code from_raw_checked}).
     *
     * @throws IllegalArgumentException if the raw value is negative, above the maximum or has
     *     digits beyond the precision, or {@link #RAW_UNDEF} is given with a precision other than 0
     */
    public static Quantity fromRaw(long raw, int precision) {
        if (raw == RAW_UNDEF && precision != 0) {
            throw new IllegalArgumentException(
                    "`precision` must be 0 when `raw` is QUANTITY_UNDEF");
        }
        if (raw != RAW_UNDEF && raw > RAW_MAX) {
            throw new IllegalArgumentException(
                    "raw value " + raw + " exceeds QUANTITY_RAW_MAX=" + RAW_MAX);
        }
        if (raw < 0) {
            throw new IllegalArgumentException("raw value " + raw + " is negative");
        }
        FixedPoint.checkFixedPrecision(precision);
        if (raw != RAW_UNDEF) {
            FixedPoint.checkFixedRaw(raw, precision);
        }
        return new Quantity(raw, (byte) precision);
    }

    /** Zero at {@code precision}. */
    public static Quantity zero(int precision) {
        FixedPoint.checkFixedPrecision(precision);
        return new Quantity(0, (byte) precision);
    }

    /**
     * A whole-number quantity at precision 0 ({@code From<i64>}).
     *
     * @throws IllegalArgumentException if {@code value} is negative or above the maximum
     */
    public static Quantity of(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("Cannot create Quantity from negative i64: " + value
                    + ". Use u64 or check value is non-negative.");
        }
        return fromMantissaExponent(value, 0, 0);
    }

    /**
     * Parses a quantity ({@code FromStr}): as {@link Price#parse}, and the value must not be
     * negative.
     *
     * @throws IllegalArgumentException with upstream's message if the string is not a valid
     *     quantity
     */
    public static Quantity parse(String value) {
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
        if (parsed.value().signum() < 0) {
            throw new IllegalArgumentException("Decimal value '" + clean
                    + "' is negative, Quantity must be non-negative");
        }
        int exponent = -FixedPoint.checkExponent(parsed.precision());
        long raw = FixedPoint.mantissaExponentToRaw(parsed.value(), exponent, parsed.precision(),
                "Quantity::from_str", "QuantityRaw", "Quantity", true);
        return fromRaw(raw, parsed.precision());
    }

    /**
     * A quantity from a {@link Decimal}, rounded half to even to {@code precision} decimals
     * ({@code from_decimal_dp}).
     *
     * @throws IllegalArgumentException if the decimal is negative, the precision is invalid or
     *     the result is out of range
     */
    public static Quantity fromDecimalDp(Decimal decimal, int precision) {
        if (decimal.signum() < 0) {
            throw new IllegalArgumentException("Decimal value '" + decimal
                    + "' is negative, Quantity must be non-negative");
        }
        Int128 raw = FixedPoint.mantissaExponentToFixed(
                Int128.ofMantissa(decimal), -decimal.scale(), precision);
        if (!raw.fitsLong() || raw.negative()) {
            throw new IllegalArgumentException(
                    "Decimal value exceeds QuantityRaw range [0, " + RAW_MAX + "]");
        }
        long value = raw.toLong();
        if (value > RAW_MAX) {
            throw new IllegalArgumentException(
                    "Raw value " + value + " exceeds QUANTITY_RAW_MAX=" + RAW_MAX + " for Quantity");
        }
        return new Quantity(value, (byte) precision);
    }

    /** A quantity from a {@link Decimal} at the decimal's own scale, capped at 9. */
    public static Quantity fromDecimal(Decimal decimal) {
        return fromDecimalDp(decimal, Math.min(decimal.scale(), FixedPoint.FIXED_PRECISION));
    }

    /**
     * A quantity from {@code mantissa × 10^exponent}, rounded half to even to {@code precision}
     * decimals, as {@code from_mantissa_exponent_checked}. Upstream takes a {@code u64} mantissa;
     * a negative one is rejected here.
     *
     * @throws IllegalArgumentException if the mantissa is negative, the precision or exponent is
     *     invalid, or the result is out of range
     */
    public static Quantity fromMantissaExponent(long mantissa, int exponent, int precision) {
        if (mantissa < 0) {
            throw new IllegalArgumentException(
                    "Quantity mantissa must be non-negative, was " + mantissa);
        }
        long raw = FixedPoint.mantissaExponentToRaw(Int128.of(mantissa),
                FixedPoint.checkExponent(exponent), precision, "Quantity::from_mantissa_exponent",
                "QuantityRaw", "Quantity", true);
        return fromRaw(raw, precision);
    }

    /**
     * Checks that a quantity is positive ({@code check_positive_quantity}).
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    public static void checkPositive(Quantity value, String param) {
        if (!value.isPositive()) {
            throw new IllegalArgumentException(
                    "invalid `Quantity` for '" + param + "' not positive, was " + value);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    /**
     * The sum at the larger precision. As upstream's {@code Add}, only overflow of the raw type
     * throws; the maximum is enforced by {@link #checkedAdd}.
     *
     * @throws ArithmeticException on overflow
     */
    public Quantity add(Quantity other) {
        try {
            return new Quantity(Math.addExact(raw, other.raw), maxPrecision(other));
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Overflow occurred when adding `Quantity`");
        }
    }

    /**
     * The difference at the larger precision.
     *
     * @throws ArithmeticException if the result would be negative
     */
    public Quantity subtract(Quantity other) {
        long difference = raw - other.raw;
        if (difference < 0) {
            throw new ArithmeticException("Underflow occurred when subtracting `Quantity`");
        }
        return new Quantity(difference, maxPrecision(other));
    }

    /**
     * The product at the larger precision, computed without overflow in the middle ({@code
     * checked_mul_div_raw}). The raw result keeps all nine decimals.
     *
     * @throws ArithmeticException if the product passes the maximum
     */
    public Quantity multiply(Quantity other) {
        long product = FixedPoint.checkedMulDiv(raw, other.raw, FixedPoint.FIXED_SCALAR);
        if (product < 0 || product > RAW_MAX) {
            throw new ArithmeticException("Overflow occurred when multiplying `Quantity`");
        }
        return new Quantity(product, maxPrecision(other));
    }

    /** The sum, or null if either is undefined or the result passes the maximum. */
    public @Nullable Quantity checkedAdd(Quantity other) {
        if (raw == RAW_UNDEF || other.raw == RAW_UNDEF) {
            return null;
        }
        long sum = raw + other.raw;
        if (sum < 0 || sum > RAW_MAX) {
            return null;
        }
        return new Quantity(sum, maxPrecision(other));
    }

    /** The difference, or null if either is undefined or the result would be negative. */
    public @Nullable Quantity checkedSubtract(Quantity other) {
        if (raw == RAW_UNDEF || other.raw == RAW_UNDEF) {
            return null;
        }
        long difference = raw - other.raw;
        if (difference < 0) {
            return null;
        }
        return new Quantity(difference, maxPrecision(other));
    }

    /** The sum, capped at the maximum. */
    public Quantity saturatingAdd(Quantity other) {
        long sum = raw + other.raw;
        long capped = sum < 0 || sum > RAW_MAX ? RAW_MAX : sum;
        return new Quantity(capped, maxPrecision(other));
    }

    /**
     * The difference, floored at zero. Upstream also logs a warning when it clamps; logging comes
     * with {@code puma-common}.
     */
    public Quantity saturatingSubtract(Quantity other) {
        return new Quantity(Math.max(0, raw - other.raw), maxPrecision(other));
    }

    /**
     * The same value at a precision at least as fine ({@code checked_rescale}), or null if the
     * precision is coarser or the raw value has digits beyond it.
     */
    public @Nullable Quantity checkedRescale(int newPrecision) {
        if (raw > RAW_MAX || newPrecision < precision
                || newPrecision > FixedPoint.FIXED_PRECISION) {
            return null;
        }
        if (newPrecision < FixedPoint.FIXED_PRECISION
                && raw % FixedPoint.pow10(FixedPoint.FIXED_PRECISION - newPrecision) != 0) {
            return null;
        }
        return new Quantity(raw, (byte) newPrecision);
    }

    /**
     * Rounds down to a multiple of {@code increment}, at the increment's precision ({@code
     * checked_floor_to_increment}), or null if the increment is zero or either value cannot be
     * rescaled to the finer precision.
     */
    public @Nullable Quantity checkedFloorToIncrement(Quantity increment) {
        if (increment.isZero()) {
            return null;
        }
        int finer = Math.max(precision, increment.precision);
        Quantity value = checkedRescale(finer);
        Quantity step = increment.checkedRescale(finer);
        if (value == null || step == null) {
            return null;
        }
        long floored = value.raw - value.raw % step.raw;
        if (floored % FixedPoint.pow10(FixedPoint.FIXED_PRECISION - increment.precision) != 0) {
            return null;
        }
        return new Quantity(floored, increment.precision);
    }

    /** The sum of {@code quantities} at the finest precision, or zero at precision 0 if empty. */
    public static Quantity sum(Iterable<Quantity> quantities) {
        Quantity total = null;
        for (Quantity quantity : quantities) {
            total = total == null ? quantity : total.add(quantity);
        }
        return total == null ? zero(0) : total;
    }

    private byte maxPrecision(Quantity other) {
        return (byte) Math.max(precision, other.precision);
    }

    // ---------------------------------------------------------------------------------------------
    // Queries and conversions
    // ---------------------------------------------------------------------------------------------

    public boolean isUndefined() {
        return raw == RAW_UNDEF;
    }

    public boolean isZero() {
        return raw == 0;
    }

    public boolean nonZero() {
        return raw != 0;
    }

    public boolean isPositive() {
        return raw != RAW_UNDEF && raw > 0;
    }

    /** The value as a {@code double}, for display and the Python boundary only. */
    public double asDouble() {
        return FixedPoint.rawToDouble(raw);
    }

    /**
     * The value at its declared precision, as a {@link Decimal} ({@code as_decimal}). Finer raw
     * digits are truncated, as upstream.
     */
    public Decimal asDecimal() {
        return FixedPoint.scaledRawToDecimal(FixedPoint.rawAtPrecision(raw, precision), precision);
    }

    /** A raw value with all nine decimals, as a {@link Decimal} ({@code raw_as_decimal}). */
    public static Decimal rawAsDecimal(long raw) {
        return Decimal.of(raw / FixedPoint.FIXED_SCALAR)
                .add(Decimal.of(raw % FixedPoint.FIXED_SCALAR, FixedPoint.FIXED_PRECISION));
    }

    /** The fewest decimals that still show the smallest non-zero digit. */
    public int minIncrementPrecision() {
        return FixedPoint.minIncrementPrecision(FixedPoint.rawAtPrecision(raw, precision), precision);
    }

    /** The value with its integer part grouped by underscores. */
    public String toFormattedString() {
        return FixedPoint.separateWithUnderscores(toString());
    }

    /** The value with exactly {@code precision} decimals, as upstream's {@code Display}. */
    @Override
    public String toString() {
        return FixedPoint.formatScaled(FixedPoint.rawAtPrecision(raw, precision), precision);
    }

    /** Upstream's {@code Debug} form, such as {@code Quantity(44.12)}. */
    public String toDebugString() {
        return "Quantity(" + this + ")";
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Quantity quantity && raw == quantity.raw;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(raw);
    }

    @Override
    public int compareTo(Quantity other) {
        return Long.compare(raw, other.raw);
    }
}
