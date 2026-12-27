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

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.SequencedSet;

/**
 * A set of at most {@code capacity} entries that evicts the oldest at capacity
 * ({@code FifoCache}). Adding an entry already present does not refresh its position, and removing
 * one frees its slot.
 *
 * @param <T> the entry type, with value equality
 */
public final class FifoCache<T> {

    private final int capacity;
    private final SequencedSet<T> entries = new LinkedHashSet<>();

    /**
     * @throws IllegalArgumentException if {@code capacity} is not positive
     */
    public FifoCache(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("FifoCache capacity must be greater than zero");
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

    public boolean contains(T entry) {
        return entries.contains(entry);
    }

    /**
     * Adds an entry, evicting the oldest at capacity.
     *
     * @return true if the entry is new, false if it was already present (and nothing changed)
     */
    public boolean insert(T entry) {
        if (entries.contains(entry)) {
            return false;
        }
        if (entries.size() == capacity) {
            entries.removeFirst();
        }
        entries.addLast(entry);
        return true;
    }

    /** Adds an entry; a no-op if it is already present. */
    public void add(T entry) {
        insert(entry);
    }

    public void remove(T entry) {
        entries.remove(entry);
    }

    public void clear() {
        entries.clear();
    }

    /** The entries, oldest first. */
    public Iterator<T> iterator() {
        return java.util.Collections.unmodifiableSequencedSet(entries).iterator();
    }
}
