// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/config.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

/** The cache's capacity range, {@code [1, 1_000_000]} ({@code check_cache_data_capacity}). */
final class Capacity {

    /** The largest history a cache keeps per key. */
    static final int MAX = 1_000_000;

    private Capacity() { }

    static boolean isValid(long capacity) {
        return capacity >= 1 && capacity <= MAX;
    }

    /**
     * Checks a capacity, as upstream's {@code check_in_range_inclusive_usize}.
     *
     * @throws IllegalArgumentException if it is outside {@code [1, 1_000_000]}
     */
    static int check(long capacity, String param) {
        if (!isValid(capacity)) {
            throw new IllegalArgumentException("invalid usize for '" + param
                    + "' not in range [1, " + MAX + "], was " + capacity);
        }
        return (int) capacity;
    }
}
