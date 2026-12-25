// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/money.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * An amount of money in a {@link Currency}, as a signed raw {@code long} scaled by 10^9.
 *
 * <p>The raw value keeps all nine decimals even when the currency has fewer: {@code 1.0001 USD}
 * is kept and printed as such ({@link #normalized} rounds to the currency's precision). Equality
 * and ordering compare the currency code first, then the raw value.
 *
 * @param raw the amount × 10^9
 * @param currency the currency
 */
public record Money(long raw, Currency currency) implements Comparable<Money> {

    /** The largest amount: 9,223,372,036. */
    public static final double MAX = 9_223_372_036.0;
    /** The smallest amount: −9,223,372,036. */
    public static final double MIN = -9_223_372_036.0;
    /** The raw value of {@link #MAX}. */
    public static final long RAW_MAX = 9_223_372_036L * FixedPoint.FIXED_SCALAR;
    /** The raw value of {@link #MIN}. */
    public static final long RAW_MIN = -9_223_372_036L * FixedPoint.FIXED_SCALAR;

    // ---------------------------------------------------------------------------------------------
    // Factories
    // ---------------------------------------------------------------------------------------------

    /**
     * An amount from a {@code double}, at the edges only ({@code new_checked}), rounded half away
     * from zero to the currency's precision.
     *
     * @throws IllegalArgumentException if the amount is not finite or out of range
     */
    public static Money of(double amount, Currency currency) {
        Check.inRangeInclusive(amount, MIN, MAX, "amount");
        FixedPoint.checkFixedPrecision(currency.precision());
        return new Money(FixedPoint.doubleToRaw(amount, currency.precision()), currency);
    }

    /**
     * An amount from its raw value ({@code from_raw_checked}). Digits beyond the currency's
     * precision are allowed, as upstream.
     *
     * @throws IllegalArgumentException if the raw value is out of range
     */
    public static Money fromRaw(long raw, Currency currency) {
        if (raw < RAW_MIN || raw > RAW_MAX) {
            throw new IllegalArgumentException("`raw` value " + raw + " exceeded bounds ["
                    + RAW_MIN + ", " + RAW_MAX + "] for Money");
        }
        FixedPoint.checkFixedPrecision(currency.precision());
        return new Money(raw, currency);
    }

    /** Zero in {@code currency}. */
    public static Money zero(Currency currency) {
        return new Money(0, currency);
    }

    /**
     * An amount from {@code mantissa × 10^exponent}, rounded half to even to the currency's
     * precision ({@code from_mantissa_exponent}).
     *
     * @throws IllegalArgumentException if the exponent is invalid or the result is out of range
     */
    public static Money fromMantissaExponent(long mantissa, int exponent, Currency currency) {
        FixedPoint.checkFixedPrecision(currency.precision());
        FixedPoint.checkExponent(exponent);
        if (mantissa == 0) {
            return zero(currency);
        }
        BigInteger raw;
        try {
            raw = FixedPoint.mantissaExponentToFixed(BigInteger.valueOf(mantissa), exponent,
                    currency.precision());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Overflow in Money::from_mantissa_exponent: " + e.getMessage(), e);
        }
        if (!FixedPoint.fitsLong(raw)) {
            throw new IllegalArgumentException(
                    "Raw value exceeds MoneyRaw range in Money::from_mantissa_exponent");
        }
        return fromRaw(raw.longValue(), currency);
    }

    /**
     * An amount from a {@link Decimal}, rounded half to even to the currency's precision
     * ({@code from_decimal}).
     *
     * @throws IllegalArgumentException if the result is out of range
     */
    public static Money fromDecimal(Decimal decimal, Currency currency) {
        BigInteger raw = FixedPoint.mantissaExponentToFixed(
                FixedPoint.mantissaOf(decimal), -decimal.scale(), currency.precision());
        if (!FixedPoint.fitsLong(raw)) {
            throw new IllegalArgumentException(
                    "Decimal value exceeds MoneyRaw range [" + RAW_MIN + ", " + RAW_MAX + "]");
        }
        long value = raw.longValue();
        if (value < RAW_MIN || value > RAW_MAX) {
            throw new IllegalArgumentException("Raw value " + value + " exceeded bounds ["
                    + RAW_MIN + ", " + RAW_MAX + "] for Money");
        }
        return new Money(value, currency);
    }

    /**
     * An amount from a {@link Decimal} kept to nine decimals, rounding half to even only beyond
     * them ({@code from_decimal_native}).
     */
    public static Money fromDecimalNative(Decimal decimal, Currency currency) {
        Decimal rounded = decimal.roundDp(
                Math.max(FixedPoint.FIXED_PRECISION, currency.precision()),
                Decimal.RoundingStrategy.MIDPOINT_NEAREST_EVEN);
        return fromDecimalExact(rounded, currency);
    }

    /**
     * An amount from a {@link Decimal} that must fit nine decimals exactly ({@code
     * from_decimal_exact}).
     *
     * @throws IllegalArgumentException if the decimal has non-zero digits beyond nine decimals or
     *     is out of range
     */
    public static Money fromDecimalExact(Decimal decimal, Currency currency) {
        return fromExactParts(FixedPoint.mantissaOf(decimal), decimal.scale(), currency);
    }

    /**
     * Converts a quantity to money in {@code currency} with the same raw value ({@code
     * from_quantity}).
     *
     * @throws IllegalArgumentException if the quantity is undefined, invalid, or has digits beyond
     *     the currency's precision
     */
    public static Money fromQuantity(Quantity quantity, Currency currency) {
        Check.predicateFalse(quantity.isUndefined(), "quantity was undefined");
        Quantity.fromRaw(quantity.raw(), quantity.precision());
        FixedPoint.checkFixedPrecision(currency.precision());
        // With both scales at nine decimals, upstream's rescaling leaves the raw value unchanged.
        FixedPoint.checkFixedRaw(quantity.raw(), currency.precision());
        return fromRaw(quantity.raw(), currency);
    }

    /**
     * Parses {@code "<amount> <currency>"} ({@code FromStr}), rounding the amount half to even to
     * the currency's precision.
     *
     * @throws IllegalArgumentException with upstream's message if the input is malformed
     */
    public static Money parse(String value) {
        return parse(value, false);
    }

    /**
     * Parses {@code "<amount> <currency>"} keeping the amount exactly to nine decimals ({@code
     * from_str_exact}). This is how upstream reads money back from events and reports.
     *
     * @throws IllegalArgumentException with upstream's message if the input is malformed or the
     *     amount does not fit exactly
     */
    public static Money parseExact(String value) {
        return parse(value, true);
    }

    private static Money parse(String value, boolean exact) {
        List<String> parts = splitWhitespace(value);
        if (parts.size() != 2) {
            throw new IllegalArgumentException("Error invalid input format '" + value
                    + "'. Expected '<amount> <currency>'");
        }
        String amount = parts.get(0);
        String clean = FixedPoint.removeUnderscores(amount);
        Currency currency = Currency.fromCode(parts.get(1));
        if (exact) {
            return fromDecimalStringExact(clean, currency);
        }
        if (FixedPoint.isScientific(clean)) {
            Decimal decimal;
            try {
                decimal = Decimal.parseScientific(clean);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "Error parsing amount '" + amount + "' as Decimal: " + e.getMessage(), e);
            }
            return fromDecimal(decimal, currency);
        }
        FixedPoint.Mantissa parsed = FixedPoint.parseDecimalMantissa(clean);
        int exponent = -FixedPoint.checkExponent(parsed.precision());
        long raw = parsed.toRaw(exponent, currency.precision(),
                "Money::from_str", "MoneyRaw", "Money", false);
        return fromRaw(raw, currency);
    }

    /** Rust's {@code split_whitespace}: the non-empty runs between Unicode White_Space. */
    private static List<String> splitWhitespace(String value) {
        List<String> parts = new ArrayList<>(2);
        int i = 0;
        while (i < value.length()) {
            while (i < value.length() && Check.isWhitespace(value.codePointAt(i))) {
                i += Character.charCount(value.codePointAt(i));
            }
            int start = i;
            while (i < value.length() && !Check.isWhitespace(value.codePointAt(i))) {
                i += Character.charCount(value.codePointAt(i));
            }
            if (i > start) {
                parts.add(value.substring(start, i));
            }
        }
        return parts;
    }

    /**
     * Upstream's {@code from_decimal_str_exact}: reads the amount, with an optional exponent,
     * dropping trailing zeros so that exact values of any length fit.
     */
    static Money fromDecimalStringExact(String value, Currency currency) {
        String invalid = "Invalid decimal value '" + value + "'";
        String amount = value;
        int exponent = 0;
        int e = indexOfExponent(value);
        if (e >= 0) {
            amount = value.substring(0, e);
            exponent = parseI16(value.substring(e + 1), invalid);
        }
        int point = amount.indexOf('.');
        if (point >= 0) {
            String fraction = amount.substring(point + 1);
            for (int i = 0; i < fraction.length(); i++) {
                char c = fraction.charAt(i);
                if (c < '0' || c > '9') {
                    throw new IllegalArgumentException(invalid);
                }
            }
            String trimmed = stripTrailing(amount, '0');
            if (trimmed.endsWith(".")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            amount = isEmptyOrSign(trimmed) && !fraction.isEmpty() ? "0" : trimmed;
        }
        int wholeZeros = 0;
        if (amount.indexOf('.') < 0) {
            String trimmed = stripTrailing(amount, '0');
            int zeros = amount.length() - trimmed.length();
            if (zeros > 0 && isEmptyOrSign(trimmed)) {
                amount = "0";
            } else {
                amount = trimmed;
            }
            wholeZeros = zeros;
        }
        FixedPoint.Mantissa parsed = FixedPoint.parseDecimalMantissa(amount);
        return fromExactParts(parsed.value(), parsed.precision() - exponent - wholeZeros, currency);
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

    /** Rust's {@code i16::from_str}: an optional sign and digits, in the i16 range. */
    private static int parseI16(String text, String invalid) {
        int i = 0;
        boolean negative = false;
        if (i < text.length() && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            negative = text.charAt(i) == '-';
            i++;
        }
        if (i == text.length()) {
            throw new IllegalArgumentException(invalid);
        }
        int value = 0;
        for (; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                throw new IllegalArgumentException(invalid);
            }
            value = value * 10 + (c - '0');
            if (value > 32768) {
                throw new IllegalArgumentException(invalid);
            }
        }
        if (negative) {
            value = -value;
        }
        if (value < Short.MIN_VALUE || value > Short.MAX_VALUE) {
            throw new IllegalArgumentException(invalid);
        }
        return value;
    }

    private static String stripTrailing(String text, char c) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == c) {
            end--;
        }
        return text.substring(0, end);
    }

    private static boolean isEmptyOrSign(String text) {
        return text.isEmpty() || text.equals("+") || text.equals("-");
    }

    /** Upstream's {@code from_exact_parts}: {@code mantissa × 10^−precision}, kept exactly. */
    private static Money fromExactParts(BigInteger mantissa, int precision, Currency currency) {
        FixedPoint.checkFixedPrecision(currency.precision());
        int targetPrecision = Math.max(currency.precision(), FixedPoint.FIXED_PRECISION);
        if (mantissa.signum() == 0) {
            return zero(currency);
        }
        BigInteger value = mantissa;
        int scale = precision;
        while (scale > targetPrecision) {
            BigInteger[] parts = value.divideAndRemainder(BigInteger.TEN);
            if (parts[1].signum() != 0) {
                break;
            }
            value = parts[0];
            scale--;
        }
        if (scale > targetPrecision) {
            throw new IllegalArgumentException(
                    "amount exceeds native money precision " + targetPrecision);
        }
        if (-scale < Byte.MIN_VALUE || -scale > Byte.MAX_VALUE) {
            throw new IllegalArgumentException("amount exceeds native money exponent range");
        }
        long raw = FixedPoint.mantissaExponentToRaw(value, -scale, targetPrecision,
                "exact Money construction", "MoneyRaw", "Money", false);
        return fromRaw(raw, currency);
    }

    /**
     * Checks that an amount is positive ({@code check_positive_money}).
     *
     * @throws IllegalArgumentException with upstream's message otherwise
     */
    public static void checkPositive(Money value, String param) {
        if (value.raw <= 0) {
            throw new IllegalArgumentException(
                    "invalid `Money` for '" + param + "' not positive, was " + value);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Arithmetic
    // ---------------------------------------------------------------------------------------------

    /**
     * The sum. As upstream's {@code Add}, the result may pass the money range; only overflow of
     * the raw type throws.
     *
     * @throws IllegalArgumentException if the currencies differ
     * @throws ArithmeticException on overflow
     */
    public Money add(Money other) {
        requireCurrency(other, "add", "to");
        try {
            return new Money(Math.addExact(raw, other.raw), currency);
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Overflow occurred when adding `Money`");
        }
    }

    /**
     * The difference; see {@link #add}.
     *
     * @throws IllegalArgumentException if the currencies differ
     * @throws ArithmeticException on overflow
     */
    public Money subtract(Money other) {
        requireCurrency(other, "subtract", "from");
        try {
            return new Money(Math.subtractExact(raw, other.raw), currency);
        } catch (ArithmeticException overflow) {
            throw new ArithmeticException("Underflow occurred when subtracting `Money`");
        }
    }

    /**
     * The sum, or null if it leaves the money range.
     *
     * @throws IllegalArgumentException if the currencies differ
     */
    public @Nullable Money checkedAdd(Money other) {
        requireCurrency(other, "add", "to");
        long sum = raw + other.raw;
        if (((raw ^ sum) & (other.raw ^ sum)) < 0 || sum < RAW_MIN || sum > RAW_MAX) {
            return null;
        }
        return new Money(sum, currency);
    }

    /**
     * The difference, or null if it leaves the money range.
     *
     * @throws IllegalArgumentException if the currencies differ
     */
    public @Nullable Money checkedSubtract(Money other) {
        requireCurrency(other, "subtract", "from");
        long difference = raw - other.raw;
        if (((raw ^ other.raw) & (raw ^ difference)) < 0
                || difference < RAW_MIN || difference > RAW_MAX) {
            return null;
        }
        return new Money(difference, currency);
    }

    private void requireCurrency(Money other, String verb, String preposition) {
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("Currency mismatch: cannot " + verb + " "
                    + other.currency.code() + " " + preposition + " " + currency.code());
        }
    }

    /** The negated amount. */
    public Money negate() {
        return new Money(Math.negateExact(raw), currency);
    }

    /** The absolute amount. */
    public Money abs() {
        return isNegative() ? negate() : this;
    }

    /** The amount rounded half away from zero to the currency's precision ({@code normalized}). */
    public Money normalized() {
        return new Money(FixedPoint.correctRaw(raw, currency.precision()), currency);
    }

    // ---------------------------------------------------------------------------------------------
    // Queries and conversions
    // ---------------------------------------------------------------------------------------------

    public boolean isZero() {
        return raw == 0;
    }

    public boolean isPositive() {
        return raw > 0;
    }

    public boolean isNegative() {
        return raw < 0;
    }

    /** The amount as a {@code double}, for display and the Python boundary only. */
    public double asDouble() {
        return FixedPoint.rawToDouble(raw);
    }

    /**
     * The amount as a {@link Decimal}: at the currency's precision when the raw value has no finer
     * digits, otherwise with as many decimals as it needs ({@code as_decimal}).
     */
    public Decimal asDecimal() {
        long[] atPrecision = rawAtPrecision();
        return FixedPoint.scaledRawToDecimal(atPrecision[0], (int) atPrecision[1]);
    }

    /** The amount alone, such as {@code 1234.50}. */
    public String toDecimalString() {
        long[] atPrecision = rawAtPrecision();
        return FixedPoint.formatScaled(atPrecision[0], (int) atPrecision[1]);
    }

    /** {@code {raw, precision}}: upstream's {@code raw_at_precision}. */
    private long[] rawAtPrecision() {
        int precision = currency.precision();
        long scale = FixedPoint.pow10(FixedPoint.FIXED_PRECISION - Math.min(precision,
                FixedPoint.FIXED_PRECISION));
        if (raw % scale == 0) {
            return new long[] {raw / scale, precision};
        }
        long value = raw;
        int digits = FixedPoint.FIXED_PRECISION;
        while (value % 10 == 0) {
            value /= 10;
            digits--;
        }
        return new long[] {value, digits};
    }

    /** The amount with its integer part grouped by underscores, then the code. */
    public String toFormattedString() {
        return FixedPoint.separateWithUnderscores(toDecimalString()) + " " + currency.code();
    }

    /** {@code "<amount> <code>"}, as upstream's {@code Display}. */
    @Override
    public String toString() {
        return toDecimalString() + " " + currency.code();
    }

    /** Upstream's {@code Debug} form, such as {@code Money(1.0001, USD)}. */
    public String toDebugString() {
        return "Money(" + toDecimalString() + ", " + currency.code() + ")";
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Money money && raw == money.raw && currency.equals(money.currency);
    }

    @Override
    public int hashCode() {
        return 31 * Long.hashCode(raw) + currency.hashCode();
    }

    /** Orders by currency code, then amount, as upstream. */
    @Override
    public int compareTo(Money other) {
        int byCode = currency.code().compareTo(other.currency.code());
        return byCode != 0 ? byCode : Long.compare(raw, other.raw);
    }
}
