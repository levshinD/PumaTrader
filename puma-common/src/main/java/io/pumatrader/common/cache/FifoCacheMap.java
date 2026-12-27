// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/fifo.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;

/**
 * A map of at most {@code capacity} entries that evicts the oldest at capacity
 * ({@code FifoCacheMap}). Updating a key keeps its eviction position, and removing one frees its
 * slot.
 *
 * <p>Upstream iterates in arbitrary order; this map iterates oldest first, as upstream's
 * {@code drain} already returns.
 *
 * @param <K> the key type, with value equality
 * @param <V> the value type
 */
public final class FifoCacheMap<K, V> {

    private final int capacity;
    private final SequencedMap<K, V> entries = new LinkedHashMap<>();

    /**
     * @throws IllegalArgumentException if {@code capacity} is not positive
     */
    public FifoCacheMap(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("FifoCacheMap capacity must be greater than zero");
        }
        this.capacity = capacity;
    }

    public int capacity() {
        return capacity;
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public boolean containsKey(K key) {
        return entries.containsKey(key);
    }

    /** The value for {@code key}, or null. */
    public @Nullable V get(K key) {
        return entries.get(key);
    }

    /**
     * Puts a value. An existing key keeps its position; a new key at capacity evicts the oldest.
     */
    public void insert(K key, V value) {
        insertWithEviction(key, value);
    }

    /** As {@link #insert}, returning the evicted value, or null when nothing was evicted. */
    @Nullable V insertWithEviction(K key, V value) {
        if (entries.containsKey(key)) {
            entries.put(key, value);
            return null;
        }
        V evicted = null;
        if (entries.size() == capacity) {
            Map.Entry<K, V> oldest = entries.pollFirstEntry();
            evicted = oldest == null ? null : oldest.getValue();
        }
        entries.put(key, value);
        return evicted;
    }

    /** Removes a key, returning its value, or null if absent. */
    public @Nullable V remove(K key) {
        return entries.remove(key);
    }

    public void clear() {
        entries.clear();
    }

    /** The entries, oldest first, as an unmodifiable view. */
    public SequencedMap<K, V> entries() {
        return Collections.unmodifiableSequencedMap(entries);
    }

    /** Removes and returns every entry, oldest first. */
    public List<Map.Entry<K, V>> drain() {
        List<Map.Entry<K, V>> drained = new ArrayList<>(entries.size());
        for (Map.Entry<K, V> entry : entries.entrySet()) {
            drained.add(Map.entry(entry.getKey(), entry.getValue()));
        }
        entries.clear();
        return drained;
    }
}
