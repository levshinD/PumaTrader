// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/generators/client_order_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.generators;

import io.pumatrader.core.Check;
import io.pumatrader.core.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.OptionalLong;

/**
 * Builds IDs of the form {@code {prefix}-{date}-{time}-{trader tag}-{strategy tag}-{count}}, with
 * or without the hyphens. Upstream repeats this in each of its generators. The part before the
 * count is rebuilt only when the clock's second changes.
 */
final class SequenceIds {

    private final Clock clock;
    private final boolean hyphens;
    /** The ID's start, with its separator: {@code O-} or {@code O}. */
    private final String start;
    /** The separator, tags and separator between the time and the count. */
    private final String tags;

    private long count;
    private long epochSecond = -1;
    private String fixedPrefix = "";

    SequenceIds(String prefix, String traderTag, String strategyTag, long initialCount,
            Clock clock, boolean hyphens) {
        Check.nonNegative(initialCount, "initialCount");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.hyphens = hyphens;
        String separator = hyphens ? "-" : "";
        this.start = prefix + separator;
        this.tags = separator + traderTag + separator + strategyTag + separator;
        this.count = initialCount;
    }

    long count() {
        return count;
    }

    void setCount(long count) {
        Check.nonNegative(count, "count");
        this.count = count;
    }

    String next() {
        long second = clock.timestampMs() / 1_000;
        if (second != epochSecond) {
            fixedPrefix = start + dateTime(second) + tags;
            epochSecond = second;
        }
        count = Math.incrementExact(count);
        return fixedPrefix + count;
    }

    /** Raises the count to the ID's, if the ID has this format and these tags and is higher. */
    void restore(String id) {
        parseCount(id).ifPresent(sequence -> count = Math.max(count, sequence));
    }

    /** The count at the end of an ID with this format and these tags. The date is not checked. */
    private OptionalLong parseCount(String id) {
        int tagsAt = start.length() + (hyphens ? 15 : 14);
        if (!id.startsWith(start) || !id.startsWith(tags, tagsAt)) {
            return OptionalLong.empty();
        }
        String digits = id.substring(tagsAt + tags.length());
        if (digits.startsWith("-")) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(digits));
        } catch (NumberFormatException notACount) {
            return OptionalLong.empty();
        }
    }

    /** {@code YYYYMMDD-HHMMSS} in UTC, or without the hyphen. */
    private String dateTime(long second) {
        OffsetDateTime time =
                OffsetDateTime.ofInstant(Instant.ofEpochSecond(second), ZoneOffset.UTC);
        long date = time.getYear() * 10_000L + time.getMonthValue() * 100L + time.getDayOfMonth();
        String hms = Integer.toString(
                1_000_000 + time.getHour() * 10_000 + time.getMinute() * 100 + time.getSecond());
        return date + (hyphens ? "-" : "") + hms.substring(1);
    }
}
