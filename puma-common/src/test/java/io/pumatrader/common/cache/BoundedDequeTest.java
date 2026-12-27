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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import org.junit.jupiter.api.Test;

/** Upstream's {@code bounded.rs} tests and proptests, plus a list model for every operation. */
class BoundedDequeTest {

    private static BoundedDeque<Integer> filled(int capacity, int... newestLast) {
        BoundedDeque<Integer> deque = new BoundedDeque<>(capacity);
        for (int item : newestLast) {
            deque.pushFront(item);
        }
        return deque;
    }

    @Test
    void newDequeIsEmptyWithCorrectCapacity() {
        BoundedDeque<Integer> deque = new BoundedDeque<>(100);

        assertThat(deque.size()).isZero();
        assertThat(deque.front()).isNull();
        assertThat(deque.peek(0)).isNull();
        assertThat(deque.capacity()).isEqualTo(100);
    }

    @Test
    void newRejectsZeroCapacity() {
        assertThatThrownBy(() -> new BoundedDeque<Integer>(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid usize for 'capacity' not in range [1, 1000000], was 0");
    }

    @Test
    void newRejectsOversizedCapacity() {
        assertThatThrownBy(() -> new BoundedDeque<Integer>(Capacity.MAX + 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid usize for 'capacity' not in range [1, 1000000], was 1000001");
    }

    /** Upstream also checks the reservation; this deque grows on demand, so it fills one. */
    @Test
    void newAcceptsMaximumCapacity() {
        BoundedDeque<Integer> deque = new BoundedDeque<>(Capacity.MAX);
        for (int i = 0; i < Capacity.MAX + 5; i++) {
            deque.pushFront(i);
        }

        assertThat(deque.capacity()).isEqualTo(Capacity.MAX);
        assertThat(deque.size()).isEqualTo(Capacity.MAX);
        assertThat(deque.front()).isEqualTo(Capacity.MAX + 4);
        assertThat(deque.peek(Capacity.MAX - 1)).isEqualTo(5);
    }

    @Test
    void pushFrontMaintainsNewestFirstOrdering() {
        BoundedDeque<Integer> deque = filled(5, 10, 20, 30, 40, 50);

        assertThat(deque.size()).isEqualTo(5);
        assertThat(deque.front()).isEqualTo(50);
        assertThat(deque.peek(0)).isEqualTo(50);
        assertThat(deque.peek(1)).isEqualTo(40);
        assertThat(deque.peek(2)).isEqualTo(30);
        assertThat(deque.peek(3)).isEqualTo(20);
        assertThat(deque.peek(4)).isEqualTo(10);
        assertThat(deque.peek(5)).isNull();
        assertThat(deque.toList()).containsExactly(50, 40, 30, 20, 10);
    }

    @Test
    void evictionDropsOldestAndPreservesOrder() {
        BoundedDeque<Integer> deque = filled(3, 10, 20, 30);
        assertThat(deque.size()).isEqualTo(3);

        deque.pushFront(40);
        assertThat(deque.size()).isEqualTo(3);
        assertThat(deque.front()).isEqualTo(40);
        assertThat(deque.toList()).containsExactly(40, 30, 20);

        deque.pushFront(50);
        assertThat(deque.toList()).containsExactly(50, 40, 30);

        deque.pushFront(60);
        assertThat(deque.size()).isEqualTo(3);
        assertThat(deque.toList()).containsExactly(60, 50, 40);
    }

    @Test
    void capacityOneAlwaysHoldsLatest() {
        BoundedDeque<Integer> deque = new BoundedDeque<>(1);
        for (int i = 1; i <= 100; i++) {
            deque.pushFront(i);
            assertThat(deque.size()).isEqualTo(1);
            assertThat(deque.front()).isEqualTo(i);
        }
    }

    @Test
    void lenNeverExceedsCapacityUnderSustainedLoad() {
        int capacity = 50;
        BoundedDeque<Integer> deque = new BoundedDeque<>(capacity);
        for (int i = 0; i < 10_000; i++) {
            deque.pushFront(i);
            assertThat(deque.size()).isLessThanOrEqualTo(capacity);
        }

        assertThat(deque.size()).isEqualTo(capacity);
        assertThat(deque.front()).isEqualTo(9_999);
        assertThat(deque.toList().getLast()).isEqualTo(10_000 - capacity);
    }

    @Test
    void partitionPointReturnsFirstIndexFailingPredicate() {
        BoundedDeque<Integer> deque = filled(5, 10, 20, 30, 40, 50);

        assertThat(deque.partitionPoint(item -> item > 35)).isEqualTo(2);
        // an equal item fails a strictly-greater predicate at its own index
        assertThat(deque.partitionPoint(item -> item > 40)).isEqualTo(1);
        assertThat(deque.partitionPoint(item -> item > 50)).isZero();
        assertThat(deque.partitionPoint(item -> item > 0)).isEqualTo(5);
    }

    @Test
    void replaceUpdatesElementInPlace() {
        BoundedDeque<Integer> deque = filled(5, 10, 20, 30);

        deque.replace(1, 99);
        assertThat(deque.toList()).containsExactly(30, 99, 10);
        assertThat(deque.size()).isEqualTo(3);

        // out of bounds leaves the deque unchanged
        deque.replace(3, 77);
        assertThat(deque.toList()).containsExactly(30, 99, 10);
    }

    @Test
    void insertShiftsFollowingItemsTowardBack() {
        BoundedDeque<Integer> deque = filled(6, 10, 20, 30, 40);

        deque.insert(2, 25);
        // an equal item inserts before existing equals
        deque.insert(2, 25);

        assertThat(deque.toList()).containsExactly(40, 30, 25, 25, 20, 10);
        assertThat(deque.size()).isEqualTo(6);
    }

    @Test
    void insertAtCapacityEvictsOldest() {
        BoundedDeque<Integer> deque = filled(3, 10, 20, 30);

        deque.insert(1, 25);

        assertThat(deque.toList()).containsExactly(30, 25, 20);
        assertThat(deque.size()).isEqualTo(3);
    }

    @Test
    void insertPastTheEndThrows() {
        BoundedDeque<Integer> deque = filled(3, 10);

        assertThatThrownBy(() -> deque.insert(2, 5))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void replaceFrontOnEmptyDoesNothing() {
        BoundedDeque<Integer> deque = new BoundedDeque<>(3);

        deque.replaceFront(1);

        assertThat(deque.isEmpty()).isTrue();
    }

    /** {@code prop_len_never_exceeds_capacity}. */
    @Property
    void lenNeverExceedsCapacity(@ForAll @IntRange(min = 1, max = 63) int capacity,
            @ForAll @Size(max = 255) List<Short> items) {
        BoundedDeque<Short> deque = new BoundedDeque<>(capacity);
        for (Short item : items) {
            deque.pushFront(item);
            assertThat(deque.size()).isLessThanOrEqualTo(capacity);
        }
    }

    /** {@code prop_retains_latest_items_in_newest_first_order}. */
    @Property
    void retainsLatestItemsInNewestFirstOrder(@ForAll @IntRange(min = 1, max = 63) int capacity,
            @ForAll @Size(max = 255) List<Short> items) {
        BoundedDeque<Short> deque = new BoundedDeque<>(capacity);
        for (Short item : items) {
            deque.pushFront(item);
        }
        List<Short> expected = new ArrayList<>(items.reversed());
        assertThat(deque.toList()).isEqualTo(expected.subList(0, Math.min(capacity,
                expected.size())));
    }

    /** Push, insert, replace and replace-front agree with a list model, through ring growth. */
    @Property(tries = 300)
    void operationsMatchListModel(@ForAll @IntRange(min = 1, max = 40) int capacity,
            @ForAll @Size(max = 200) List<@IntRange(min = 0, max = 99) Integer> ops) {
        BoundedDeque<Integer> deque = new BoundedDeque<>(capacity);
        List<Integer> model = new ArrayList<>();
        int value = 0;
        for (int op : ops) {
            value++;
            switch (op % 4) {
                case 0 -> {
                    deque.pushFront(value);
                    model.addFirst(value);
                }
                case 1 -> {
                    int index = op % (model.size() + 1);
                    deque.insert(index, value);
                    model.add(index, value);
                }
                case 2 -> {
                    int index = op % (model.size() + 2);
                    deque.replace(index, value);
                    if (index < model.size()) {
                        model.set(index, value);
                    }
                }
                default -> {
                    deque.replaceFront(value);
                    if (!model.isEmpty()) {
                        model.set(0, value);
                    }
                }
            }
            if (model.size() > capacity) {
                model.removeLast();
            }
            assertThat(deque.toList()).isEqualTo(model);
        }
    }
}
