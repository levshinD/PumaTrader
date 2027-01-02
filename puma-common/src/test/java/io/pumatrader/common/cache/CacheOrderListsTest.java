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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.orders.OrderTestKit;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Upstream's cache tests for order lists, and those marked as added. */
class CacheOrderListsTest {

    private static final OrderListId OL_1 = new OrderListId("OL-001");

    private final Cache cache = new Cache();

    private static OrderList list(String id, String instrumentId, String strategyId,
            String... clientOrderIds) {
        return new OrderList(new OrderListId(id), InstrumentId.parse(instrumentId),
                new StrategyId(strategyId),
                List.of(clientOrderIds).stream().map(ClientOrderId::new).toList(), 0);
    }

    @Test
    void addOrderList() {
        OrderList list = list("OL-001", "AUD/USD.SIM", "S-001", "O-1");

        cache.addOrderList(list);

        assertThat(cache.orderListExists(OL_1)).isTrue();
        assertThat(cache.orderList(OL_1)).isSameAs(list);
        assertThat(cache.orderLists(QueryFilter.ALL)).containsExactly(list);
    }

    @Test
    void tryOrderListWhenEmpty() {
        assertThatThrownBy(() -> cache.tryOrderList(new OrderListId("OL-MISSING")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("order list not found in cache: OL-MISSING");
    }

    @Test
    void tryOrderListWhenAdded() {
        OrderList list = list("OL-001", "AUD/USD.SIM", "S-001", "O-1");
        cache.addOrderList(list);

        assertThat(cache.tryOrderList(OL_1)).isSameAs(list);
    }

    @Test
    void addOrderListWhenAlreadyExists() {
        OrderList list = list("OL-001", "AUD/USD.SIM", "S-001", "O-1");
        cache.addOrderList(list);

        assertThatThrownBy(() -> cache.addOrderList(list))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("the 'order_list_id' key OL-001 was already in the 'order_lists' map");
    }

    /** Added. */
    @Test
    void missingListAndReset() {
        assertThat(cache.orderList(OL_1)).isNull();
        assertThat(cache.orderListExists(OL_1)).isFalse();
        cache.addOrderList(list("OL-001", "AUD/USD.SIM", "S-001", "O-1"));

        cache.reset();

        assertThat(cache.orderListExists(OL_1)).isFalse();
        assertThat(cache.orderLists(QueryFilter.ALL)).isEmpty();
    }

    /** Added: each filter alone and together, sorted by ID whatever the order of adding. */
    @Test
    void orderListsByFilter() {
        AccountId account = new AccountId("SIM-001");
        MutableOrder order = OrderTestKit.market().clientOrderId("O-2").build();
        CacheOrderStubs.submit(order, account);
        cache.addOrder(order, null, null, false);
        OrderList c = list("OL-C", "AUD/USD.SIM", "S-001", "O-1", "O-2");
        OrderList a = list("OL-A", "AUD/USD.SIM", "S-002", "O-3");
        OrderList b = list("OL-B", "GBP/USD.SIM", "S-001", "O-4");
        OrderList d = list("OL-D", "BTCUSDT.BINANCE", "S-001");
        List.of(c, a, d, b).forEach(cache::addOrderList);

        assertThat(cache.orderLists(QueryFilter.ALL)).containsExactly(a, b, c, d);
        assertThat(cache.orderLists(QueryFilter.venue(new Venue("SIM")))).containsExactly(a, b, c);
        assertThat(cache.orderLists(QueryFilter.instrument(InstrumentId.parse("AUD/USD.SIM"))))
                .containsExactly(a, c);
        assertThat(cache.orderLists(QueryFilter.strategy(new StrategyId("S-001"))))
                .containsExactly(b, c, d);
        assertThat(cache.orderLists(QueryFilter.account(account))).containsExactly(c);
        assertThat(cache.orderLists(QueryFilter.venue(new Venue("SIM"))
                .andStrategy(new StrategyId("S-002")))).containsExactly(a);
        assertThat(cache.orderLists(QueryFilter.account(new AccountId("SIM-002")))).isEmpty();
    }
}
