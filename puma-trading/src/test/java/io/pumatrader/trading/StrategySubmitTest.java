// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.BTCUSDT;
import static io.pumatrader.trading.StrategyFixture.STRATEGY;
import static io.pumatrader.trading.StrategyFixture.TRADER;
import static io.pumatrader.trading.StrategyFixture.accepted;
import static io.pumatrader.trading.StrategyFixture.limit;
import static io.pumatrader.trading.StrategyFixture.market;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.messages.execution.SubmitOrder;
import io.pumatrader.common.messages.execution.SubmitOrderList;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.core.Params;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code submit_order} and {@code submit_order_list} tests, and added ones. */
class StrategySubmitTest {

    private static final Params PARAMS =
            Params.builder().put("routing_hint", "prefer_batch").build();

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy = fx.strategy();

    // -- One order -------------------------------------------------------------------------------

    /** Added: the command's fields. */
    @Test
    void submitSendsTheOrdersDefinition() {
        fx.clock.setTime(42);
        MutableOrder order = limit("O-1");
        PositionId position = new PositionId("P-1");
        ClientId client = new ClientId("CLIENT");

        strategy.submitOrder(order, position, client, PARAMS);

        assertThat(fx.exec).isEmpty();
        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(SubmitOrder.class, sent -> {
            assertThat(sent.traderId()).isEqualTo(TRADER);
            assertThat(sent.strategyId()).isEqualTo(STRATEGY);
            assertThat(sent.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(sent.clientOrderId()).isEqualTo(order.clientOrderId());
            assertThat(sent.orderInit()).isEqualTo(order.initEvent());
            assertThat(sent.positionId()).isEqualTo(position);
            assertThat(sent.clientId()).isEqualTo(client);
            assertThat(sent.params()).isEqualTo(PARAMS);
            assertThat(sent.tsInit()).isEqualTo(42);
            assertThat(sent.correlationId()).isNull();
        });
        assertThat(fx.cache.clientId(order.clientOrderId())).isEqualTo(client);
        assertThat(fx.cache.positionId(order.clientOrderId())).isEqualTo(position);
    }

    /** Added: empty params are sent as none, as upstream. */
    @Test
    void emptyParamsAreDropped() {
        strategy.submitOrder(limit("O-1"), null, null, Params.empty());

        assertThat(fx.risk.getFirst().params()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"SUBMITTED", "ACCEPTED", "CANCELED"})
    void aNewOrderCannotReplaceOneThatLeftTheSystem(OrderStatus status) {
        MutableOrder sent = market("O-RETAINED");
        strategy.submitOrder(sent);
        fx.cache.updateOrder(event(sent).account(ACCOUNT).submitted());
        if (status != OrderStatus.SUBMITTED) {
            fx.cache.updateOrder(event(sent).account(ACCOUNT).accepted());
        }
        if (status == OrderStatus.CANCELED) {
            fx.cache.updateOrder(event(sent).account(ACCOUNT).canceled());
        }
        List<OrderEvent> before = List.copyOf(sent.events());

        // Upstream submits a copy it kept from before the first submit.
        assertThatThrownBy(() -> strategy.submitOrder(market("O-RETAINED")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Order denied: duplicate O-RETAINED");

        assertThat(fx.risk).hasSize(1);
        assertThat(fx.events).containsExactly(sent.initEvent());
        assertThat(fx.cache.order(sent.clientOrderId())).isSameAs(sent);
        assertThat(sent.status()).isEqualTo(status);
        assertThat(sent.events()).isEqualTo(before);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"INITIALIZED", "EMULATED", "RELEASED"})
    void aLocalOrderIsReplaced(OrderStatus status) {
        MutableOrder local = StrategyFixture.order(OrderType.STOP_MARKET, "O-LOCAL")
                .side(OrderSide.SELL).quantity("1.25").triggerPrice("51000.0")
                .emulationTrigger(TriggerType.BID_ASK).build();
        if (status == OrderStatus.EMULATED) {
            local.apply(event(local).emulated());
        } else if (status == OrderStatus.RELEASED) {
            local.apply(event(local).releasedPrice(px("51001.0")).released());
        }
        fx.cached(local);
        MutableOrder order = StrategyFixture.order(OrderType.MARKET, "O-LOCAL")
                .quantity("2.50").build();

        strategy.submitOrder(order);

        assertThat(local.status()).isEqualTo(status);
        assertThat(fx.cache.order(order.clientOrderId())).isSameAs(order);
        assertThat(order.status()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(SubmitOrder.class,
                sent -> assertThat(sent.orderInit()).isEqualTo(order.initEvent()));
    }

    /** {@code test_submit_order_publishes_order_initialized_after_cache_insert_before_send}. */
    @Test
    void theOrderIsCachedThenPublishedThenSent() {
        InstrumentId oldInstrument = InstrumentId.parse("ETHUSDT.KRAKEN");
        fx.cached(StrategyFixture.order(OrderType.MARKET, "O-INIT").instrumentId(oldInstrument)
                .quantity("1").build());
        MutableOrder order = market("O-INIT");
        var cachedAtEvent = new ArrayList<List<Order>>();
        fx.bus.subscribeOrderEvents(
                fx.bus.switchboard().eventOrderTopic(STRATEGY).asPattern(),
                Handler.of("check", event -> {
                    cachedAtEvent.add(fx.cache.orders(QueryFilter.instrument(BTCUSDT), null));
                    cachedAtEvent.add(
                            fx.cache.orders(QueryFilter.instrument(oldInstrument), null));
                }));

        strategy.submitOrder(order);

        assertThat(cachedAtEvent).containsExactly(List.of(order), List.of());
        assertThat(fx.events).containsExactly(order.initEvent());
        assertThat(fx.timeline).containsExactly("OrderInitialized", "SubmitOrder");
    }

    @Test
    void anOrderThatIsNotInitializedIsRefused() {
        assertThatThrownBy(() -> strategy.submitOrder(accepted(market("O-ACCEPTED"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Order denied: invalid status for O-ACCEPTED, expected INITIALIZED");
        assertNothingHappened();
    }

    /** Added: the routes that phase 3 brings. */
    @Test
    void emulatedAndAlgorithmOrdersAreRefused() {
        MutableOrder emulated = StrategyFixture.order(OrderType.LIMIT, "O-1").quantity("1")
                .price("1").emulationTrigger(TriggerType.BID_ASK).build();
        MutableOrder algorithm = StrategyFixture.order(OrderType.MARKET, "O-2").quantity("1")
                .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execSpawnId(new ClientOrderId("O-2")).build();

        for (MutableOrder order : List.of(emulated, algorithm)) {
            assertThatThrownBy(() -> strategy.submitOrder(order))
                    .isInstanceOf(UnsupportedOperationException.class)
                    .hasMessageContaining("not supported yet");
            assertThatThrownBy(() -> strategy.submitOrderList(List.of(market("O-3"), order)))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
        assertNothingHappened();
        assertThat(strategy.factory().orderListIdCount()).isZero();
    }

    /** Added: orders are live, where upstream's strategy would hold a copy. */
    @Test
    void anOrderTheStrategyKeepsShowsLaterEvents() {
        Order kept = strategy.factory().limit(BTCUSDT, OrderSide.BUY, qty("1.0"), px("100"))
                .build();
        strategy.submitOrder(kept);

        fx.process(event(kept).account(ACCOUNT).submitted());

        assertThat(kept.status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThatThrownBy(() -> strategy.submitOrder(kept))
                .hasMessageContaining("expected INITIALIZED");
    }

    private void assertNothingHappened() {
        assertThat(fx.timeline).isEmpty();
        assertThat(fx.cache.orders(QueryFilter.ALL, null)).isEmpty();
        assertThat(fx.cache.orderLists(QueryFilter.ALL)).isEmpty();
    }

    // -- Lists -----------------------------------------------------------------------------------

    /**
     * {@code test_submit_order_list_publishes_order_initialized_after_cache_insert_before_send}
     * (with a list ID) and {@code …_create_list_branch_publishes_init_after_cache_insert}.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aListIsCachedThenPublishedThenSent(boolean hasListId) {
        MutableOrder first = market("O-LIST-1");
        MutableOrder second = market("O-LIST-2");
        if (hasListId) {
            first.setOrderListId(new OrderListId("OL-1"));
            second.setOrderListId(new OrderListId("OL-1"));
        }
        OrderListId listId = new OrderListId(hasListId ? "OL-1" : "OL-19700101-000000-001-001-1");
        fx.bus.subscribeOrderEvents(
                fx.bus.switchboard().eventOrderTopic(STRATEGY).asPattern(),
                Handler.of("check", event -> {
                    assertThat(((OrderInitialized) event).orderListId()).isEqualTo(listId);
                    assertThat(fx.cache.orders(QueryFilter.ALL, null)).hasSize(2);
                    OrderList list = fx.cache.tryOrderList(listId);
                    assertThat(list.clientOrderIds()).containsExactly(first.clientOrderId(),
                            second.clientOrderId());
                }));

        strategy.submitOrderList(List.of(first, second));

        assertThat(fx.events).containsExactly(first.initEvent(), second.initEvent());
        assertThat(fx.timeline)
                .containsExactly("OrderInitialized", "OrderInitialized", "SubmitOrderList");
        assertThat(first.orderListId()).isEqualTo(listId);
        assertThat(second.orderListId()).isEqualTo(listId);
        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(SubmitOrderList.class, sent -> {
            assertThat(sent.orderList().id()).isEqualTo(listId);
            assertThat(sent.orderInits()).containsExactly(first.initEvent(), second.initEvent());
            assertThat(sent.strategyId()).isEqualTo(STRATEGY);
        });
    }

    @Test
    void aListCarriesItsParams() {
        strategy.submitOrderList(List.of(market("O-1"), market("O-2")));
        strategy.submitOrderList(List.of(market("O-3"), market("O-4")), null, null, PARAMS);

        assertThat(fx.risk).extracting(TradingCommand::params).containsExactly(null, PARAMS);
    }

    @Test
    void aListHasOneVenue() {
        MutableOrder other = StrategyFixture.order(OrderType.MARKET, "O-2")
                .instrumentId(InstrumentId.parse("BTCUSDT.BYBIT")).quantity("1").build();

        assertThatThrownBy(() -> strategy.submitOrderList(List.of(market("O-1"), other)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("OrderList denied: orders must share the same venue; expected BINANCE, "
                        + "found BYBIT on O-2");
        assertNothingHappened();
    }

    /** Added: every other refusal, each of which leaves the orders and the cache alone. */
    @Test
    void aRefusedListChangesNothing() {
        assertThatThrownBy(() -> strategy.submitOrderList(List.of()))
                .hasMessage("OrderList denied: no orders to submit");
        assertThatThrownBy(() -> strategy.submitOrderList(
                List.of(market("O-1"), accepted(market("O-2")))))
                .hasMessage("Order in list denied: invalid status for O-2, expected INITIALIZED");
        MutableOrder repeated = market("O-1");
        assertThatThrownBy(() -> strategy.submitOrderList(List.of(repeated, market("O-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("OrderList denied: ");
        assertNothingHappened();
        assertThat(repeated.orderListId()).isNull();

        strategy.submitOrderList(List.of(market("O-1")));
        MutableOrder fresh = market("O-2");
        assertThatThrownBy(() -> strategy.submitOrderList(List.of(fresh, market("O-1"))))
                .hasMessage("Order in list denied: duplicate O-1");
        assertThat(fresh.orderListId()).isNull();
        fresh.setOrderListId(fx.cache.orderLists(QueryFilter.ALL).getFirst().id());
        assertThatThrownBy(() -> strategy.submitOrderList(List.of(fresh)))
                .hasMessageStartingWith("OrderList denied: duplicate OL-");
        assertThat(fx.cache.order(fresh.clientOrderId())).isNull();
        assertThat(fx.risk).hasSize(1);
        // The list accepted and the two refused after their ID was drawn, as upstream.
        assertThat(strategy.factory().orderListIdCount()).isEqualTo(3);
    }
}
