// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/correctness.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Correctness checks for arguments and invariants. A failed check throws
 * {@link IllegalArgumentException} with the same message as NautilusTrader's
 * {@code CorrectnessError}, naming the parameter.
 */
public final class Check {

    private Check() {}

    /** Checks that {@code predicate} holds. */
    public static void predicateTrue(boolean predicate, String message) {
        if (!predicate) {
            throw new IllegalArgumentException(message);
        }
    }

    /** Checks that {@code predicate} does not hold. */
    public static void predicateFalse(boolean predicate, String message) {
        if (predicate) {
            throw new IllegalArgumentException(message);
        }
    }

    /** Checks that {@code s} is not empty. */
    public static void nonEmptyString(String s, String param) {
        if (s.isEmpty()) {
            throw new IllegalArgumentException("invalid string for '" + param + "', was empty");
        }
    }

    /**
     * Checks that {@code s} is non-empty, not all whitespace, and ASCII only, in that order
     * ({@code check_valid_string_ascii}).
     */
    public static void validStringAscii(String s, String param) {
        nonEmptyString(s, param);
        boolean hasNonWhitespace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 0x7F) {
                throw new IllegalArgumentException("invalid string for '" + param
                        + "' contained a non-ASCII char, was '" + s + "'");
            }
            if (!isWhitespace(c)) {
                hasNonWhitespace = true;
            }
        }
        if (!hasNonWhitespace) {
            throw new IllegalArgumentException(
                    "invalid string for '" + param + "', was all whitespace");
        }
    }

    /** Checks that {@code s} is non-empty and not all whitespace ({@code check_valid_string_utf8}). */
    public static void validStringUtf8(String s, String param) {
        nonEmptyString(s, param);
        if (s.codePoints().allMatch(Check::isWhitespace)) {
            throw new IllegalArgumentException(
                    "invalid string for '" + param + "', was all whitespace");
        }
    }

    /** As {@link #validStringAscii}, when {@code s} is present. */
    public static void validStringAsciiOptional(@Nullable String s, String param) {
        if (s != null) {
            validStringAscii(s, param);
        }
    }

    /** Checks that {@code s} contains {@code pattern}. */
    public static void stringContains(String s, String pattern, String param) {
        if (!s.contains(pattern)) {
            throw new IllegalArgumentException("invalid string for '" + param
                    + "' did not contain '" + pattern + "', was '" + s + "'");
        }
    }

    /** Checks that two values are equal. */
    public static void equal(Object lhs, Object rhs, String lhsParam, String rhsParam) {
        if (!Objects.equals(lhs, rhs)) {
            throw new IllegalArgumentException("'" + lhsParam + "' " + typeName(lhs) + " of " + lhs
                    + " was not equal to '" + rhsParam + "' " + typeName(rhs) + " of " + rhs);
        }
    }

    /** Checks that two {@code u8} values are equal ({@code check_equal_u8}). */
    public static void equalU8(int lhs, int rhs, String lhsParam, String rhsParam) {
        if (lhs != rhs) {
            throw new IllegalArgumentException("'" + lhsParam + "' u8 of " + lhs
                    + " was not equal to '" + rhsParam + "' u8 of " + rhs);
        }
    }

    /** Checks that {@code value > 0}. */
    public static void positive(long value, String param) {
        if (value <= 0) {
            throw new IllegalArgumentException(
                    "invalid long for '" + param + "' not positive, was " + value);
        }
    }

    /** Checks that {@code value > 0}. */
    public static void positive(Decimal value, String param) {
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(
                    "invalid Decimal for '" + param + "' not positive, was " + value);
        }
    }

    /** Checks that {@code value >= 0}. */
    public static void nonNegative(long value, String param) {
        if (value < 0) {
            throw new IllegalArgumentException(
                    "invalid long for '" + param + "' negative, was " + value);
        }
    }

    /** Checks that {@code value} is finite and not negative. */
    public static void nonNegative(double value, String param) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("invalid f64 for '" + param + "', was " + f64(value));
        }
        if (value < 0) {
            throw new IllegalArgumentException(
                    "invalid f64 for '" + param + "' negative, was " + f64(value));
        }
    }

    /** Checks that {@code min <= value <= max}. */
    public static void inRangeInclusive(long value, long min, long max, String param) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("invalid long for '" + param + "' not in range ["
                    + min + ", " + max + "], was " + value);
        }
    }

    /**
     * Checks that {@code value} is finite and within {@code [min, max]}, allowing 1e-15 either
     * side for floating-point representation, as upstream does.
     */
    public static void inRangeInclusive(double value, double min, double max, String param) {
        final double epsilon = 1e-15;
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(
                    "invalid f64 for '" + param + "', was " + f64(value));
        }
        if (value < min - epsilon || value > max + epsilon) {
            throw new IllegalArgumentException("invalid f64 for '" + param + "' not in range ["
                    + f64(min) + ", " + f64(max) + "], was " + f64(value));
        }
    }

    /**
     * Formats a {@code double} as Rust's {@code Display} for {@code f64} does, so messages match
     * upstream: the shortest digits that round-trip, never an exponent, no {@code .0} on whole
     * numbers, and {@code NaN}, {@code inf} and {@code -inf}. Used for messages, and by the
     * instruments' {@code makePrice} and {@code makeQty}, which parse this text as upstream parses
     * Rust's. Checked against Rust on 20,000 random doubles: one differed, in the 17th significant
     * digit, where both strings round-trip to the same double.
     */
    public static String f64(double value) {
        if (Double.isNaN(value)) {
            return "NaN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "inf" : "-inf";
        }
        if (value == 0) {
            return 1 / value < 0 ? "-0" : "0";
        }
        // Double.toString gives the shortest round-trip digits; lay them out without an exponent.
        String text = Double.toString(Math.abs(value));
        int e = text.indexOf('E');
        int exponent = e < 0 ? 0 : Integer.parseInt(text.substring(e + 1));
        String mantissa = e < 0 ? text : text.substring(0, e);
        int point = mantissa.indexOf('.');
        String digits = mantissa.substring(0, point) + mantissa.substring(point + 1);
        int pointAt = point + exponent;
        int start = 0;
        while (start < digits.length() - 1 && digits.charAt(start) == '0') {
            start++;
            pointAt--;
        }
        digits = digits.substring(start);
        int end = digits.length();
        while (end > 1 && digits.charAt(end - 1) == '0' && end > pointAt) {
            end--;
        }
        digits = digits.substring(0, end);
        // Java prints at least two significant digits; Rust prints one when one round-trips.
        if (digits.length() == 2) {
            int first = digits.charAt(0) - '0';
            double abs = Math.abs(value);
            double best = Double.NaN;
            for (int candidate = first; candidate <= first + 1; candidate++) {
                double parsed = Double.parseDouble(candidate + "E" + (pointAt - 1));
                if (parsed == abs && (Double.isNaN(best)
                        || Math.abs(candidate - (first + (digits.charAt(1) - '0') / 10.0))
                                < Math.abs(best - (first + (digits.charAt(1) - '0') / 10.0)))) {
                    best = candidate;
                }
            }
            if (!Double.isNaN(best)) {
                int digit = (int) best;
                digits = digit == 10 ? "1" : Integer.toString(digit);
                pointAt += digit == 10 ? 1 : 0;
            }
        }
        StringBuilder out = new StringBuilder(value < 0 ? "-" : "");
        if (pointAt <= 0) {
            out.append("0.").append("0".repeat(-pointAt)).append(digits);
        } else if (pointAt >= digits.length()) {
            out.append(digits).append("0".repeat(pointAt - digits.length()));
        } else {
            out.append(digits, 0, pointAt).append('.').append(digits, pointAt, digits.length());
        }
        return out.toString();
    }

    private static String typeName(Object value) {
        return value.getClass().getSimpleName();
    }

    /**
     * Rust's {@code char::is_whitespace}: the Unicode White_Space property. Java's
     * {@code Character.isWhitespace} differs: it also accepts U+001C to U+001F and rejects
     * no-break spaces.
     */
    public static boolean isWhitespace(int c) {
        return (c >= 0x09 && c <= 0x0D) || c == 0x20 || c == 0x85 || c == 0xA0 || c == 0x1680
                || (c >= 0x2000 && c <= 0x200A) || c == 0x2028 || c == 0x2029 || c == 0x202F
                || c == 0x205F || c == 0x3000;
    }
}
