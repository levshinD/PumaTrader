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
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import org.junit.jupiter.api.Test;

/** Upstream's {@code fifo.rs} set tests and {@code prop_set_operations_match_reference}. */
class FifoCacheTest {

    private static FifoCache<Integer> cache(int capacity, int... ids) {
        FifoCache<Integer> cache = new FifoCache<>(capacity);
        for (int id : ids) {
            cache.add(id);
        }
        return cache;
    }

    @Test
    void addAndContains() {
        FifoCache<Integer> cache = cache(4, 1, 2, 3);

        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.contains(2)).isTrue();
        assertThat(cache.contains(3)).isTrue();
        assertThat(cache.contains(4)).isFalse();
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void insertReportsWhetherIdIsNew() {
        FifoCache<Integer> cache = new FifoCache<>(4);

        assertThat(cache.insert(1)).isTrue();
        assertThat(cache.insert(1)).isFalse();
        assertThat(cache.insert(2)).isTrue();
        assertThat(cache.size()).isEqualTo(2);
    }

    @Test
    void evictionAtCapacity() {
        FifoCache<Integer> cache = cache(3, 1, 2, 3);
        assertThat(cache.size()).isEqualTo(3);

        cache.add(4);

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.contains(2)).isTrue();
        assertThat(cache.contains(3)).isTrue();
        assertThat(cache.contains(4)).isTrue();
    }

    @Test
    void duplicateAddIsNoop() {
        FifoCache<Integer> cache = cache(3, 1, 2, 1);

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.contains(2)).isTrue();
    }

    @Test
    void remove() {
        FifoCache<Integer> cache = cache(4, 1, 2, 3);

        cache.remove(2);

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.contains(2)).isFalse();
        assertThat(cache.contains(3)).isTrue();
    }

    @Test
    void removeNonexistentIsNoop() {
        FifoCache<Integer> cache = cache(4, 1);

        cache.remove(99);

        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void capacity() {
        assertThat(new FifoCache<Integer>(10).capacity()).isEqualTo(10);
    }

    /** Upstream rejects a zero capacity at compile time. */
    @Test
    void zeroCapacityIsRejected() {
        assertThatThrownBy(() -> new FifoCache<Integer>(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("FifoCache capacity must be greater than zero");
    }

    @Test
    void isEmpty() {
        FifoCache<Integer> cache = new FifoCache<>(4);
        assertThat(cache.isEmpty()).isTrue();

        cache.add(1);

        assertThat(cache.isEmpty()).isFalse();
    }

    @Test
    void capacityOneEvictsImmediately() {
        FifoCache<Integer> cache = cache(1, 1);
        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.size()).isEqualTo(1);

        cache.add(2);

        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.contains(2)).isTrue();
        assertThat(cache.size()).isEqualTo(1);
    }

    @Test
    void sequentialEvictionOrder() {
        FifoCache<Integer> cache = cache(3, 1, 2, 3);

        cache.add(4);
        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.contains(2)).isTrue();

        cache.add(5);
        assertThat(cache.contains(2)).isFalse();
        assertThat(cache.contains(3)).isTrue();

        cache.add(6);
        assertThat(cache.contains(3)).isFalse();
        assertThat(cache.contains(4)).isTrue();
        assertThat(cache.contains(5)).isTrue();
        assertThat(cache.contains(6)).isTrue();
    }

    @Test
    void removeThenReadd() {
        FifoCache<Integer> cache = cache(3, 1, 2);

        cache.remove(1);
        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.size()).isEqualTo(1);

        cache.add(1);
        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.size()).isEqualTo(2);
    }

    @Test
    void removeFreesSlotForNewElement() {
        FifoCache<Integer> cache = cache(3, 1, 2, 3);
        cache.remove(2);
        assertThat(cache.size()).isEqualTo(2);

        cache.add(4);

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.contains(1)).isTrue();
        assertThat(cache.contains(3)).isTrue();
        assertThat(cache.contains(4)).isTrue();
    }

    @Test
    void duplicateInsertDoesNotRefreshPosition() {
        FifoCache<Integer> cache = new FifoCache<>(3);
        assertThat(cache.insert(1)).isTrue();
        assertThat(cache.insert(2)).isTrue();
        assertThat(cache.insert(3)).isTrue();

        assertThat(cache.insert(1)).isFalse();
        assertThat(cache.insert(4)).isTrue();

        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.contains(2)).isTrue();
        assertThat(cache.contains(3)).isTrue();
        assertThat(cache.contains(4)).isTrue();
    }

    @Test
    void interleavedAddRemove() {
        FifoCache<Integer> cache = new FifoCache<>(4);
        cache.add(1);
        cache.add(2);
        cache.remove(1);
        cache.add(3);
        cache.add(4);
        cache.remove(3);
        cache.add(5);

        assertThat(cache.contains(1)).isFalse();
        assertThat(cache.contains(2)).isTrue();
        assertThat(cache.contains(3)).isFalse();
        assertThat(cache.contains(4)).isTrue();
        assertThat(cache.contains(5)).isTrue();
        assertThat(cache.size()).isEqualTo(3);
    }

    @Test
    void removeAllElements() {
        FifoCache<Integer> cache = cache(3, 1, 2, 3);
        cache.remove(1);
        cache.remove(2);
        cache.remove(3);

        assertThat(cache.isEmpty()).isTrue();
        assertThat(cache.size()).isZero();
    }

    @Test
    void stringType() {
        FifoCache<String> cache = new FifoCache<>(2);
        cache.add("hello");
        cache.add("world");
        assertThat(cache.contains("hello")).isTrue();
        assertThat(cache.contains("world")).isTrue();

        cache.add("foo");

        assertThat(cache.contains("hello")).isFalse();
    }

    @Test
    void iteratesOldestFirst() {
        FifoCache<Integer> cache = cache(3, 1, 2, 3, 4);
        List<Integer> seen = new ArrayList<>();
        cache.iterator().forEachRemaining(seen::add);

        assertThat(seen).containsExactly(2, 3, 4);
    }

    /** {@code prop_set_operations_match_reference}: capacity 8, ids below 50, up to 100 ops. */
    @Property
    void setOperationsMatchReference(@ForAll @Size(max = 99)
            List<@IntRange(min = 0, max = 99) Integer> operations) {
        FifoCache<Integer> cache = new FifoCache<>(8);
        List<Integer> expectedOrder = new ArrayList<>();
        for (int operation : operations) {
            int id = operation % 50;
            if (operation < 50) {
                cache.add(id);
                if (!expectedOrder.contains(id)) {
                    if (expectedOrder.size() == cache.capacity()) {
                        expectedOrder.removeLast();
                    }
                    expectedOrder.addFirst(id);
                }
            } else {
                cache.remove(id);
                expectedOrder.remove(Integer.valueOf(id));
            }
            assertThat(cache.size()).isEqualTo(expectedOrder.size());
            assertThat(cache.isEmpty()).isEqualTo(expectedOrder.isEmpty());
            for (int candidate = 0; candidate < 50; candidate++) {
                assertThat(cache.contains(candidate)).isEqualTo(expectedOrder.contains(candidate));
            }
        }
    }
}
