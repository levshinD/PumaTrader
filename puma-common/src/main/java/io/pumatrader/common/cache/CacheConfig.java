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

import java.util.ArrayList;
import java.util.List;

/**
 * The cache's configuration: the history length per instrument for quotes, trades, mark, index
 * and funding prices, the history length per bar type, and whether {@link Cache#reset} also drops
 * instruments and currencies. The persistence settings join with the database in phase 6.
 *
 * @param dataCapacity the history length per instrument, in {@code [1, 1_000_000]}
 * @param barCapacity the history length per bar type, in {@code [1, 1_000_000]}
 * @param dropInstrumentsOnReset whether a reset also clears instruments and currencies
 */
public record CacheConfig(int dataCapacity, int barCapacity, boolean dropInstrumentsOnReset) {

    /** The default history length, upstream's 10,000. */
    public static final int DEFAULT_CAPACITY = 10_000;

    /**
     * Validates the capacities ({@code CacheConfig::validate}).
     *
     * @throws IllegalArgumentException with upstream's message if a capacity is out of range
     */
    public CacheConfig {
        List<String> errors = new ArrayList<>(2);
        rangeError(errors, "data_capacity", dataCapacity);
        rangeError(errors, "bar_capacity", barCapacity);
        if (errors.size() == 1) {
            throw new IllegalArgumentException(errors.getFirst());
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "multiple config validation errors: " + String.join("; ", errors));
        }
    }

    /** The defaults: capacities of 10,000, and instruments dropped on reset. */
    public static CacheConfig defaults() {
        return new CacheConfig(DEFAULT_CAPACITY, DEFAULT_CAPACITY, true);
    }

    /** This configuration with another data capacity. */
    public CacheConfig withDataCapacity(int capacity) {
        return new CacheConfig(capacity, barCapacity, dropInstrumentsOnReset);
    }

    /** This configuration with another bar capacity. */
    public CacheConfig withBarCapacity(int capacity) {
        return new CacheConfig(dataCapacity, capacity, dropInstrumentsOnReset);
    }

    /** This configuration with another reset rule. */
    public CacheConfig withDropInstrumentsOnReset(boolean drop) {
        return new CacheConfig(dataCapacity, barCapacity, drop);
    }

    private static void rangeError(List<String> errors, String field, int value) {
        if (!Capacity.isValid(value)) {
            errors.add("invalid " + field + ": must be in range [1, " + Capacity.MAX + "], was "
                    + value);
        }
    }
}
