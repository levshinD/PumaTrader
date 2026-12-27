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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class UnixNanosTest {

    @ParameterizedTest
    @CsvSource({
        "0, 1970-01-01T00:00:00+00:00",
        "1000000000, 1970-01-01T00:00:01+00:00",
        "1000000000000000000, 2001-09-09T01:46:40+00:00",
        "1500000000000000000, 2017-07-14T02:40:00+00:00",
        "1500000000500000000, 2017-07-14T02:40:00.500+00:00",
        "1500000000123456000, 2017-07-14T02:40:00.123456+00:00",
        "1500000000123456789, 2017-07-14T02:40:00.123456789+00:00",
        "1707577123456789000, 2024-02-10T14:58:43.456789+00:00",
    })
    void toRfc3339(long nanos, String expected) {
        assertThat(UnixNanos.toRfc3339(nanos)).isEqualTo(expected);
    }

    /** Upstream's {@code test_unix_nanos_to_iso8601} ({@code core/src/datetime.rs}). */
    @ParameterizedTest
    @CsvSource({
        "0, 1970-01-01T00:00:00.000000000Z",
        "1, 1970-01-01T00:00:00.000000001Z",
        "1000, 1970-01-01T00:00:00.000001000Z",
        "1000000, 1970-01-01T00:00:00.001000000Z",
        "1000000000, 1970-01-01T00:00:01.000000000Z",
        "951782400000000000, 2000-02-29T00:00:00.000000000Z",
        "1609459199999999999, 2020-12-31T23:59:59.999999999Z",
        "1702857600000000000, 2023-12-18T00:00:00.000000000Z",
    })
    void toIso8601(long nanos, String expected) {
        assertThat(UnixNanos.toIso8601(nanos)).isEqualTo(expected);
    }

    /**
     * Upstream's {@code test_unix_nanos_to_iso8601_matches_jiff_oracle} and its proptest, with
     * {@code java.time} as the oracle in place of Jiff, over the non-negative {@code long} range.
     */
    @ParameterizedTest
    @ValueSource(longs = {0, 1, 951_782_400_123_456_789L, 1_609_459_199_999_999_999L,
        Long.MAX_VALUE, 5_097_600_000_000_000L, 5_356_800_000_000_000L})
    void toIso8601MatchesJavaTime(long nanos) {
        assertThat(UnixNanos.toIso8601(nanos)).isEqualTo(javaTimeIso8601(nanos));
    }

    @Property
    void toIso8601MatchesJavaTimeEverywhere(@ForAll @LongRange(min = 0) long nanos) {
        assertThat(UnixNanos.toIso8601(nanos)).isEqualTo(javaTimeIso8601(nanos));
    }

    /** Upstream's {@code test_iso8601_roundtrip}. */
    @Test
    void iso8601RoundTrips() {
        long nanos = 1_707_577_123_456_789_000L;
        assertThat(UnixNanos.parse(UnixNanos.toIso8601(nanos))).isEqualTo(nanos);
    }

    private static String javaTimeIso8601(long nanos) {
        return java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSSSSS'Z'")
                .withZone(java.time.ZoneOffset.UTC)
                .format(java.time.Instant.ofEpochSecond(nanos / 1_000_000_000L,
                        nanos % 1_000_000_000L));
    }

    @ParameterizedTest
    @CsvSource({
        "123, 123",
        "1234.567, 1234567000000",
        "2024-02-10, 1707523200000000000",
        "2024-2-10, 1707523200000000000",
        "2024-02-1, 1706745600000000000",
        "2024-02-10T14:58:43Z, 1707577123000000000",
        "2024-02-10t14:58:43Z, 1707577123000000000",
        "2024-02-10 14:58:43Z, 1707577123000000000",
        "2024-02-10T14:58:43.456789Z, 1707577123456789000",
        "42, 42",
        "42.0, 42000000000",
        "1e-3, 1000000",
        "0.9999999999, 1000000000",
        "1.4e-9, 1",
    })
    void parse(String input, long expected) {
        assertThat(UnixNanos.parse(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "abc", "not a timestamp", "2024-02-10 14:58:43", "2024-02-10T14:58:43Z[UTC]",
        "NaN", "nan", "inf", "-inf", "-1.5", "-0.000001", "-1", "-0.5", "1e30", "1e400",
        "99999999999999999999",
    })
    void parseRejects(String input) {
        assertThatThrownBy(() -> UnixNanos.parse(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"100, 30, 90", "90, 30, 90", "100, 101, 0", "9223372036854775807, 1000000000, 9223372036000000000"})
    void floor(long nanos, long interval, long expected) {
        assertThat(UnixNanos.floor(nanos, interval)).isEqualTo(expected);
    }

    @Test
    void floorRejectsZeroInterval() {
        assertThatThrownBy(() -> UnixNanos.floor(100, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"100, 50, 50", "1000000000, 500000000, 500000000", "50, 50, 0"})
    void durationSince(long later, long earlier, long expected) {
        assertThat(UnixNanos.durationSince(later, earlier)).isEqualTo(expected);
    }

    @Test
    void durationSinceRejectsEarlierAfterLater() {
        assertThatThrownBy(() -> UnixNanos.durationSince(50, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(UnixNanos.saturatingDurationSince(50, 100)).isZero();
    }

    @Test
    void checkedArithmeticRejectsOverflowAndUnderflow() {
        assertThatThrownBy(() -> UnixNanos.add(Long.MAX_VALUE, 1)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> UnixNanos.subtract(0, 1)).isInstanceOf(ArithmeticException.class);
        assertThat(UnixNanos.saturatingAdd(Long.MAX_VALUE, 1)).isEqualTo(Long.MAX_VALUE);
        assertThat(UnixNanos.saturatingSubtract(0, 1)).isZero();
    }

    @Test
    void conversions() {
        assertThat(UnixNanos.fromMillis(1_700_000_000_123L)).isEqualTo(1_700_000_000_123_000_000L);
        assertThat(UnixNanos.fromSecs(1)).isEqualTo(1_000_000_000L);
        assertThat(UnixNanos.fromMicros(1)).isEqualTo(1_000L);
        assertThatThrownBy(() -> UnixNanos.fromMillis(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnixNanos.fromMillis(Long.MAX_VALUE)).isInstanceOf(ArithmeticException.class);
        assertThat(UnixNanos.asMillis(1_700_000_000_123_456_789L)).isEqualTo(1_700_000_000_123L);
    }

    @Test
    void negativeDurationsAndClamping() {
        assertThat(UnixNanos.add(100, -40)).isEqualTo(60);
        assertThatThrownBy(() -> UnixNanos.add(10, -11)).hasMessage("UnixNanos below zero: -1");
        assertThat(UnixNanos.subtract(100, 40)).isEqualTo(60);
        assertThat(UnixNanos.saturatingAdd(10, -11)).isZero();
        assertThat(UnixNanos.saturatingAdd(10, Long.MIN_VALUE)).isZero();
        assertThat(UnixNanos.saturatingAdd(10, 5)).isEqualTo(15);
    }

    @Test
    void coarserUnits() {
        assertThat(UnixNanos.asMicros(1_700_000_000_123_456_789L)).isEqualTo(1_700_000_000_123_456L);
        assertThat(UnixNanos.asSecs(1_700_000_000_123_456_789L)).isEqualTo(1_700_000_000L);
        assertThat(UnixNanos.asSecsDouble(1_500_000_000L)).isEqualTo(1.5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1969-12-31T23:59:59Z", "1969-12-31", "2300-01-01T00:00:00Z", "2300-01-01"})
    void parseRejectsDatesOutsideTheRange(String input) {
        assertThatThrownBy(() -> UnixNanos.parse(input)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Unix timestamp");
    }

    @Property
    void rfc3339RoundTrips(@ForAll @LongRange(min = 0, max = 4_102_444_800_000_000_000L) long nanos) {
        assertThat(UnixNanos.parse(UnixNanos.toRfc3339(nanos).replace("+00:00", "Z"))).isEqualTo(nanos);
    }
}
