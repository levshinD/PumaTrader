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

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.BatchCancelOrders;
import io.pumatrader.common.messages.execution.CancelAllOrders;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.core.Params;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Upstream's {@code cancel_order}, {@code cancel_orders} and {@code cancel_all_orders} tests. */
class StrategyCancelTest {

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy = fx.strategy();

    private void cancelAllOwn() {
        strategy.cancelAllOrders(BTCUSDT, null, null, true, null);
    }

    private List<ClientOrderId> canceled() {
        return fx.exec.stream().map(sent -> ((CancelOrder) sent).clientOrderId()).toList();
    }

    @Test
    void theOrderIsMarkedThenPublishedThenSent() {
        Order order = fx.cached(accepted(market("O-1")));
        var onInstrument = new ArrayList<OrderEvent>();
        fx.bus.subscribeOrderEvents(
                fx.bus.switchboard().orderPendingCancelTopic(BTCUSDT).asPattern(),
                Handler.of("instrument", onInstrument::add));

        strategy.cancelOrder(order.clientOrderId());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(fx.cache.isOrderPendingCancelLocal(order.clientOrderId())).isTrue();
        assertThat(fx.timeline).containsExactly("OrderPendingCancel", "CancelOrder");
        assertThat(fx.risk).isEmpty();
        assertThat(fx.events).singleElement().isInstanceOf(OrderPendingCancel.class)
                .extracting(OrderEvent::causationId).isEqualTo(fx.exec.getFirst().commandId());
        assertThat(onInstrument).isEqualTo(fx.events);
    }

    /** Added: a second cancel, and one of a closed order, only warn. */
    @Test
    void aClosedOrPendingCancelOrderIsNotCanceledAgain() {
        MutableOrder order = fx.cached(accepted(market("O-1")));
        strategy.cancelOrder(order.clientOrderId());
        fx.timeline.clear();

        strategy.cancelOrder(order.clientOrderId());
        fx.cache.updateOrder(event(order).account(ACCOUNT).canceled());
        strategy.cancelOrder(order.clientOrderId());
        strategy.cancelOrders(List.of(order.clientOrderId()), null, null);

        assertThat(fx.timeline).isEmpty();
        assertThat(fx.logged(LogLevel.WARN)).containsExactly(
                "Cannot cancel order: state is PENDING_CANCEL, O-1",
                "Cannot cancel order: state is CANCELED, O-1",
                "Cannot cancel order: state is CANCELED, O-1",
                "Cannot send `BatchCancelOrders`, no valid cancel commands");
    }

