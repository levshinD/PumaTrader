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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import org.junit.jupiter.api.Test;

/** Upstream's {@code fifo.rs} map tests and {@code prop_map_operations_match_reference}. */
class FifoCacheMapTest {

    private static FifoCacheMap<Integer, String> threeOf(int capacity) {
        FifoCacheMap<Integer, String> cache = new FifoCacheMap<>(capacity);
        cache.insert(1, "one");
        cache.insert(2, "two");
        cache.insert(3, "three");
        return cache;
    }

    @Test
    void mapInsertAndGet() {
        FifoCacheMap<Integer, String> cache = threeOf(4);

        assertThat(cache.get(1)).isEqualTo("one");
        assertThat(cache.get(2)).isEqualTo("two");
        assertThat(cache.get(3)).isEqualTo("three");
        assertThat(cache.get(4)).isNull();
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void mapEvictionAtCapacity() {
        FifoCacheMap<Integer, String> cache = threeOf(3);
        assertThat(cache.size()).isEqualTo(3);

        cache.insert(4, "four");

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.get(1)).isNull();
        assertThat(cache.get(2)).isEqualTo("two");
        assertThat(cache.get(3)).isEqualTo("three");
        assertThat(cache.get(4)).isEqualTo("four");
    }

    @Test
    void mapUpdateExistingKey() {
        FifoCacheMap<Integer, String> cache = threeOf(3);

        cache.insert(1, "ONE");

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.get(1)).isEqualTo("ONE");
        assertThat(cache.get(2)).isEqualTo("two");
        assertThat(cache.get(3)).isEqualTo("three");
    }

    @Test
    void mapRemove() {
        FifoCacheMap<Integer, String> cache = threeOf(4);

        assertThat(cache.remove(2)).isEqualTo("two");
        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.containsKey(1)).isTrue();
        assertThat(cache.containsKey(2)).isFalse();
        assertThat(cache.containsKey(3)).isTrue();
    }

    @Test
    void mapRemoveNonexistent() {
        FifoCacheMap<Integer, String> cache = new FifoCacheMap<>(4);
        cache.insert(1, "one");

        assertThat(cache.remove(99)).isNull();
        assertThat(cache.size()).isEqualTo(1);
    }

    /** {@code test_map_get_mut}: a mutable value changed through {@code get}. */
    @Test
    void mapGetMut() {
        FifoCacheMap<Integer, StringBuilder> cache = new FifoCacheMap<>(4);
        cache.insert(1, new StringBuilder("one"));

        StringBuilder value = cache.get(1);
        assertThat(value).isNotNull();
        value.append("_modified");

        assertThat(String.valueOf(cache.get(1))).isEqualTo("one_modified");
    }

    /** {@code test_map_iter}; upstream sorts its arbitrary order, here it is oldest first. */
    @Test
    void mapIter() {
        FifoCacheMap<Integer, String> cache = threeOf(4);

        assertThat(cache.entries()).containsExactly(Map.entry(1, "one"), Map.entry(2, "two"),
                Map.entry(3, "three"));
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void mapDrainReturnsOldestFirst() {
        FifoCacheMap<Integer, String> cache = threeOf(3);
        cache.insert(4, "four"); // evicts 1
        cache.insert(3, "THREE"); // updates in place without reordering

        assertThat(cache.drain()).containsExactly(Map.entry(2, "two"), Map.entry(3, "THREE"),
                Map.entry(4, "four"));
        assertThat(cache.isEmpty()).isTrue();

        // A stale eviction order would evict the reinserted key before capacity
        cache.insert(4, "four");
        cache.insert(5, "five");
        cache.insert(6, "six");
        assertThat(cache.entries()).containsExactly(Map.entry(4, "four"), Map.entry(5, "five"),
                Map.entry(6, "six"));
    }

    @Test
    void mapCapacity() {
        assertThat(new FifoCacheMap<Integer, String>(10).capacity()).isEqualTo(10);
    }

    /** Upstream rejects a zero capacity at compile time. */
    @Test
    void mapZeroCapacityIsRejected() {
        assertThatThrownBy(() -> new FifoCacheMap<Integer, String>(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("FifoCacheMap capacity must be greater than zero");
    }

    @Test
    void mapIsEmpty() {
        FifoCacheMap<Integer, String> cache = new FifoCacheMap<>(4);
        assertThat(cache.isEmpty()).isTrue();

        cache.insert(1, "one");

        assertThat(cache.isEmpty()).isFalse();
    }

    @Test
    void mapCapacityOne() {
        FifoCacheMap<Integer, String> cache = new FifoCacheMap<>(1);
        cache.insert(1, "one");
        assertThat(cache.get(1)).isEqualTo("one");

        cache.insert(2, "two");

        assertThat(cache.get(1)).isNull();
        assertThat(cache.get(2)).isEqualTo("two");
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void mapSequentialEviction() {
        FifoCacheMap<Integer, Integer> cache = new FifoCacheMap<>(3);
        cache.insert(1, 10);
        cache.insert(2, 20);
        cache.insert(3, 30);

        cache.insert(4, 40);
        assertThat(cache.containsKey(1)).isFalse();
        assertThat(cache.containsKey(2)).isTrue();

        cache.insert(5, 50);
        assertThat(cache.containsKey(2)).isFalse();
        assertThat(cache.containsKey(3)).isTrue();
    }

    @Test
    void mapUpdateDoesNotChangeEvictionOrder() {
        FifoCacheMap<Integer, String> cache = threeOf(3);

        cache.insert(1, "ONE");
        cache.insert(4, "four");

        assertThat(cache.containsKey(1)).isFalse();
        assertThat(cache.containsKey(2)).isTrue();
        assertThat(cache.containsKey(3)).isTrue();
        assertThat(cache.containsKey(4)).isTrue();
    }

    @Test
    void mapRemoveFreesSlot() {
        FifoCacheMap<Integer, String> cache = threeOf(3);
        cache.remove(2);
        assertThat(cache.size()).isEqualTo(2);

        cache.insert(4, "four");

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.containsKey(1)).isTrue();
        assertThat(cache.containsKey(3)).isTrue();
        assertThat(cache.containsKey(4)).isTrue();
    }

    @Test
    void insertWithEvictionReturnsTheEvictedValue() {
        FifoCacheMap<Integer, String> cache = threeOf(3);

        assertThat(cache.insertWithEviction(3, "THREE")).isNull();
        assertThat(cache.insertWithEviction(4, "four")).isEqualTo("one");
    }

    /**
     * {@code prop_map_operations_match_reference}: capacity 4, keys below 50, up to 100 ops.
     * An operation below 50 inserts its key with a value from the next draw.
     */
    @Property
    void mapOperationsMatchReference(@ForAll @Size(max = 99)
            List<@IntRange(min = 0, max = 99) Integer> operations,
            @ForAll @Size(min = 99, max = 99) List<@IntRange(min = 0, max = 255) Integer> values) {
        FifoCacheMap<Integer, Integer> cache = new FifoCacheMap<>(4);
        List<Integer> expectedOrder = new ArrayList<>();
        Map<Integer, Integer> expectedValues = new HashMap<>();
        for (int i = 0; i < operations.size(); i++) {
            int operation = operations.get(i);
            int key = operation % 50;
            if (operation < 50) {
                int value = values.get(i);
                cache.insert(key, value);
                if (expectedValues.containsKey(key)) {
                    expectedValues.put(key, value);
                } else {
                    if (expectedOrder.size() == cache.capacity()) {
                        expectedValues.remove(expectedOrder.removeLast());
                    }
                    expectedOrder.addFirst(key);
                    expectedValues.put(key, value);
                }
            } else {
                cache.remove(key);
                if (expectedValues.remove(key) != null) {
                    expectedOrder.remove(Integer.valueOf(key));
                }
            }
            assertThat(cache.size()).isEqualTo(expectedValues.size());
            assertThat(cache.isEmpty()).isEqualTo(expectedValues.isEmpty());
            for (int candidate = 0; candidate < 50; candidate++) {
                assertThat(cache.get(candidate)).isEqualTo(expectedValues.get(candidate));
            }
        }
    }
}
