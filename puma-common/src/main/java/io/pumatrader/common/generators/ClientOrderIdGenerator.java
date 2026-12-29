// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/generators/client_order_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.generators;

import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;

/**
 * Generates client order IDs ({@code ClientOrderIdGenerator}):
 * {@code O-{date}-{time}-{trader tag}-{strategy tag}-{count}}, from the clock's time in UTC.
 * The hyphens can be left out, and a UUID can be used instead.
 *
 * <p>UUIDs come from a seeded source, where upstream draws them at random. They do not advance the
 * count.
 *
 * <p>Owned by the engine thread; not thread-safe.
 */
public final class ClientOrderIdGenerator {

    private final SequenceIds ids;
    private final UuidSource uuids;
    private final boolean useUuids;
    private final boolean useHyphens;

    /**
     * Creates a generator whose first ID has the count {@code initialCount + 1}.
     *
     * @throws IllegalArgumentException if {@code initialCount} is negative
     */
    public ClientOrderIdGenerator(
            TraderId traderId,
            StrategyId strategyId,
            long initialCount,
            Clock clock,
            UuidSource uuids,
            boolean useUuids,
            boolean useHyphens) {
        this.ids = new SequenceIds(
                "O", traderId.tag(), strategyId.tag(), initialCount, clock, useHyphens);
        this.uuids = Objects.requireNonNull(uuids, "uuids");
        this.useUuids = useUuids;
        this.useHyphens = useHyphens;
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
     * Raises the count to the highest in {@code clientOrderIds} among those with this generator's
     * format and tags. It never lowers the count.
     */
    public void restoreCount(Iterable<ClientOrderId> clientOrderIds) {
        clientOrderIds.forEach(id -> ids.restore(id.value()));
    }

    /** Sets the count back to zero. */
    public void reset() {
        ids.setCount(0);
    }

    /** The next ID. */
    public ClientOrderId generate() {
        if (useUuids) {
            String uuid = uuids.next().toString();
            return new ClientOrderId(useHyphens ? uuid : uuid.replace("-", ""));
        }
        return new ClientOrderId(ids.next());
    }
}
