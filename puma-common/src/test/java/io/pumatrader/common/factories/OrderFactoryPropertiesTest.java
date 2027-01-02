// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------


package io.pumatrader.common.factories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

/**
 * Over random orders, lists, brackets and refused orders, with the clock moving between them: no
 * client order ID or list ID is used twice, the counts match a model, and a new factory restored
 * from a cache holding the results never repeats one of their IDs.
 */
class OrderFactoryPropertiesTest {

    private static final InstrumentId BTC = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");
    private static final Quantity QTY = Quantity.parse("10");
    private static final Price PRICE = Price.parse("50000.0");

    enum Action { MARKET, LIMIT, LIST, BRACKET, REFUSED }

    private static OrderFactory factory(TestClock clock) {
        return new OrderFactory(new TraderId("TRADER-001"), new StrategyId("S-001"), clock,
                UuidSource.seeded(1), false, true);
    }

    @Property(tries = 500)
    void idsNeverRepeat(
            @ForAll @Size(min = 1, max = 30) List<Action> actions,
            @ForAll @LongRange(min = 0, max = 5_000_000_000L) long step) {
        TestClock clock = new TestClock(1);
        OrderFactory factory = factory(clock);
        Cache cache = new Cache();
        Set<ClientOrderId> orderIds = new HashSet<>();
        Set<OrderListId> listIds = new HashSet<>();
        long drawn = 0;
        for (Action action : actions) {
            clock.setTime(clock.timestampNs() + step);
            List<Order> orders = switch (action) {
                case MARKET -> List.of(factory.market(BTC, OrderSide.BUY, QTY).build());
                case LIMIT -> List.of(factory.limit(BTC, OrderSide.SELL, QTY, PRICE).build());
                case LIST -> List.of(factory.market(BTC, OrderSide.BUY, QTY).build(),
                        factory.limit(BTC, OrderSide.SELL, QTY, PRICE).build());
                case BRACKET -> factory.bracket(BTC, OrderSide.BUY, QTY)
                        .tpPrice(PRICE).slTriggerPrice(PRICE).build();
                case REFUSED -> {
                    assertThatThrownBy(() -> factory.market(BTC, OrderSide.BUY, QTY)
                            .timeInForce(TimeInForce.GTD).build())
                            .isInstanceOf(IllegalArgumentException.class);
                    yield List.of();
                }
            };
            drawn += action == Action.REFUSED ? 1 : orders.size();
            if (action == Action.LIST) {
                OrderList list = factory.createList(orders, clock.timestampNs());
                assertThat(listIds.add(list.id())).isTrue();
                cache.addOrderList(list);
            } else if (action == Action.BRACKET) {
                OrderList list = OrderList.fromOrders(orders, clock.timestampNs());
                assertThat(listIds.add(list.id())).isTrue();
                cache.addOrderList(list);
            }
            for (Order order : orders) {
                assertThat(orderIds.add(order.clientOrderId())).isTrue();
                cache.addOrder((MutableOrder) order, null, null, false);
            }
        }
        assertThat(factory.clientOrderIdCount()).isEqualTo(drawn);
        assertThat(factory.orderListIdCount()).isEqualTo(listIds.size());

        OrderFactory restored = factory(clock);
        restored.restoreIdCounts(cache);

        // Orders refused after the last cached one left no ID to restore from
        assertThat(restored.clientOrderIdCount()).isBetween((long) orderIds.size(), drawn);
        assertThat(restored.orderListIdCount()).isEqualTo(listIds.size());
        assertThat(orderIds).doesNotContain(restored.generateClientOrderId());
        assertThat(listIds).doesNotContain(restored.generateOrderListId());
    }
}
