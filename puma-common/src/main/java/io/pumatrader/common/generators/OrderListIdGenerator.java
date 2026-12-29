// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/generators/order_list_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.generators;

import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;

/**
 * Generates order list IDs ({@code OrderListIdGenerator}):
 * {@code OL-{date}-{time}-{trader tag}-{strategy tag}-{count}}, from the clock's time in UTC.
 *
 * <p>Owned by the engine thread; not thread-safe.
 */
public final class OrderListIdGenerator {

    private final SequenceIds ids;

    /**
     * Creates a generator whose first ID has the count {@code initialCount + 1}.
     *
     * @throws IllegalArgumentException if {@code initialCount} is negative
     */
    public OrderListIdGenerator(
            TraderId traderId, StrategyId strategyId, long initialCount, Clock clock) {
        this.ids = new SequenceIds(
                "OL", traderId.tag(), strategyId.tag(), initialCount, clock, true);
    }

    /** The count in the last ID generated, or the count set since. */
    public long count() {
        return ids.count();
    }

    /**
     * Sets the count; the next ID has the one after it.
     *
     * @throws IllegalArgumentException if {@code count} is negative
     */
    public void setCount(long count) {
        ids.setCount(count);
    }

    /**
     * Raises the count to the highest in {@code orderListIds} among those with this generator's
     * format and tags. It never lowers the count.
     */
    public void restoreCount(Iterable<OrderListId> orderListIds) {
        orderListIds.forEach(id -> ids.restore(id.value()));
    }

    /** Sets the count back to zero. */
    public void reset() {
        ids.setCount(0);
    }

    /** The next ID. */
    public OrderListId generate() {
        return new OrderListId(ids.next());
    }
}
