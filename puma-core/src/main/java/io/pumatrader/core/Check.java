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
            throw new IllegalArgumentException("invalid f64 for '" + param + "', was " + value);
        }
        if (value < 0) {
            throw new IllegalArgumentException(
                    "invalid f64 for '" + param + "' negative, was " + value);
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
                    "invalid f64 for '" + param + "', was " + value);
        }
        if (value < min - epsilon || value > max + epsilon) {
            throw new IllegalArgumentException("invalid f64 for '" + param + "' not in range ["
                    + min + ", " + max + "], was " + value);
        }
    }

    private static String typeName(Object value) {
        return value.getClass().getSimpleName();
    }

    // Rust's char::is_whitespace: Unicode White_Space.
    private static boolean isWhitespace(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x85;
    }
}
