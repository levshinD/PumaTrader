// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/nanos.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Helpers for timestamps held as a plain {@code long} of nanoseconds since the Unix epoch
 * ({@code UnixNanos} upstream). Timestamps are never negative.
 *
 * <p>Deliberate difference: upstream is a {@code u64} (up to the year 2554); a Java {@code long}
 * reaches 2262-04-11, which is enough. Arithmetic that would leave that range throws.
 */
public final class UnixNanos {

    public static final long NANOS_PER_MICRO = 1_000L;
    public static final long NANOS_PER_MILLI = 1_000_000L;
    public static final long NANOS_PER_SECOND = 1_000_000_000L;
    public static final long NANOS_PER_MINUTE = 60 * NANOS_PER_SECOND;
    public static final long NANOS_PER_HOUR = 60 * NANOS_PER_MINUTE;
    public static final long NANOS_PER_DAY = 24 * NANOS_PER_HOUR;

    private static final Pattern FLOAT = Pattern.compile(
            "[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?|[+-]?(?i:inf|infinity|nan)");
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("uuuu-M-d");

    private UnixNanos() {}

    /**
     * Converts seconds to nanoseconds.
     *
     * @throws ArithmeticException if the result leaves the timestamp range
     */
    public static long fromSecs(long secs) {
        return scale(secs, NANOS_PER_SECOND, "secs");
    }

    /**
     * Converts milliseconds to nanoseconds.
     *
     * @throws ArithmeticException if the result leaves the timestamp range
     */
    public static long fromMillis(long millis) {
        return scale(millis, NANOS_PER_MILLI, "millis");
    }

    /**
     * Converts microseconds to nanoseconds.
     *
     * @throws ArithmeticException if the result leaves the timestamp range
     */
    public static long fromMicros(long micros) {
        return scale(micros, NANOS_PER_MICRO, "micros");
    }

    private static long scale(long value, long factor, String param) {
        Check.nonNegative(value, param);
        return Math.multiplyExact(value, factor);
    }

    public static long asSecs(long nanos) {
        return nanos / NANOS_PER_SECOND;
    }

    public static long asMillis(long nanos) {
        return nanos / NANOS_PER_MILLI;
    }

    public static long asMicros(long nanos) {
        return nanos / NANOS_PER_MICRO;
    }

    /** Seconds as a {@code double}, for display and reports only. */
    public static double asSecsDouble(long nanos) {
        return nanos / (double) NANOS_PER_SECOND;
    }

    /**
     * Returns {@code nanos + duration}.
     *
     * @throws ArithmeticException if the result leaves the timestamp range
     */
    public static long add(long nanos, long duration) {
        long result = Math.addExact(nanos, duration);
        if (result < 0) {
            throw new ArithmeticException("UnixNanos below zero: " + result);
        }
        return result;
    }

    /**
     * Returns {@code nanos − duration}.
     *
     * @throws ArithmeticException if the result is negative
     */
    public static long subtract(long nanos, long duration) {
        long result = Math.subtractExact(nanos, duration);
        if (result < 0) {
            throw new ArithmeticException("UnixNanos below zero: " + result);
        }
        return result;
    }

    /** {@code nanos + duration}, clamped to {@code [0, Long.MAX_VALUE]}. */
    public static long saturatingAdd(long nanos, long duration) {
        long result = nanos + duration;
        if (((nanos ^ result) & (duration ^ result)) < 0) {
            return duration > 0 ? Long.MAX_VALUE : 0;
        }
        return Math.max(result, 0);
    }

    /** {@code nanos − duration}, clamped to {@code [0, Long.MAX_VALUE]}. */
    public static long saturatingSubtract(long nanos, long duration) {
        long result = nanos - duration;
        if (((nanos ^ duration) & (nanos ^ result)) < 0) {
            return duration > 0 ? 0 : Long.MAX_VALUE;
        }
        return Math.max(result, 0);
    }

    /**
     * The duration from {@code earlier} to {@code nanos}.
     *
     * @throws IllegalArgumentException if {@code earlier} is after {@code nanos}
     */
    public static long durationSince(long nanos, long earlier) {
        if (earlier > nanos) {
            throw new IllegalArgumentException(
                    "`earlier` " + earlier + " was after `nanos` " + nanos);
        }
        return nanos - earlier;
    }

    /** The duration from {@code earlier} to {@code nanos}, or zero if it is negative. */
    public static long saturatingDurationSince(long nanos, long earlier) {
        return Math.max(nanos - earlier, 0);
    }

    /** Rounds {@code nanos} down to a multiple of {@code interval}. */
    public static long floor(long nanos, long interval) {
        Check.predicateFalse(interval == 0, "cannot floor UnixNanos to a zero interval");
        return nanos - nanos % interval;
    }

