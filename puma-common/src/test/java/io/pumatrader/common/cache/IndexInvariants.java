// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.Position;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The checks of upstream's {@code check_integrity} that apply to the in-memory index, made
 * against the cached orders and positions. Upstream's cache tests end with
 * {@code assert!(cache.check_integrity())}; {@code check_integrity} itself arrives in phase 6,
 * so the Java tests call {@link #violations(Cache)} instead.
 */
final class IndexInvariants {

    private IndexInvariants() { }

    /** Every way the index disagrees with the cached orders and positions; empty when none. */
    static List<String> violations(Cache cache) {
        CacheIndex index = cache.index;
        List<String> out = new ArrayList<>();
        List<Order> orders = cache.orders(QueryFilter.ALL, null);
        Set<ClientOrderId> orderIds = CacheOrderStubs.orderIds(orders);
        if (!index.orders.equals(orderIds)) {
            out.add("orders index " + index.orders + " != cached " + orderIds);
        }
        for (Order order : orders) {
            ClientOrderId id = order.clientOrderId();
            expect(out, index.venueOrders, order.instrumentId().venue(), id, "venue");
            expect(out, index.instrumentOrders, order.instrumentId(), id, "instrument");
            expect(out, index.strategyOrders, order.strategyId(), id, "strategy");
            if (!order.strategyId().equals(index.orderStrategy.get(id))) {
                out.add(id + " order strategy " + index.orderStrategy.get(id));
            }
            AccountId accountId = order.accountId();
            if (accountId != null) {
                expect(out, index.accountOrders, accountId, id, "account");
            }
            if (order.execAlgorithmId() != null) {
                expect(out, index.execAlgorithmOrders, order.execAlgorithmId(), id, "algorithm");
            }
            if (order.execSpawnId() != null) {
                expect(out, index.execSpawnOrders, order.execSpawnId(), id, "spawn");
            }
            state(out, index.ordersActiveLocal, id, order.isActiveLocal(), "active local");
            state(out, index.ordersOpen, id, order.isOpen(), "open");
            state(out, index.ordersClosed, id, order.isClosed(), "closed");
            state(out, index.ordersInflight, id, order.isInflight(), "inflight");
            state(out, index.ordersEmulated, id,
                    order.emulationTrigger() != null && !order.isClosed(), "emulated");
            VenueOrderId venueOrderId = order.venueOrderId();
            if (venueOrderId != null && !id.equals(index.venueOrderIds.get(venueOrderId))) {
                out.add(venueOrderId + " maps to " + index.venueOrderIds.get(venueOrderId)
                        + ", not " + id);
            }
        }
        onlyKnown(out, index.venueOrders, orderIds, "venue orders");
        onlyKnown(out, index.instrumentOrders, orderIds, "instrument orders");
        onlyKnown(out, index.strategyOrders, orderIds, "strategy orders");
        onlyKnown(out, index.accountOrders, orderIds, "account orders");
        onlyKnown(out, index.execAlgorithmOrders, orderIds, "algorithm orders");
        onlyKnown(out, index.execSpawnOrders, orderIds, "spawn orders");
        for (Set<ClientOrderId> bucket : List.of(index.ordersActiveLocal, index.ordersOpen,
                index.ordersClosed, index.ordersInflight, index.ordersEmulated,
                index.ordersPendingCancel)) {
            if (!orderIds.containsAll(bucket)) {
                out.add("status bucket " + bucket + " holds unknown orders");
            }
        }

        List<Position> positions = cache.positions(QueryFilter.ALL, null);
        Set<PositionId> positionIds = CacheOrderStubs.ids(positions, Position::id);
        if (!index.positions.equals(positionIds)) {
            out.add("positions index " + index.positions + " != cached " + positionIds);
        }
        for (Position position : positions) {
            PositionId id = position.id();
            expect(out, index.venuePositions, position.instrumentId().venue(), id, "venue");
            expect(out, index.instrumentPositions, position.instrumentId(), id, "instrument");
            expect(out, index.accountPositions, position.accountId(), id, "account");
            state(out, index.positionsOpen, id, position.isOpen(), "open");
            state(out, index.positionsClosed, id, position.isClosed(), "closed");
            if (!index.positionStrategy.containsKey(id)) {
                out.add(id + " has no strategy");
            }
            if (!index.positionOms.containsKey(id)) {
                out.add(id + " has no OMS type");
            }
        }
        onlyKnown(out, index.instrumentPositions, positionIds, "instrument positions");
        onlyKnown(out, index.accountPositions, positionIds, "account positions");
        // Upstream lets these name a position not cached yet while an unfilled order is assigned
        // to it; it does not check the venue positions.
        Predicate<PositionId> cachedOrAssigned = id -> positionIds.contains(id)
                || index.positionOrders.getOrDefault(id, Set.of()).stream().anyMatch(o ->
                        id.equals(index.orderPosition.get(o)) && cache.order(o) != null
                                && !hasFilled(cache.order(o)));
        for (Set<PositionId> bucket : index.strategyPositions.values()) {
            bucket.stream().filter(cachedOrAssigned.negate())
                    .forEach(id -> out.add("strategy positions hold unknown " + id));
        }
        index.positionStrategy.keySet().stream().filter(cachedOrAssigned.negate())
                .forEach(id -> out.add("position strategy holds unknown " + id));
        index.positionOrders.keySet().stream().filter(cachedOrAssigned.negate())
                .forEach(id -> out.add("position orders hold unknown " + id));
        for (Map<ClientOrderId, ?> map : List.of(index.clientOrderIds, index.orderPosition,
                index.orderStrategy)) {
            map.keySet().stream().filter(id -> !orderIds.contains(id))
                    .forEach(id -> out.add("order map holds unknown " + id));
        }
        index.venueOrderIds.values().stream().filter(id -> !orderIds.contains(id))
                .forEach(id -> out.add("venue order IDs map to unknown " + id));
        return out;
    }

    /** {@code order_has_filled}: a fill was applied, or a fill void. */
    private static boolean hasFilled(Order order) {
        return order.lastTradeId() != null || order.voidedQty().isPositive();
    }

    private static <K, V> void expect(List<String> out, Map<K, Set<V>> map, K key, V member,
            String what) {
        Set<V> bucket = map.get(key);
        if (bucket == null || !bucket.contains(member)) {
            out.add(member + " missing from " + what + " bucket " + key);
        }
    }

    private static <V> void state(List<String> out, Set<V> set, V member, boolean expected,
            String what) {
        if (set.contains(member) != expected) {
            out.add(member + (expected ? " missing from " : " wrongly in ") + what);
        }
    }

    private static <K, V> void onlyKnown(List<String> out, Map<K, Set<V>> map, Set<V> known,
            String what) {
        for (Map.Entry<K, Set<V>> entry : map.entrySet()) {
            Set<V> unknown = new HashSet<>(entry.getValue());
            unknown.removeAll(known);
            if (!unknown.isEmpty()) {
                out.add(what + " " + entry.getKey() + " holds unknown " + unknown);
            }
        }
    }
}
