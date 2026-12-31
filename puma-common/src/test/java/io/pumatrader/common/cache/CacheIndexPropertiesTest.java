// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderException;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.statistics.Statistics;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

/**
 * Index property: any sequence of adds, replacements, lifecycle events and fills over a small
 * set of orders, with the positions the fills open, leaves the index equal to what the cached
 * orders and positions imply, and every query returns its matches sorted by ID.
 */
class CacheIndexPropertiesTest {

    private static final int ORDERS = 4;
    private static final int ACTIONS = 8;

    private static InstrumentId instrument(int i) {
        return InstrumentId.parse("SYMBOL-" + (i % 2) + ".VENUE-" + (i / 2 % 2 == 0 ? "A" : "B"));
    }

    private static AccountId account(int i) {
        return new AccountId("SIM-00" + (i % 2));
    }

    private static MutableOrder order(int i) {
        return OrderTestKit.limit()
                .instrumentId(instrument(i))
                .strategyId(new StrategyId("S-00" + (i % 3)))
                .clientOrderId("O-" + i)
                .side(i % 2 == 0 ? OrderSide.BUY : OrderSide.SELL)
                .price("1.00000")
                .quantity("10")
                .build();
    }

    /** Applies one action to order {@code i}; an action the order refuses changes nothing. */
    private static void act(Cache cache, int action, int i, int step) {
        ClientOrderId id = new ClientOrderId("O-" + i);
        Order cached = cache.order(id);
        try {
            switch (action) {
                case 0 -> {
                    if (cached == null) {
                        cache.addOrder(order(i), i % 2 == 0 ? new PositionId("P-" + i) : null,
                                null, false);
                    } else {
                        cache.addOrder(replay(cached), null, null, true);
                    }
                }
                case 1 -> cache.updateOrder(event(order(i)).account(account(i)).submitted());
                case 2 -> cache.updateOrder(event(order(i)).account(account(i))
                        .venueOrderId(new VenueOrderId("V-" + i)).accepted());
                case 3 -> fillAndBook(cache, cached == null ? order(i) : cached, i, step);
                case 4 -> cache.updateOrder(event(order(i)).canceled());
                case 5 -> cache.updateOrder(event(order(i)).pendingCancel());
                case 6 -> cache.updateOrder(event(order(i)).cancelRejected());
                default -> {
                    if (cached != null) {
                        cache.updateOrderPendingCancelLocal(cached);
                    }
                }
            }
        } catch (OrderException e) {
            // Not cached, an invalid transition or an overfill: the order is unchanged.
        }
    }

    /**
     * Fills the order and, as the execution engine does, opens or updates the position an even
     * order is linked to.
     */
    private static void fillAndBook(Cache cache, Order order, int i, int step) {
        boolean linked = i % 2 == 0;
        OrderTestKit.FillBuilder builder = fill(order).venueOrderId("V-" + i)
                .account(account(i).value()).tradeId("T-" + i + "-" + step).lastQty("3");
        OrderFilled fill = linked ? builder.positionId("P-" + i).build()
                : builder.withoutPositionId().build();
        cache.updateOrder(fill);
        if (linked) {
            PositionId positionId = new PositionId("P-" + i);
            if (cache.position(positionId) == null) {
                cache.addPosition(new MutablePosition(instrumentFor(i), fill), OmsType.NETTING);
            } else {
                cache.updatePositionFromFill(positionId, fill);
            }
        }
    }

    private static Instrument instrumentFor(int i) {
        InstrumentId id = instrument(i);
        return CacheOrderStubs.audusdSim().toBuilder().instrumentId(id)
                .rawSymbol(new Symbol(id.symbol().value())).build();
    }

    @Property(tries = 300)
    void indexMatchesTheCachedOrders(
            @ForAll @Size(min = 20, max = 80)
                    List<@IntRange(min = 0, max = ORDERS * ACTIONS - 1) Integer> steps) {
        Cache cache = new Cache();
        for (int step = 0; step < steps.size(); step++) {
            int code = steps.get(step);
            act(cache, code % ACTIONS, code / ACTIONS, step);
            assertThat(IndexInvariants.violations(cache)).as("after step %d", step).isEmpty();
        }

        List<Order> all = cache.orders(QueryFilter.ALL, null);
        // The share of runs that reach each state, in the jqwik report.
        Statistics.label("positions")
                .collect(cache.positionsTotalCount(QueryFilter.ALL, null) > 0);
        Statistics.label("closed orders")
                .collect(cache.ordersClosedCount(QueryFilter.ALL, null) > 0);
        Statistics.label("open orders")
                .collect(cache.ordersOpenCount(QueryFilter.ALL, null) > 0);
        List<QueryFilter> filters = List.of(QueryFilter.ALL,
                QueryFilter.venue(new Venue("VENUE-A")), QueryFilter.venue(new Venue("VENUE-B")),
                QueryFilter.instrument(instrument(0)),
                QueryFilter.venue(new Venue("VENUE-B")).andInstrument(instrument(3)),
                QueryFilter.strategy(new StrategyId("S-000")), QueryFilter.account(account(1)));
        for (QueryFilter filter : filters) {
            Predicate<Order> matches = o -> (filter.venue() == null
                    || o.instrumentId().venue().equals(filter.venue()))
                    && (filter.instrumentId() == null
                            || o.instrumentId().equals(filter.instrumentId()))
                    && (filter.strategyId() == null
                            || o.strategyId().equals(filter.strategyId()))
                    && (filter.accountId() == null
                            || filter.accountId().equals(o.accountId()));
            assertThat(cache.clientOrderIds(filter)).as("%s", filter)
                    .isEqualTo(expected(all, matches));
            assertThat(cache.clientOrderIdsOpen(filter)).as("open %s", filter)
                    .isEqualTo(expected(all, matches.and(Order::isOpen)));
            assertThat(cache.clientOrderIdsClosed(filter)).as("closed %s", filter)
                    .isEqualTo(expected(all, matches.and(Order::isClosed)));
            assertThat(cache.clientOrderIdsInflight(filter)).as("inflight %s", filter)
                    .isEqualTo(expected(all, matches.and(Order::isInflight)));
            assertThat(cache.clientOrderIdsActiveLocal(filter)).as("active local %s", filter)
                    .isEqualTo(expected(all, matches.and(Order::isActiveLocal)));
            assertThat(cache.ordersOpenCount(filter, OrderSide.BUY)).as("open buys %s", filter)
                    .isEqualTo(expected(all, matches.and(Order::isOpen)
                            .and(o -> o.orderSide() == OrderSide.BUY)).size());
            CacheOrderStubs.assertOrdersApisConsistent(cache, filter);
        }
        for (QueryFilter filter : filters) {
            CacheOrderStubs.assertPositionsApisConsistent(cache, filter);
        }
        for (Order order : all) {
            VenueOrderId venueOrderId = order.venueOrderId();
            if (venueOrderId != null) {
                assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(order.clientOrderId());
            }
        }
    }

    private static List<ClientOrderId> expected(List<Order> orders, Predicate<Order> keep) {
        List<ClientOrderId> ids = new ArrayList<>();
        for (Order order : orders) {
            if (keep.test(order)) {
                ids.add(order.clientOrderId());
            }
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }
}
