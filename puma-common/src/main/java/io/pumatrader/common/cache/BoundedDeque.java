// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/bounded.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * A history of at most {@code capacity} items, newest first ({@code BoundedVecDeque}). Pushing to
 * the front at capacity evicts the oldest item.
 *
 * <p>A ring buffer that grows on demand up to its capacity, doubling from 16, where upstream
 * reserves the whole capacity up front. Once full, a push allocates nothing.
 */
final class BoundedDeque<T> {

    private static final int INITIAL = 16;

    private final int capacity;
    private @Nullable Object[] items;
    private int head;
    private int size;

    /**
     * @throws IllegalArgumentException if {@code capacity} is outside {@code [1, 1_000_000]}
     */
    BoundedDeque(int capacity) {
        this.capacity = Capacity.check(capacity, "capacity");
        this.items = new Object[Math.min(INITIAL, capacity)];
    }

    int capacity() {
        return capacity;
    }

    int size() {
        return size;
    }

    boolean isEmpty() {
        return size == 0;
    }

    /** Pushes the newest item. At capacity the oldest item is evicted. */
    void pushFront(T item) {
        if (size == items.length && size < capacity) {
            grow();
        }
        head = head == 0 ? items.length - 1 : head - 1;
        items[head] = item;
        if (size < capacity) {
            size++;
        }
    }

    /** Replaces the newest item in place; does nothing when empty. */
    void replaceFront(T item) {
        if (size > 0) {
            items[head] = item;
        }
    }

    /** Replaces the item at {@code index}; does nothing when the index is out of bounds. */
    void replace(int index, T item) {
        if (index >= 0 && index < size) {
            items[slot(index)] = item;
        }
    }

    /**
     * Inserts an item at {@code index}, moving the items behind it one place toward the back. At
     * capacity the oldest item is evicted.
     *
     * @throws IndexOutOfBoundsException if {@code index} is negative or above the size
     */
    void insert(int index, T item) {
        if (index < 0 || index > size) {
            throw new IndexOutOfBoundsException(
                    "insertion index (is " + index + ") should be <= len (is " + size + ")");
        }
        if (size == items.length && size < capacity) {
            grow();
        }
        int last = size == capacity ? size - 1 : size;
        if (index == capacity) {
            return;
        }
        for (int i = last; i > index; i--) {
            items[slot(i)] = items[slot(i - 1)];
        }
        items[slot(index)] = item;
        if (size < capacity) {
            size++;
        }
    }

    /**
     * The index of the first item for which {@code predicate} is false, the items being
     * partitioned by it (a binary search, as Rust's {@code partition_point}).
     */
    int partitionPoint(Predicate<? super T> predicate) {
        int low = 0;
        int high = size;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (predicate.test(get(mid))) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    /** The newest item, or null when empty. */
    @Nullable T front() {
        return size == 0 ? null : at(head);
    }

    /** The item at {@code index} from the newest, or null when out of bounds. */
    @Nullable T peek(int index) {
        return index < 0 || index >= size ? null : at(slot(index));
    }

    /** The items, newest first, as an unmodifiable copy. */
    List<T> toList() {
        List<T> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(get(i));
        }
        return Collections.unmodifiableList(list);
    }

    private T get(int index) {
        return at(slot(index));
    }

    @SuppressWarnings({"unchecked", "NullAway"}) // only slots below size hold items
    private T at(int slot) {
        return (T) items[slot];
    }

    private int slot(int index) {
        int slot = head + index;
        return slot >= items.length ? slot - items.length : slot;
    }

    private void grow() {
        @Nullable Object[] grown = new Object[(int) Math.min(2L * items.length, capacity)];
        for (int i = 0; i < size; i++) {
            grown[i] = items[slot(i)];
        }
        items = grown;
        head = 0;
    }
}
