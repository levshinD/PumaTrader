// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.limit;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.common.component.ComponentRegistry;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.orders.MutableOrder;
import org.junit.jupiter.api.Test;

/** A strategy with the callback queue on, as the backtest and live runtimes will run it. */
class StrategyQueuedDeliveryTest {

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy = fx.strategy();
    private final CallbackQueue queue = fx.bus.callbacks();

    private void start() {
        strategy.start();
        queue.setQueued(true);
    }

    private void drain() {
        assertThat(queue.drain(1_000)).isFalse();
    }

    /** Hooks wait for the command that caused them, where direct delivery runs them inside it. */
    @Test
    void hooksRunAfterTheCommand() {
        strategy.actions.put("onOrderInitialized", _ -> fx.timeline.add("hook"));
        strategy.start();
        strategy.submitOrder(limit("O-1"));
        assertThat(fx.timeline).containsExactly("OrderInitialized", "hook", "SubmitOrder");
        fx.timeline.clear();

        queue.setQueued(true);
        strategy.submitOrder(limit("O-2"));
        drain();

        assertThat(fx.timeline).containsExactly("OrderInitialized", "SubmitOrder", "hook");
    }

    /** A hook that cancels sees the order as it is at the drain, because orders are live. */
    @Test
    void aHookActsOnTheOrdersPresentState() {
        start();
        MutableOrder order = limit("O-1");
        strategy.submitOrder(order);
        strategy.actions.put("onOrderSubmitted",
                _ -> strategy.cancelOrder(order.clientOrderId()));

        fx.process(event(order).account(ACCOUNT).submitted());
        fx.process(event(order).account(ACCOUNT).accepted());
        drain();

        assertThat(strategy.hooks).containsExactly("onOrderInitialized", "onOrderEvent",
                "onOrderSubmitted", "onOrderEvent", "onOrderAccepted", "onOrderEvent",
                "onOrderPendingCancel", "onOrderEvent");
        assertThat(fx.exec).hasSize(1);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    /** An event from before a stop does not reach the hooks after a restart. */
    @Test
    void eventsFromBeforeARestartAreSkipped() {
        start();
        strategy.submitOrder(limit("O-1"));
        strategy.stop();
        strategy.resume();

        drain();
        assertThat(strategy.hooks).isEmpty();

        strategy.submitOrder(limit("O-2"));
        drain();
        assertThat(strategy.hooks).containsExactly("onOrderInitialized", "onOrderEvent");
    }

    /** A strategy taken out of the registry hears nothing more. */
    @Test
    void eventsOfARemovedStrategyAreDropped() {
        var registry = new ComponentRegistry();
        registry.register(strategy);
        start();
        strategy.submitOrder(limit("O-1"));
        registry.deregister(strategy.componentId());
        fx.log.clear();

        drain();
        assertThat(strategy.hooks).isEmpty();
        assertThat(fx.log).isEmpty();
    }
}
