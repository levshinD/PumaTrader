// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/trade_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import java.nio.charset.StandardCharsets;

/**
 * A trade (fill) ID from a venue. Upstream stores it in a 36-byte stack string ({@code
 * StackStr}), so it is limited to 36 ASCII characters.
 *
 * @param value the ID; 1 to 36 ASCII characters, no NUL, not all whitespace
 */
public record TradeId(String value) implements Comparable<TradeId> {

    /** The longest trade ID, in bytes ({@code STACKSTR_CAPACITY}). */
    public static final int MAX_LENGTH = 36;

    /**
     * Validates as upstream's {@code StackStr::new_checked}, in its order.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public TradeId {
        if (value.isEmpty()) {
            throw new IllegalArgumentException("String is empty");
        }
        int length = value.getBytes(StandardCharsets.UTF_8).length;
        if (length > MAX_LENGTH) {
            throw new IllegalArgumentException("String exceeds maximum length of " + MAX_LENGTH
                    + " characters, was " + length);
        }
        boolean allWhitespace = true;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7F) {
                throw new IllegalArgumentException("String contains non-ASCII character");
            }
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == 0) {
                throw new IllegalArgumentException("String contains interior NUL byte");
            }
            // Rust's u8::is_ascii_whitespace: no vertical tab.
            if (c != ' ' && c != '\t' && c != '\n' && c != '\f' && c != '\r') {
                allWhitespace = false;
            }
        }
        if (allWhitespace) {
            throw new IllegalArgumentException("String contains only whitespace");
        }
    }

    /** Upstream's {@code Debug} form, such as {@code TradeId('123')}. */
    public String toDebugString() {
        return "TradeId('" + value + "')";
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(TradeId other) {
        return value.compareTo(other.value); // ASCII only, so UTF-16 order is byte order
    }
}
