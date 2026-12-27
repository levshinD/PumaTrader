// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/mstr.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import io.pumatrader.core.Check;
import java.nio.charset.StandardCharsets;

/**
 * A subscription pattern ({@code MStr<Pattern>}): any string, where {@code *} matches any run of
 * bytes, including none, and {@code ?} matches exactly one byte. See {@link Matching}.
 */
public final class Pattern implements Comparable<Pattern> {

    private final String value;
    private final byte[] bytes;

    private Pattern(String value) {
        this.value = value;
        this.bytes = value.getBytes(StandardCharsets.UTF_8);
    }

    /** A pattern. Every string is one, as upstream's {@code MStr::pattern}. */
    public static Pattern of(String value) {
        return new Pattern(value);
    }

    /** A pattern that can match a topic: not empty and not all whitespace. */
    public static Pattern checked(String value) {
        Check.validStringUtf8(value, "value");
        return new Pattern(value);
    }

    /** Whether {@code topic} matches this pattern. */
    public boolean matches(Topic topic) {
        return Matching.isMatching(topic.bytes(), bytes);
    }

    public String value() {
        return value;
    }

    /** Orders by UTF-8 bytes, as Rust orders the pattern strings. */
    @Override
    public int compareTo(Pattern other) {
        return Utf8.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Pattern pattern && pattern.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
