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

import java.nio.charset.StandardCharsets;

/**
 * A topic to publish on ({@code MStr<Topic>}): not empty, not all whitespace, and without the
 * wildcards {@code *} and {@code ?}. It keeps its UTF-8 bytes for matching, so build a topic
 * once (the {@link Switchboard} caches them) and publish on it many times.
 */
public final class Topic {

    private final String value;
    private final byte[] bytes;

    private Topic(String value) {
        Names.checkName(value, "Topic");
        this.value = value;
        this.bytes = value.getBytes(StandardCharsets.UTF_8);
    }

    /** A topic, validated. */
    public static Topic of(String value) {
        return new Topic(value);
    }

    /** The topic as an exact pattern. */
    public Pattern asPattern() {
        return Pattern.of(value);
    }

    public String value() {
        return value;
    }

    byte[] bytes() {
        return bytes;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Topic topic && topic.value.equals(value);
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
