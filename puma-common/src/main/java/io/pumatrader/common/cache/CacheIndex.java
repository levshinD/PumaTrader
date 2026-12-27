// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/index.rs @ 3bc9d273
//              nautilus_trader/crates/common/src/cache/filter.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The cache's order and position index ({@code CacheIndex}): who owns what, and which status
 * bucket each order and position is in. The cache keeps it in step with its orders and positions.
 *
 * <p>Maps and sets here are only read by key or copied into a result the caller sorts, so no hash
 * order reaches output.
 */
final class CacheIndex {

    final Map<Venue, Set<ClientOrderId>> venueOrders = new HashMap<>();
    final Map<Venue, Set<PositionId>> venuePositions = new HashMap<>();
    final Map<VenueOrderId, ClientOrderId> venueOrderIds = new HashMap<>();
    final Map<ClientOrderId, VenueOrderId> clientOrderIds = new HashMap<>();
    final Map<ClientOrderId, PositionId> orderPosition = new HashMap<>();
    final Map<ClientOrderId, StrategyId> orderStrategy = new HashMap<>();
    final Map<ClientOrderId, ClientId> orderClient = new HashMap<>();
    final Map<PositionId, StrategyId> positionStrategy = new HashMap<>();
    final Map<PositionId, OmsType> positionOms = new HashMap<>();
    final Map<PositionId, Set<ClientOrderId>> positionOrders = new HashMap<>();
    final Map<InstrumentId, Set<ClientOrderId>> instrumentOrders = new HashMap<>();
    final Map<InstrumentId, Set<PositionId>> instrumentPositions = new HashMap<>();
    final Map<StrategyId, Set<ClientOrderId>> strategyOrders = new HashMap<>();
    final Map<StrategyId, Set<PositionId>> strategyPositions = new HashMap<>();
    final Map<AccountId, Set<ClientOrderId>> accountOrders = new HashMap<>();
    final Map<AccountId, Set<PositionId>> accountPositions = new HashMap<>();
    final Map<ExecAlgorithmId, Set<ClientOrderId>> execAlgorithmOrders = new HashMap<>();
    final Map<ClientOrderId, Set<ClientOrderId>> execSpawnOrders = new HashMap<>();
    final Set<ClientOrderId> orders = new HashSet<>();
    final Set<ClientOrderId> ordersActiveLocal = new HashSet<>();
    final Set<ClientOrderId> ordersOpen = new HashSet<>();
    final Set<ClientOrderId> ordersClosed = new HashSet<>();
    final Set<ClientOrderId> ordersEmulated = new HashSet<>();
    final Set<ClientOrderId> ordersInflight = new HashSet<>();
    final Set<ClientOrderId> ordersPendingCancel = new HashSet<>();
    final Set<PositionId> positions = new HashSet<>();
    final Set<PositionId> positionsOpen = new HashSet<>();
    final Set<PositionId> positionsClosed = new HashSet<>();
    final Set<StrategyId> strategies = new HashSet<>();
    final Set<ExecAlgorithmId> execAlgorithms = new HashSet<>();

    /** Empties every map and set. */
    void clear() {
        venueOrders.clear();
        venuePositions.clear();
        venueOrderIds.clear();
        clientOrderIds.clear();
        orderPosition.clear();
        orderStrategy.clear();
        orderClient.clear();
        positionStrategy.clear();
        positionOms.clear();
        positionOrders.clear();
        instrumentOrders.clear();
        instrumentPositions.clear();
        strategyOrders.clear();
        strategyPositions.clear();
        accountOrders.clear();
        accountPositions.clear();
        execAlgorithmOrders.clear();
        execSpawnOrders.clear();
        orders.clear();
        ordersActiveLocal.clear();
        ordersOpen.clear();
        ordersClosed.clear();
        ordersEmulated.clear();
        ordersInflight.clear();
        ordersPendingCancel.clear();
        positions.clear();
        positionsOpen.clear();
        positionsClosed.clear();
        strategies.clear();
        execAlgorithms.clear();
    }

    /** The bucket for {@code key}, created empty when missing ({@code entry().or_default()}). */
    static <K, V> Set<V> bucket(Map<K, Set<V>> buckets, K key) {
        Set<V> bucket = buckets.get(key);
        if (bucket == null) {
            bucket = new HashSet<>();
            buckets.put(key, bucket);
        }
        return bucket;
    }

    /**
     * Removes {@code member} from the bucket for {@code key} ({@code remove_from_bucket}).
     *
     * @return whether the bucket exists and is now empty
     */
    static <K, V> boolean removeFromBucket(Map<K, Set<V>> buckets, K key, V member) {
        Set<V> bucket = buckets.get(key);
        if (bucket == null) {
            return false;
        }
        bucket.remove(member);
        return bucket.isEmpty();
    }