    /**
     * ISO 8601 in UTC with nine fractional digits and a {@code Z}, as upstream's
     * {@code unix_nanos_to_iso8601} ({@code core/src/datetime.rs}), which log lines use. For
     * example {@code 2023-12-18T00:00:00.000000000Z}.
     */
    public static String toIso8601(long nanos) {
        Check.nonNegative(nanos, "nanos");
        OffsetDateTime time = OffsetDateTime.ofInstant(
                java.time.Instant.ofEpochSecond(asSecs(nanos), nanos % NANOS_PER_SECOND),
                ZoneOffset.UTC);
        StringBuilder text = new StringBuilder(30);
        text.append(time.toLocalDate()).append('T');
        appendTwo(text, time.getHour()).append(':');
        appendTwo(text, time.getMinute()).append(':');
        appendTwo(text, time.getSecond()).append('.');
        String subsec = Long.toString(nanos % NANOS_PER_SECOND);
        text.append("000000000", subsec.length(), 9).append(subsec);
        return text.append('Z').toString();
    }

    /**
     * RFC 3339 in UTC with a {@code +00:00} offset, and with 0, 3, 6 or 9 fractional digits,
     * the fewest that show the value exactly. For example {@code 2017-07-14T02:40:00.500+00:00}.
     */
    public static String toRfc3339(long nanos) {
        Check.nonNegative(nanos, "nanos");
        OffsetDateTime time = OffsetDateTime.ofInstant(
                java.time.Instant.ofEpochSecond(asSecs(nanos), nanos % NANOS_PER_SECOND),
                ZoneOffset.UTC);
        StringBuilder text = new StringBuilder(35);
        text.append(time.toLocalDate()).append('T');
        appendTwo(text, time.getHour()).append(':');
        appendTwo(text, time.getMinute()).append(':');
        appendTwo(text, time.getSecond());
        long subsec = nanos % NANOS_PER_SECOND;
        if (subsec != 0) {
            String nine = String.format("%09d", subsec);
            if (subsec % NANOS_PER_MILLI == 0) {
                text.append('.').append(nine, 0, 3);
            } else if (subsec % NANOS_PER_MICRO == 0) {
                text.append('.').append(nine, 0, 6);
            } else {
                text.append('.').append(nine);
            }
        }
        return text.append("+00:00").toString();
    }

    private static StringBuilder appendTwo(StringBuilder text, int value) {
        if (value < 10) {
            text.append('0');
        }
        return text.append(value);
    }

    /**
     * Parses a timestamp, as upstream's {@code FromStr}: an integer of nanoseconds; a number of
     * seconds with a fraction or exponent; an RFC 3339 time with an offset (separator {@code T},
     * {@code t} or a space); or a date {@code YYYY-MM-DD} at midnight UTC.
     *
     * @throws IllegalArgumentException if the string is none of these, negative, or out of range
     */
    public static long parse(String value) {
        if (!value.isEmpty() && value.chars().allMatch(c -> c >= '0' && c <= '9')) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Unix timestamp is out of range", e);
            }
        }
        if (FLOAT.matcher(value).matches()) {
            return secondsToNanos(Double.parseDouble(value
                    .replaceAll("(?i)infinity|inf", "Infinity")
                    .replaceAll("(?i)nan", "NaN")));
        }
        return parseIso8601(value);
    }

    private static long secondsToNanos(double seconds) {
        if (!Double.isFinite(seconds)) {
            throw new IllegalArgumentException("Unix timestamp must be finite, was " + seconds);
        }
        if (seconds < 0) {
            throw new IllegalArgumentException("Unix timestamp cannot be negative");
        }
        double nanos = seconds * 1_000_000_000.0;
        if (nanos >= 0x1p63) {
            throw new IllegalArgumentException(
                    "Unix timestamp " + seconds + " seconds is out of range");
        }
        // Rust f64::round: half away from zero.
        long whole = (long) Math.floor(nanos);
        return nanos - whole >= 0.5 ? whole + 1 : whole;
    }

    private static long parseIso8601(String value) {
        boolean rfc3339Shape = value.length() > 10
                && (value.charAt(10) == 'T' || value.charAt(10) == 't' || value.charAt(10) == ' ')
                && value.indexOf('[') < 0;
        if (rfc3339Shape) {
            String normalized = 'T' + value.substring(11);
            normalized = value.substring(0, 10) + normalized.replace('z', 'Z');
            try {
                OffsetDateTime time =
                        OffsetDateTime.parse(normalized, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                return toNanos(time.toEpochSecond(), time.getNano());
            } catch (DateTimeParseException e) {
                // Try the date-only form below.
            }
        }
        try {
            LocalDate date = LocalDate.parse(value, SHORT_DATE);
            return toNanos(date.toEpochSecond(java.time.LocalTime.MIDNIGHT, ZoneOffset.UTC), 0);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid format: " + value, e);
        }
    }

    private static long toNanos(long epochSecond, int nano) {
        if (epochSecond < 0) {
            throw new IllegalArgumentException("Unix timestamp cannot be negative");
        }
        try {
            return Math.addExact(Math.multiplyExact(epochSecond, NANOS_PER_SECOND), nano);
        } catch (ArithmeticException | DateTimeException e) {
            throw new IllegalArgumentException("Unix timestamp is out of range", e);
        }
    }
}
