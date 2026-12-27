// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/matching.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.Arrays;

/**
 * Topic matching: upstream's greedy backtracking over bytes. {@code *} matches any run of bytes,
 * including none, and {@code ?} exactly one byte. There is no {@code [seq]} syntax.
 */
public final class Matching {

    private static final byte STAR = '*';
    private static final byte QUESTION = '?';

    private Matching() { }

    /** Whether the {@code topic} bytes match the {@code pattern} bytes. */
    public static boolean isMatching(byte[] topic, byte[] pattern) {
        if (topic.length == pattern.length && !hasWildcard(pattern)) {
            return Arrays.equals(topic, pattern);
        }
        return isMatchingGreedy(topic, pattern);
    }

    private static boolean hasWildcard(byte[] pattern) {
        for (byte b : pattern) {
            if (b == STAR || b == QUESTION) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMatchingGreedy(byte[] topic, byte[] pattern) {
        int i = 0;
        int j = 0;
        int star = -1;
        int match = 0;
        while (i < topic.length) {
            if (j < pattern.length && (pattern[j] == QUESTION || pattern[j] == topic[i])) {
                i++;
                j++;
            } else if (j < pattern.length && pattern[j] == STAR) {
                star = j;
                match = i;
                j++;
            } else if (star >= 0) {
                j = star + 1;
                match++;
                i = match;
            } else {
                return false;
            }
        }
        while (j < pattern.length && pattern[j] == STAR) {
            j++;
        }
        return j == pattern.length;
    }
}