    /** {@code test_required_account_id_errors_when_missing_for_strategy_event}. */
    @Test
    void anOrderWithoutAnAccountIsRefused() {
        Order order = fx.cached(StrategyFixture.withoutAccount("O-1"));

        assertThatThrownBy(() -> strategy.cancelOrder(order.clientOrderId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot generate pending cancel event for O-1: account_id is not set");
        assertThatThrownBy(
                () -> strategy.modifyOrder(order.clientOrderId(), qty("2"), null, null))
                .hasMessage("Cannot generate pending update event for O-1: account_id is not set");
        assertThat(fx.timeline).isEmpty();
    }

    @Test
    void aBatchIsMarkedThenSentAsOneCommand() {
        Order first = fx.cached(accepted(market("O-1")));
        Order second = fx.cached(accepted(market("O-2")));

        strategy.cancelOrders(List.of(first.clientOrderId(), second.clientOrderId()), null, null);

        for (Order order : List.of(first, second)) {
            assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
            assertThat(fx.cache.isOrderPendingCancelLocal(order.clientOrderId())).isTrue();
        }
        assertThat(fx.timeline).containsExactly("OrderPendingCancel", "OrderPendingCancel",
                "BatchCancelOrders");
        assertThat(fx.exec).singleElement().isInstanceOfSatisfying(BatchCancelOrders.class,
                sent -> assertThat(sent.cancels()).extracting(CancelOrder::commandId)
                        .containsExactlyElementsOf(
                                fx.events.stream().map(OrderEvent::causationId).toList()));
    }

    /** {@code test_cancel_order_returns_error_when_not_in_cache} and the batch's. */
    @Test
    void aMissingOrderIsRefused() {
        Order present = fx.cached(accepted(limit("O-PRESENT")));
        ClientOrderId missing = new ClientOrderId("O-MISSING");

        assertThatThrownBy(() -> strategy.cancelOrder(missing))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot cancel order: order not found in cache: O-MISSING");
        assertThatThrownBy(() -> strategy.cancelOrders(List.of(present.clientOrderId(), missing),
                null, null))
                .hasMessage("Cannot cancel order: order not found in cache: O-MISSING");
        assertThat(fx.timeline).isEmpty();
    }

    /** Added: all orders are checked before the first is marked. */
    @Test
    void aRefusedBatchMarksNothing() {
        Order first = fx.cached(accepted(market("O-1")));
        Order local = fx.cached(market("O-2"));
        Order elsewhere = fx.cached(accepted(StrategyFixture.order(OrderType.MARKET, "O-3")
                .instrumentId(InstrumentId.parse("ETHUSDT.BINANCE")).quantity("1").build()));

        assertThatThrownBy(() -> strategy.cancelOrders(List.of(), null, null))
                .hasMessage("Cannot batch cancel empty order list");
        assertThatThrownBy(() -> strategy.cancelOrders(
                List.of(first.clientOrderId(), local.clientOrderId()), null, null))
                .hasMessage("Cannot include emulated or local orders in batch cancel");
        assertThatThrownBy(() -> strategy.cancelOrders(
                List.of(first.clientOrderId(), elsewhere.clientOrderId()), null, null))
                .hasMessage("Cannot batch cancel orders for different instruments: "
                        + "BTCUSDT.BINANCE vs ETHUSDT.BINANCE");
        assertThat(fx.timeline).isEmpty();
    }

    // -- Cancel all ------------------------------------------------------------------------------

    @Test
    void cancelAllSendsOneCommand() {
        strategy.cancelAllOrders(BTCUSDT, null, null, false, null);

        assertThat(fx.exec).singleElement().isInstanceOfSatisfying(CancelAllOrders.class, sent -> {
            assertThat(sent.strategyId()).isEqualTo(STRATEGY);
            assertThat(sent.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(sent.clientId()).isNull();
            assertThat(sent.orderSide()).isNull();
            assertThat(sent.correlationId()).isEqualTo(sent.commandId());
            assertThat(sent.causationId()).isNull();
        });
    }

    @Test
    void strategyOnlyLeavesOtherStrategiesAlone() {
        Order own = fx.cached(accepted(market("O-1")));
        Order sibling = fx.cached(accepted(StrategyFixture.order(OrderType.MARKET, "O-2")
                .strategyId(new StrategyId("SIBLING-001")).quantity("1").build()));

        cancelAllOwn();

        assertThat(canceled()).containsExactly(own.clientOrderId());
        assertThat(own.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(sibling.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void strategyOnlyFiltersByClient() {
        ClientId selected = new ClientId("CLIENT-001");
        MutableOrder own = accepted(market("O-1"));
        MutableOrder other = accepted(market("O-2"));
        fx.cache.addOrder(own, null, selected, true);
        fx.cache.addOrder(other, null, new ClientId("CLIENT-002"), true);

        strategy.cancelAllOrders(BTCUSDT, null, selected, true, null);

        assertThat(canceled()).containsExactly(own.clientOrderId());
        assertThat(fx.exec.getFirst().clientId()).isEqualTo(selected);
        assertThat(other.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    /** Added: with no client given, each cancel goes to its order's own client. */
    @Test
    void strategyOnlyUsesEachOrdersClient() {
        ClientId client = new ClientId("CLIENT-001");
        fx.cache.addOrder(accepted(market("O-1")), null, client, true);
        fx.cached(accepted(market("O-2")));

        cancelAllOwn();

        assertThat(fx.exec).extracting(TradingCommand::clientId).containsExactly(client, null);
    }

    @Test
    void strategyOnlyFiltersBySideAndKeepsTheParams() {
        Order buy = fx.cached(accepted(market("O-1")));
        Order sell = fx.cached(accepted(StrategyFixture.order(OrderType.MARKET, "O-2")
                .side(OrderSide.SELL).quantity("1").build()));
        Params params = Params.builder().put("routing_hint", "strategy_only").build();

        strategy.cancelAllOrders(BTCUSDT, OrderSide.BUY, null, true, params);

        assertThat(fx.exec).singleElement().isInstanceOfSatisfying(CancelOrder.class, sent -> {
            assertThat(sent.traderId()).isEqualTo(TRADER);
            assertThat(sent.strategyId()).isEqualTo(STRATEGY);
            assertThat(sent.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(sent.clientOrderId()).isEqualTo(buy.clientOrderId());
            assertThat(sent.venueOrderId()).isEqualTo(buy.venueOrderId());
            assertThat(sent.params()).isEqualTo(params);
        });
        assertThat(buy.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(sell.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void strategyOnlyContinuesAfterAnError() {
        Order failing = fx.cached(StrategyFixture.withoutAccount("O-1"));
        Order succeeding = fx.cached(accepted(market("O-2")));

        assertThatThrownBy(this::cancelAllOwn)
                .hasMessage("Cannot generate pending cancel event for O-1: account_id is not set");

        assertThat(canceled()).containsExactly(succeeding.clientOrderId());
        assertThat(failing.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(succeeding.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
    }

    @Test
    void strategyOnlyReportsEveryErrorWithoutLoggingIt() {
        fx.cached(StrategyFixture.withoutAccount("O-1"));
        fx.cached(StrategyFixture.withoutAccount("O-2"));
        Order third = fx.cached(accepted(market("O-3")));

        assertThatThrownBy(this::cancelAllOwn)
                .hasMessage("Cannot generate pending cancel event for O-1: account_id is not set; "
                        + "Cannot generate pending cancel event for O-2: account_id is not set")
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(2));

        assertThat(fx.logged(LogLevel.ERROR)).isEmpty();
        assertThat(canceled()).containsExactly(third.clientOrderId());
    }

    @Test
    void strategyOnlyCancelsAnOrderSubmittedInTheSameHandler() {
        fx.cached(StrategyFixture.order(OrderType.LIMIT, "O-2")
                .strategyId(new StrategyId("SIBLING-001")).quantity("1").price("1").build());
        Order order = limit("O-1");
        strategy.submitOrder(order);

        cancelAllOwn();

        assertThat(canceled()).containsExactly(order.clientOrderId());
    }

    /** Added: one cancel per order, by ID, whatever the order they were cached in. */
    @Test
    void strategyOnlyCancelsInOrderOfId() {
        MutableOrder inflight = fx.cached(market("O-3"));
        fx.cache.updateOrder(event(inflight).account(ACCOUNT).submitted());
        fx.cached(accepted(market("O-2")));
        fx.cached(limit("O-1"));

        cancelAllOwn();

        assertThat(canceled()).extracting(ClientOrderId::value)
                .containsExactly("O-1", "O-2", "O-3");
        assertThat(fx.logged(LogLevel.INFO)).contains(
                "Canceling 1 open BTCUSDT.BINANCE order",
                "Canceling 1 inflight BTCUSDT.BINANCE order");
    }

    /** Added. */
    @Test
    void strategyOnlyWithNothingToCancel() {
        strategy.cancelAllOrders(BTCUSDT, OrderSide.SELL, null, true, null);

        assertThat(fx.exec).isEmpty();
        assertThat(fx.logged(LogLevel.INFO)).containsExactly(
                "No BTCUSDT.BINANCE open, emulated, or inflight SELL orders to cancel");
    }
}