    /** The order IDs in {@code bucket} that pass {@code filter}, unsorted. */
    List<ClientOrderId> orderIds(Set<ClientOrderId> bucket, QueryFilter filter) {
        List<Set<ClientOrderId>> sources = orderSources(filter);
        return sources == null ? List.of() : intersect(bucket, sources, id -> true);
    }

    /** The order IDs in {@code bucket} that pass {@code filter} and {@code extra}, unsorted. */
    List<ClientOrderId> orderIds(Set<ClientOrderId> bucket, QueryFilter filter,
            Predicate<ClientOrderId> extra) {
        List<Set<ClientOrderId>> sources = orderSources(filter);
        return sources == null ? List.of() : intersect(bucket, sources, extra);
    }

    /** How many order IDs in {@code bucket} pass {@code filter} and {@code extra}. */
    int countOrderIds(Set<ClientOrderId> bucket, QueryFilter filter,
            Predicate<ClientOrderId> extra) {
        List<Set<ClientOrderId>> sources = orderSources(filter);
        return sources == null ? 0 : count(bucket, sources, extra);
    }

    /** How many position IDs in {@code bucket} pass {@code filter} and {@code extra}. */
    int countPositionIds(Set<PositionId> bucket, QueryFilter filter,
            Predicate<PositionId> extra) {
        List<Set<PositionId>> sources = positionSources(filter);
        return sources == null ? 0 : count(bucket, sources, extra);
    }

    /** The position IDs in {@code bucket} that pass {@code filter} and {@code extra}, unsorted. */
    List<PositionId> positionIds(Set<PositionId> bucket, QueryFilter filter,
            Predicate<PositionId> extra) {
        List<Set<PositionId>> sources = positionSources(filter);
        return sources == null ? List.of() : intersect(bucket, sources, extra);
    }

    /**
     * The index sets a filter selects ({@code collect_order_filter_sources}), or null when a
     * filter names a value with no bucket, which matches nothing.
     */
    private @Nullable List<Set<ClientOrderId>> orderSources(QueryFilter filter) {
        return sources(filter, venueOrders, instrumentOrders, strategyOrders, accountOrders);
    }

    private @Nullable List<Set<PositionId>> positionSources(QueryFilter filter) {
        return sources(filter, venuePositions, instrumentPositions, strategyPositions,
                accountPositions);
    }

    private static <T> @Nullable List<Set<T>> sources(QueryFilter filter,
            Map<Venue, Set<T>> byVenue, Map<InstrumentId, Set<T>> byInstrument,
            Map<StrategyId, Set<T>> byStrategy, Map<AccountId, Set<T>> byAccount) {
        List<Set<T>> sources = new ArrayList<>(4);
        if (!addSource(sources, byVenue, filter.venue())
                || !addSource(sources, byInstrument, filter.instrumentId())
                || !addSource(sources, byStrategy, filter.strategyId())
                || !addSource(sources, byAccount, filter.accountId())) {
            return null;
        }
        return sources;
    }

    /** Adds the bucket for {@code key}; false when a key is given but has no bucket. */
    private static <K, T> boolean addSource(List<Set<T>> sources, Map<K, Set<T>> buckets,
            @Nullable K key) {
        if (key == null) {
            return true;
        }
        Set<T> bucket = buckets.get(key);
        if (bucket == null) {
            return false;
        }
        sources.add(bucket);
        return true;
    }

    /** The members of {@code bucket} in every source that pass {@code extra}, smallest first. */
    private static <T> List<T> intersect(Set<T> bucket, List<Set<T>> sources, Predicate<T> extra) {
        Set<T> driver = smallest(bucket, sources);
        List<T> result = new ArrayList<>(Math.min(driver.size(), 16));
        for (T id : driver) {
            if (bucket.contains(id) && inAll(sources, id) && extra.test(id)) {
                result.add(id);
            }
        }
        return result;
    }

    /** How many members {@link #intersect} would return, without collecting them. */
    private static <T> int count(Set<T> bucket, List<Set<T>> sources, Predicate<T> extra) {
        int count = 0;
        for (T id : smallest(bucket, sources)) {
            if (bucket.contains(id) && inAll(sources, id) && extra.test(id)) {
                count++;
            }
        }
        return count;
    }

    /** The smallest of {@code bucket} and {@code sources}, which drives an intersection. */
    private static <T> Set<T> smallest(Set<T> bucket, List<Set<T>> sources) {
        Set<T> driver = bucket;
        for (Set<T> source : sources) {
            if (source.size() < driver.size()) {
                driver = source;
            }
        }
        return driver;
    }

    private static <T> boolean inAll(List<Set<T>> sources, T id) {
        for (Set<T> source : sources) {
            if (!source.contains(id)) {
                return false;
            }
        }
        return true;
    }
}
