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
import static io.pumatrader.trading.StrategyFixture.accepted;
import static io.pumatrader.trading.StrategyFixture.limit;
import static io.pumatrader.trading.StrategyFixture.market;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.BatchModifyOrders;
import io.pumatrader.common.messages.execution.ModifyOrder;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code modify_order} and {@code modify_orders} tests, and added ones. */
class StrategyModifyTest {

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy = fx.strategy();

    private static OrderModification price(Order order, String price) {
        return new OrderModification(order.clientOrderId(), null, px(price), null);
    }

    /** {@code …_routes_non_emulated_orders_to_risk}, with the command's fields added. */
    @Test
    void modifyGoesToTheRiskEngine() {
        Order order = fx.cached(accepted(limit("O-1")));
        ClientId client = new ClientId("CLIENT");
        Params params = Params.builder().put("key", 1).build();

        strategy.modifyOrder(order.clientOrderId(), qty("2.0"), px("51000.0"), null, client,
                params);

        assertThat(fx.exec).isEmpty();
        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(ModifyOrder.class, sent -> {
            assertThat(sent.strategyId()).isEqualTo(STRATEGY);
            assertThat(sent.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(sent.clientOrderId()).isEqualTo(order.clientOrderId());
            assertThat(sent.venueOrderId()).isEqualTo(order.venueOrderId());
            assertThat(sent.quantity()).isEqualTo(qty("2.0"));
            assertThat(sent.price()).isEqualTo(px("51000.0"));
            assertThat(sent.triggerPrice()).isNull();
            assertThat(sent.clientId()).isEqualTo(client);
            assertThat(sent.params()).isEqualTo(params);
        });
    }

    /** {@code …_routes_accepted_algorithm_order_to_risk}: with the client it was cached with. */
    @Test
    void anAlgorithmsAcceptedOrderKeepsItsClient() {
        MutableOrder order = accepted(StrategyFixture.order(OrderType.MARKET, "O-ALGO")
                .quantity("1").execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execSpawnId(new ClientOrderId("O-ALGO")).build());
        ClientId client = new ClientId("CLIENT");
        fx.cache.addOrder(order, null, client, true);

        strategy.modifyOrder(order.clientOrderId(), qty("2"), null, null);

        assertThat(fx.risk).singleElement().extracting(TradingCommand::clientId)
                .isEqualTo(client);
    }

    @Test
    void theOrderIsMarkedThenPublishedThenSent() {
        Order order = fx.cached(accepted(limit("O-1")));
        var onInstrument = new ArrayList<OrderEvent>();
        fx.bus.subscribeOrderEvents(
                fx.bus.switchboard().orderPendingUpdateTopic(BTCUSDT).asPattern(),
                Handler.of("instrument", onInstrument::add));

        strategy.modifyOrder(order.clientOrderId(), qty("2.0"), px("51000.0"), null);

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(fx.timeline).containsExactly("OrderPendingUpdate", "ModifyOrder");
        assertThat(fx.events).singleElement().isInstanceOfSatisfying(OrderPendingUpdate.class,
                event -> {
                    assertThat(event.causationId()).isEqualTo(fx.risk.getFirst().commandId());
                    assertThat(event.quantity()).isEqualTo(qty("2.0"));
                    assertThat(event.accountId()).isEqualTo(ACCOUNT);
                });
        assertThat(onInstrument).isEqualTo(fx.events);
    }

    /** Two cases of {@code test_modify_order_rejects_trigger_for_order_without_trigger}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aTriggerNeedsAStopOrder(boolean isLimit) {
        MutableOrder order = fx.cached(isLimit ? limit("O-1") : market("O-1"));
        String type = isLimit ? "LIMIT" : "MARKET";

        assertThatThrownBy(() -> strategy.modifyOrder(order.clientOrderId(), null, null,
                px("49500.0")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(type + " orders do not have a STOP trigger price");
        assertThat(fx.timeline).isEmpty();
    }

    /** Added. */
    @Test
    void aPriceNeedsALimitOrder() {
        Order order = fx.cached(accepted(market("O-1")));

        assertThatThrownBy(() -> strategy.modifyOrder(order.clientOrderId(), null, px("1"), null))
                .hasMessage("MARKET orders do not have a LIMIT price");
        assertThatThrownBy(() -> strategy.modifyOrders(List.of(price(order, "1")), null, null))
                .hasMessage("MARKET orders do not have a LIMIT price");
        assertThat(fx.timeline).isEmpty();
    }

    /** Added: a trigger price on a type that has one. */
    @Test
    void aStopOrdersTriggerChanges() {
        Order order = fx.cached(accepted(StrategyFixture.order(OrderType.STOP_MARKET, "O-1")
                .quantity("1").triggerPrice("49000.0").build()));

        strategy.modifyOrder(order.clientOrderId(), null, null, px("49500.0"));

        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(ModifyOrder.class,
                sent -> assertThat(sent.triggerPrice()).isEqualTo(px("49500.0")));
    }

    /** Added. */
    @Test
    void aModifyMustChangeSomething() {
        Order order = fx.cached(accepted(limit("O-1")));

        assertThatThrownBy(() -> strategy.modifyOrder(order.clientOrderId(), qty("1.0"),
                px("50000.0"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cannot create command ModifyOrder: quantity, price, and trigger were "
                        + "either None or the same as existing values");
        assertThatThrownBy(
                () -> strategy.modifyOrders(List.of(price(order, "50000.0")), null, null))
                .hasMessage("Cannot create command BatchModifyOrders: quantity, price, and trigger "
                        + "were either None or the same as existing values for O-1");
        assertThat(fx.timeline).isEmpty();

        // While an update is pending, the present quantity is a real request: it undoes the update.
        strategy.modifyOrder(order.clientOrderId(), qty("2.0"), null, null);
        strategy.modifyOrder(order.clientOrderId(), qty("1.0"), null, null);
        assertThat(fx.risk).hasSize(2);
    }

    /** Added. */
    @Test
    void aClosedOrPendingCancelOrderIsNotModified() {
        MutableOrder closed = fx.cached(accepted(limit("O-1")));
        fx.cache.updateOrder(event(closed).account(ACCOUNT).canceled());
        Order canceling = fx.cached(accepted(limit("O-2")));
        strategy.cancelOrder(canceling.clientOrderId());
        fx.timeline.clear();

        for (Order order : List.of(closed, canceling)) {
            strategy.modifyOrder(order.clientOrderId(), qty("2.0"), null, null);
            assertThatThrownBy(
                    () -> strategy.modifyOrders(List.of(price(order, "51000.0")), null, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Cannot create command BatchModifyOrders: state is "
                            + order.status() + ", " + order.clientOrderId());
        }

        assertThat(fx.timeline).isEmpty();
        assertThat(fx.logged(LogLevel.WARN)).containsExactly(
                "Cannot create command ModifyOrder: state is CANCELED, O-1",
                "Cannot create command ModifyOrder: state is PENDING_CANCEL, O-2");
    }

    /** Added: a local order has no venue to wait for, so it is not marked. */
    @Test
    void aLocalOrderIsSentUnmarked() {
        Order order = fx.cached(limit("O-1"));

        strategy.modifyOrder(order.clientOrderId(), qty("2.0"), null, null);

        assertThat(order.status()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(fx.timeline).containsExactly("ModifyOrder");
    }

    @Test
    void aBatchIsMarkedThenSentAsOneCommand() {
        Order first = fx.cached(accepted(limit("O-1")));
        Order second = fx.cached(accepted(limit("O-2")));

        strategy.modifyOrders(List.of(price(first, "51000.0"),
                new OrderModification(second.clientOrderId(), qty("2.0"), null, null)), null, null);

        assertThat(first.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(second.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(fx.timeline).containsExactly("OrderPendingUpdate", "OrderPendingUpdate",
                "BatchModifyOrders");
        assertThat(fx.risk).singleElement().isInstanceOfSatisfying(BatchModifyOrders.class,
                sent -> {
                    assertThat(sent.instrumentId()).isEqualTo(BTCUSDT);
                    assertThat(sent.modifies()).extracting(ModifyOrder::clientOrderId)
                            .containsExactly(first.clientOrderId(), second.clientOrderId());
                    assertThat(sent.modifies()).extracting(ModifyOrder::commandId)
                            .containsExactlyElementsOf(
                                    fx.events.stream().map(OrderEvent::causationId).toList());
                });
    }

    /** {@code test_modify_order_returns_error_when_not_in_cache} and the batch's. */
    @Test
    void aMissingOrderIsRefused() {
        Order present = fx.cached(accepted(limit("O-PRESENT")));
        ClientOrderId missing = new ClientOrderId("O-MISSING");

        assertThatThrownBy(() -> strategy.modifyOrder(missing, qty("1"), null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot modify order: order not found in cache: O-MISSING");
        assertThatThrownBy(() -> strategy.modifyOrders(List.of(price(present, "51000.0"),
                new OrderModification(missing, qty("2.0"), null, null)), null, null))
                .hasMessage("Cannot modify order: order not found in cache: O-MISSING");
        assertThat(fx.timeline).isEmpty();
    }

    /** Added: all orders are checked before the first is marked. */
    @Test
    void aRefusedBatchMarksNothing() {
        Order first = fx.cached(accepted(limit("O-1")));
        Order local = fx.cached(limit("O-2"));
        Order elsewhere = fx.cached(accepted(StrategyFixture.order(OrderType.LIMIT, "O-3")
                .instrumentId(InstrumentId.parse("ETHUSDT.BINANCE")).quantity("1").price("1")
                .build()));

        assertThatThrownBy(() -> strategy.modifyOrders(List.of(), null, null))
                .hasMessage("Cannot batch modify empty order list");
        assertThatThrownBy(() -> strategy.modifyOrders(
                List.of(price(first, "2"), price(local, "2")), null, null))
                .hasMessage("Cannot include emulated or local orders in batch modify");
        assertThatThrownBy(() -> strategy.modifyOrders(
                List.of(price(first, "2"), price(elsewhere, "2")), null, null))
                .hasMessage("Cannot batch modify orders for different instruments: "
                        + "BTCUSDT.BINANCE vs ETHUSDT.BINANCE");
        assertThat(fx.timeline).isEmpty();
        assertThat(first.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    /** {@code test_late_modify_rejection_reaches_running_strategy_before_acceptance}. */
    @Test
    void aLateRejectionReachesTheStrategyBeforeTheAcceptance() {
        strategy.start();
        MutableOrder order = fx.cached(StrategyFixture.order(OrderType.LIMIT, "O-LATE")
                .quantity("10").price("50000.00").build());
        fx.cache.updateOrder(event(order).account(ACCOUNT).submitted());
        strategy.modifyOrder(order.clientOrderId(), qty("30"), px("52000.00"), null);
        strategy.modifyOrder(order.clientOrderId(), qty("20"), px("51000.00"), null);
        List<UUID4> causes = fx.risk.stream().map(TradingCommand::commandId).toList();
        assertThat(fx.risk).extracting(sent -> ((ModifyOrder) sent).venueOrderId())
                .containsExactly(null, null);
        var statusAtHook = new ArrayList<OrderStatus>();
        strategy.actions.put("onOrderModifyRejected", event -> statusAtHook.add(
                strategy.view().tryOrder(order.clientOrderId()).status()));

        fx.process(event(order).account(ACCOUNT).venueOrderId("V-AMENDED").quantity("20")
                .price("51000.00").causation(causes.get(1)).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        OrderEvent rejection = event(order).account(ACCOUNT).reason("First amend rejected")
                .ts(123).causation(causes.get(0)).modifyRejected();
        fx.process(rejection);

        assertThat(statusAtHook).containsExactly(OrderStatus.SUBMITTED);
        assertThat(strategy.received).endsWith(rejection, rejection);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(order.quantity()).isEqualTo(qty("20"));
        assertThat(order.price()).isEqualTo(px("51000.00"));
        assertThat(order.leavesQty()).isEqualTo(qty("20"));
        assertThat(order.venueOrderId().value()).isEqualTo("V-AMENDED");
        assertThat(order.events()).hasSize(6);
        assertThat(order.events().subList(2, 4)).extracting(OrderEvent::causationId)
                .isEqualTo(causes);
        assertThat(order.lastEvent()).isEqualTo(rejection);
    }
}
