// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.position.PositionTestKit;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Upstream's order and position helpers from the cache tests ({@code build_filter_order},
 * {@code promote_to_open}, {@code populate_orders_universe}, {@code closed_order_in_cache} and the
 * rest).
 *
 * <p>Upstream's cache holds clones, so a test's order and the cached one diverge once the test
 * applies an event to its own copy. The Java cache holds the instance it is given, so the tests
 * take a {@link OrderTestKit#replay(Order)} copy where upstream relies on that divergence.
 */
final class CacheOrderStubs {

    static final AccountId SIM_001 = new AccountId("SIM-001");

    private CacheOrderStubs() { }

    /** {@code audusd_sim}: its terms on a linear perpetual, as in the model tests. */
    static CryptoPerpetual audusdSim() {
        return PositionTestKit.audusdSim();
    }

    /** {@code make_pair}: a USD-quoted perpetual with price precision 2 and size precision 4. */
    static CryptoPerpetual pair(String instrumentId) {
        InstrumentId id = InstrumentId.parse(instrumentId);
        return CryptoPerpetual.builder()
                .instrumentId(id)
                .rawSymbol(new Symbol(id.symbol().value()))
                .baseCurrency(Currency.USD)
                .quoteCurrency(Currency.EUR)
                .settlementCurrency(Currency.EUR)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(4)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.0001"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** {@code TestOrderEventStubs::submitted}. */
    static void submit(MutableOrder order, AccountId accountId) {
        order.apply(event(order).account(accountId).submitted());
    }

    /** {@code TestOrderEventStubs::accepted}. */
    static void accept(MutableOrder order, AccountId accountId, VenueOrderId venueOrderId) {
        order.apply(event(order).account(accountId).venueOrderId(venueOrderId).accepted());
    }

    /** {@code TestOrderEventStubs::filled} with the instrument's quote currency. */
    static OrderTestKit.FillBuilder filled(Order order, Instrument instrument) {
        return fill(order).currency(instrument.quoteCurrency());
    }

    /** {@code build_filter_order}: a one-lot limit at 1.00000. */
    static MutableOrder filterOrder(String instrumentId, OrderSide side, String clientOrderId,
            @Nullable StrategyId strategyId, @Nullable ExecAlgorithmId execAlgorithmId) {
        OrderTestKit.OrderBuilder builder = OrderTestKit.limit()
                .instrumentId(InstrumentId.parse(instrumentId))
                .side(side)
                .price("1.00000")
                .quantity("1")
                .clientOrderId(clientOrderId);
        if (strategyId != null) {
            builder.strategyId(strategyId);
        }
        if (execAlgorithmId != null) {
            builder.execAlgorithmId(execAlgorithmId).execSpawnId(new ClientOrderId(clientOrderId));
        }
        return builder.build();
    }

    /** {@code promote_to_open}: submitted, then accepted with {@code venueOrderId}. */
    static void promoteToOpen(Cache cache, Order order, AccountId accountId, String venueOrderId) {
        cache.updateOrder(event(order).account(accountId).submitted());
        cache.updateOrder(event(order).account(accountId)
                .venueOrderId(new VenueOrderId(venueOrderId)).accepted());
    }

    /** {@code TestOrdersGenerator}: {@code count} instruments per venue, each with orders. */
    static List<MutableOrder> generateOrders(List<Venue> venues, int instrumentsPerVenue,
            int ordersPerInstrument) {
        List<MutableOrder> orders = new ArrayList<>();
        for (Venue venue : venues) {
            for (int i = 0; i < instrumentsPerVenue; i++) {
                InstrumentId instrumentId = InstrumentId.parse("SYMBOL-" + i + "." + venue);
                for (int n = 0; n < ordersPerInstrument; n++) {
                    orders.add(OrderTestKit.limit()
                            .quantity("1")
                            .price("1")
                            .instrumentId(instrumentId)
                            .clientOrderId("O-" + instrumentId + "-" + n)
                            .build());
                }
            }
        }
        return orders;
    }

    /** The venues, instruments and strategy {@link #populateOrdersUniverse} uses. */
    record Universe(Venue venueA, Venue venueB, InstrumentId instA, InstrumentId instB,
            StrategyId strategy) { }

    /** {@code populate_orders_universe}: one open and one initialized order per venue. */
    static Universe populateOrdersUniverse(Cache cache) {
        StrategyId strategy = new StrategyId("S-CONS-001");
        MutableOrder aOpen =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-A-OPEN", strategy, null);
        MutableOrder bOpen =
                filterOrder("SYMBOL-1.VENUE-B", OrderSide.SELL, "O-B-OPEN", strategy, null);
        MutableOrder aInit =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-A-INIT", strategy, null);
        MutableOrder bInit =
                filterOrder("SYMBOL-1.VENUE-B", OrderSide.SELL, "O-B-INIT", strategy, null);
        for (MutableOrder order : List.of(aOpen, bOpen, aInit, bInit)) {
            cache.addOrder(order, null, null, false);
        }
        promoteToOpen(cache, aOpen, SIM_001, "V-A-1");
        promoteToOpen(cache, bOpen, SIM_001, "V-B-1");
        return new Universe(new Venue("VENUE-A"), new Venue("VENUE-B"),
                InstrumentId.parse("SYMBOL-1.VENUE-A"), InstrumentId.parse("SYMBOL-1.VENUE-B"),
                strategy);
    }

    /** {@code closed_order_in_cache}: a limit order submitted, accepted and filled. */
    static Order closedOrderInCache(Cache cache, Instrument instrument, String clientOrderId) {
        MutableOrder order = OrderTestKit.limit()
                .instrumentId(instrument.id())
                .side(OrderSide.BUY)
                .price("1.00000")
                .quantity("100000")
                .clientOrderId(clientOrderId)
                .build();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).account(SIM_001).submitted());
        cache.updateOrder(event(order).account(SIM_001)
                .venueOrderId(new VenueOrderId("V-" + clientOrderId)).accepted());
        cache.updateOrder(filled(order, instrument).tradeId("T-CLOSED-1").lastPx("1.00000")
                .build());
        assertThat(order.isClosed()).isTrue();
        return order;
    }

    /** {@code closed_position_in_cache}: a position opened, then flattened. */
    static PositionId closedPositionInCache(Cache cache, Instrument instrument,
            String positionId) {
        Order open = market(instrument, OrderSide.BUY, "100000");
        MutablePosition position = new MutablePosition(instrument, filled(open, instrument)
                .tradeId("T-OPEN-1").positionId(positionId).lastPx("1.00000")
                .ts(1_000_000_000L).build());
        cache.addPosition(position, OmsType.NETTING);
        Order close = market(instrument, OrderSide.SELL, "100000");
        position.apply(filled(close, instrument).tradeId("T-CLOSE-1").positionId(positionId)
                .lastPx("1.00010").ts(2_000_000_000L).build());
        cache.updatePosition(position);
        return position.id();
    }

    /** {@code snapshot_test_position}: AUD/USD bought 100,000 at 1.00000, position P-1. */
    static MutablePosition snapshotTestPosition() {
        CryptoPerpetual instrument = audusdSim();
        Order order = market(instrument, OrderSide.BUY, "100000");
        return new MutablePosition(instrument, filled(order, instrument).tradeId("T-1")
                .positionId("P-1").lastPx("1.00000").ts(1_000_000_000L).build());
    }

    static MutableOrder market(Instrument instrument, OrderSide side, String quantity) {
        return OrderTestKit.market().instrumentId(instrument.id()).side(side)
                .quantity(qty(quantity)).build();
    }

    /** A position opened by one market order's fill. */
    static MutablePosition position(Instrument instrument, OrderSide side, String quantity,
            String tradeId, String positionId, String price) {
        Order order = market(instrument, side, quantity);
        OrderFilled fill = filled(order, instrument).tradeId(tradeId).positionId(positionId)
                .lastPx(price).build();
        return new MutablePosition(instrument, fill);
    }

    static Set<ClientOrderId> orderIds(Collection<? extends Order> orders) {
        return ids(orders, Order::clientOrderId);
    }

    static <T, I> Set<I> ids(Collection<? extends T> items, Function<T, I> id) {
        Set<I> result = new HashSet<>();
        for (T item : items) {
            result.add(id.apply(item));
        }
        return result;
    }

    /**
     * {@code assert_orders_apis_consistent}: every bucket's IDs, orders, count and {@code has}
     * agree. Upstream also compares its borrowed views and iterators, which Java does not have.
     */
    static void assertOrdersApisConsistent(Cache cache, QueryFilter filter) {
        record Bucket(String label, Function<QueryFilter, List<ClientOrderId>> ids,
                Function<QueryFilter, List<Order>> orders, Function<QueryFilter, Integer> count,
                Function<QueryFilter, Boolean> has) { }
        List<Bucket> buckets = List.of(
                new Bucket("all", cache::clientOrderIds, f -> cache.orders(f, null),
                        f -> cache.ordersTotalCount(f, null), f -> cache.hasOrders(f, null)),
                new Bucket("open", cache::clientOrderIdsOpen, f -> cache.ordersOpen(f, null),
                        f -> cache.ordersOpenCount(f, null), f -> cache.hasOrdersOpen(f, null)),
                new Bucket("closed", cache::clientOrderIdsClosed,
                        f -> cache.ordersClosed(f, null), f -> cache.ordersClosedCount(f, null),
                        f -> cache.hasOrdersClosed(f, null)),
                new Bucket("active_local", cache::clientOrderIdsActiveLocal,
                        f -> cache.ordersActiveLocal(f, null),
                        f -> cache.ordersActiveLocalCount(f, null),
                        f -> cache.hasOrdersActiveLocal(f, null)),
                new Bucket("emulated", cache::clientOrderIdsEmulated,
                        f -> cache.ordersEmulated(f, null),
                        f -> cache.ordersEmulatedCount(f, null),
                        f -> cache.hasOrdersEmulated(f, null)),
                new Bucket("inflight", cache::clientOrderIdsInflight,
                        f -> cache.ordersInflight(f, null),
                        f -> cache.ordersInflightCount(f, null),
                        f -> cache.hasOrdersInflight(f, null)));
        for (Bucket bucket : buckets) {
            List<ClientOrderId> ids = bucket.ids().apply(filter);
            String label = bucket.label() + " / " + filter;
            assertThat(bucket.orders().apply(filter)).as(label)
                    .extracting(Order::clientOrderId).containsExactlyElementsOf(ids);
            assertThat(bucket.count().apply(filter)).as(label).isEqualTo(ids.size());
            assertThat(bucket.has().apply(filter)).as(label).isEqualTo(!ids.isEmpty());
            assertThat(ids).as(label).isSorted();
        }
    }

    /** {@code assert_positions_apis_consistent}, as {@link #assertOrdersApisConsistent}. */
    static void assertPositionsApisConsistent(Cache cache, QueryFilter filter) {
        record Bucket(String label, Function<QueryFilter, List<PositionId>> ids,
                Function<QueryFilter, List<Position>> positions,
                Function<QueryFilter, Integer> count, Function<QueryFilter, Boolean> has) { }
        List<Bucket> buckets = List.of(
                new Bucket("all", cache::positionIds, f -> cache.positions(f, null),
                        f -> cache.positionsTotalCount(f, null),
                        f -> cache.hasPositions(f, null)),
                new Bucket("open", cache::positionOpenIds, f -> cache.positionsOpen(f, null),
                        f -> cache.positionsOpenCount(f, null),
                        f -> cache.hasPositionsOpen(f, null)),
                new Bucket("closed", cache::positionClosedIds,
                        f -> cache.positionsClosed(f, null),
                        f -> cache.positionsClosedCount(f, null),
                        f -> cache.hasPositionsClosed(f, null)));
        for (Bucket bucket : buckets) {
            List<PositionId> ids = bucket.ids().apply(filter);
            String label = bucket.label() + " / " + filter;
            assertThat(bucket.positions().apply(filter)).as(label)
                    .extracting(Position::id).containsExactlyElementsOf(ids);
            assertThat(bucket.count().apply(filter)).as(label).isEqualTo(ids.size());
            assertThat(bucket.has().apply(filter)).as(label).isEqualTo(!ids.isEmpty());
            assertThat(ids).as(label).isSorted();
        }
    }
}
