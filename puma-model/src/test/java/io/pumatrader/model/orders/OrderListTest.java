// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/list.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static io.pumatrader.model.orders.OrderTestKit.market;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OrderListTest {

    private static final InstrumentId AUDUSD = InstrumentId.parse("AUD/USD.SIM");
    private static final StrategyId STRATEGY = new StrategyId("S-001");

    private static List<ClientOrderId> clientOrderIds(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> new ClientOrderId("O-00" + i))
                .toList();
    }

    private static OrderList list(String id, List<ClientOrderId> ids) {
        return new OrderList(new OrderListId(id), AUDUSD, STRATEGY, ids, 0);
    }

    private static List<Order> ordersFor(OrderListId listId, String... instruments) {
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < instruments.length; i++) {
            orders.add(market()
                    .instrumentId(InstrumentId.parse(instruments[i]))
                    .clientOrderId("O-00" + (i + 1))
                    .orderListId(listId)
                    .quantity("1")
                    .build());
        }
        return orders;
    }

    @Test
    void newAndDisplay() {
        OrderList orderList = list("OL-001", clientOrderIds(3));

        assertThat(orderList.toString()).startsWith(
                "OrderList(id=OL-001, instrument_id=AUD/USD.SIM, strategy_id=S-001, "
                        + "client_order_ids=");
    }

    @Test
    void fromOrdersAcceptsMixedInstrumentsSameVenue() {
        List<Order> orders = ordersFor(
                new OrderListId("OL-MIXED-001"), "AUD/USD.SIM", "EUR/USD.SIM");

        OrderList orderList = OrderList.fromOrders(orders, 0);

        assertThat(orderList.size()).isEqualTo(2);
        assertThat(orderList.instrumentId()).isEqualTo(AUDUSD);
    }

    @Test
    void fromOrdersPanicsOnMixedVenues() {
        List<Order> orders = ordersFor(
                new OrderListId("OL-MIXED-002"), "AUD/USD.SIM", "EUR/USD.IDEALPRO");

        assertThatThrownBy(() -> OrderList.fromOrders(orders, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("OrderList::from_orders requires all orders to share the same venue; "
                        + "expected SIM, found IDEALPRO on O-002");
    }

    @Test
    void fromOrders() {
        OrderListId listId = new OrderListId("OL-002");
        List<Order> orders = ordersFor(listId, "AUD/USD.SIM", "AUD/USD.SIM", "AUD/USD.SIM");

        OrderList orderList = OrderList.fromOrders(orders, 0);

        assertThat(orderList.id()).isEqualTo(listId);
        assertThat(orderList.size()).isEqualTo(3);
        assertThat(orderList.instrumentId()).isEqualTo(AUDUSD);
        assertThat(orderList.clientOrderIds().getFirst()).isEqualTo(new ClientOrderId("O-001"));
    }

    @Test
    void orderListEquality() {
        assertThat(list("OL-006", clientOrderIds(1))).isEqualTo(list("OL-006", clientOrderIds(1)));
    }

    @Test
    void orderListInequality() {
        assertThat(list("OL-007", clientOrderIds(1)))
                .isNotEqualTo(list("OL-008", clientOrderIds(1)));
    }

    @Test
    void orderListFirst() {
        List<ClientOrderId> ids = clientOrderIds(2);

        assertThat(list("OL-009", ids).first()).contains(ids.getFirst());
    }

    @Test
    void orderListLen() {
        OrderList orderList = list("OL-010", clientOrderIds(3));

        assertThat(orderList.size()).isEqualTo(3);
        assertThat(orderList.isEmpty()).isFalse();
    }

    @Test
    void orderListHash() {
        assertThat(list("OL-011", clientOrderIds(1)).hashCode())
                .isEqualTo(list("OL-011", clientOrderIds(1)).hashCode());
    }

    @Test
    void validateAcceptsWellFormedList() {
        list("OL-VALID-001", clientOrderIds(3)).validate();
    }

    @Test
    void validateRejectsEmptyList() {
        assertThatThrownBy(() -> list("OL-EMPTY-001", List.of()).validate())
                .isInstanceOfSatisfying(OrderListValidationException.class, e -> {
                    assertThat(e.kind())
                            .isEqualTo(OrderListValidationException.Kind.EMPTY_CLIENT_ORDER_IDS);
                    assertThat(e.orderListId()).isEqualTo(new OrderListId("OL-EMPTY-001"));
                })
                .hasMessage("OrderList OL-EMPTY-001 has no orders");
    }

    @Test
    void validateRejectsDuplicateClientOrderIds() {
        ClientOrderId id = new ClientOrderId("O-001");

        assertThatThrownBy(() -> list("OL-DUP-001", List.of(id, id)).validate())
                .isInstanceOfSatisfying(OrderListValidationException.class, e -> {
                    assertThat(e.kind()).isEqualTo(
                            OrderListValidationException.Kind.DUPLICATE_CLIENT_ORDER_IDS);
                    assertThat(e.orderListId()).isEqualTo(new OrderListId("OL-DUP-001"));
                })
                .hasMessage("OrderList OL-DUP-001 contains duplicate client_order_ids");
    }

    // Added: behaviour the upstream tests leave open.

    @Test
    void displayMatchesUpstreamInFull() {
        OrderList orderList = new OrderList(
                new OrderListId("OL-001"), AUDUSD, STRATEGY, clientOrderIds(2), 42);

        assertThat(orderList).hasToString(
                "OrderList(id=OL-001, instrument_id=AUD/USD.SIM, strategy_id=S-001, "
                        + "client_order_ids=[\"O-001\", \"O-002\"], ts_init=42)");
        assertThat(list("OL-002", List.of())).hasToString(
                "OrderList(id=OL-002, instrument_id=AUD/USD.SIM, strategy_id=S-001, "
                        + "client_order_ids=[], ts_init=0)");
    }

    @Test
    void equalityIgnoresEverythingButTheId() {
        OrderList a = list("OL-012", clientOrderIds(1));
        OrderList b = new OrderList(new OrderListId("OL-012"),
                InstrumentId.parse("EUR/USD.SIM"), new StrategyId("S-002"), clientOrderIds(3), 7);

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }

    @Test
    void emptyListHasNoFirst() {
        OrderList orderList = list("OL-013", List.of());

        assertThat(orderList.first()).isEmpty();
        assertThat(orderList.isEmpty()).isTrue();
    }

    @Test
    void clientOrderIdsAreCopied() {
        List<ClientOrderId> ids = new ArrayList<>(clientOrderIds(2));
        OrderList orderList = list("OL-014", ids);

        ids.add(new ClientOrderId("O-009"));

        assertThat(orderList.size()).isEqualTo(2);
        assertThatThrownBy(() -> orderList.clientOrderIds().add(new ClientOrderId("O-010")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void fromOrdersRefusesEmptyInput() {
        assertThatThrownBy(() -> OrderList.fromOrders(List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("OrderList::from_orders requires non-empty orders");
    }

    @Test
    void fromOrdersRefusesAFirstOrderWithoutAListId() {
        List<Order> orders = List.of(market().quantity("1").build());

        assertThatThrownBy(() -> OrderList.fromOrders(orders, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("OrderList::from_orders requires first order to have order_list_id");
    }

    @Test
    void fromOrdersKeepsTheOrderAndTakesTheStrategyAndTime() {
        OrderListId listId = new OrderListId("OL-015");
        List<Order> orders = new ArrayList<>(ordersFor(listId, "AUD/USD.SIM", "EUR/USD.SIM"));
        orders.add(market().instrumentId(AUDUSD).clientOrderId("O-000")
                .orderListId(listId).quantity("1").build());

        OrderList orderList = OrderList.fromOrders(orders, 99);

        assertThat(orderList.clientOrderIds()).extracting(ClientOrderId::value)
                .containsExactly("O-001", "O-002", "O-000");
        assertThat(orderList.strategyId()).isEqualTo(STRATEGY);
        assertThat(orderList.tsInit()).isEqualTo(99);
    }

    /** Added: every other field of the order and its first event stays the same. */
    @Test
    void setOrderListIdRewritesTheFirstEvent() {
        MutableOrder order = OrderTestKit.accepted(OrderTestKit.limit().tags(List.of("A")).build());
        var before = order.initEvent();
        int events = order.eventCount();
        OrderListId id = new OrderListId("OL-NEW");

        order.setOrderListId(id);

        assertThat(order.orderListId()).isEqualTo(id);
        assertThat(order.toInitEvent().orderListId()).isEqualTo(id);
        assertThat(order.initEvent()).isEqualTo(before.withOrderListId(id));
        assertThat(order.initEvent().withOrderListId(before.orderListId())).isEqualTo(before);
        assertThat(order.eventCount()).isEqualTo(events);
    }
}
