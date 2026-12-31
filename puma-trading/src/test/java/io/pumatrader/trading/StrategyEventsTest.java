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
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.market;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.PositionTestKit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code handle_order_event} and {@code handle_position_event} tests, and added ones. */
class StrategyEventsTest {

    private final StrategyFixture fx = new StrategyFixture();

    private TestStrategy running() {
        TestStrategy strategy = fx.strategy();
        strategy.start();
        fx.log.clear();
        return strategy;
    }

    private static OrderEvent rejected(boolean duePostOnly) {
        return event(market("O-1")).account(ACCOUNT).duePostOnly(duePostOnly).rejected();
    }

    /** One event of every type. */
    private static List<OrderEvent> everyOrderEvent() {
        MutableOrder order = market("O-1");
        var kit = event(order).account(ACCOUNT);
        return List.of(order.initEvent(), kit.denied(), kit.emulated(), kit.released(),
                kit.submitted(), kit.rejected(), kit.accepted(), kit.canceled(), kit.expired(),
                kit.triggered(), kit.pendingUpdate(), kit.pendingCancel(), kit.modifyDenied(),
                kit.modifyRejected(), kit.cancelDenied(), kit.cancelRejected(), kit.updated(),
                OrderTestKit.fill(order).build(), OrderTestKit.specVoid(order).build());
    }

    private static List<PositionEvent> everyPositionEvent() {
        var position = PositionTestKit.stubPositionLong();
        OrderFilled fill = position.lastEvent();
        UUID4 id = OrderTestKit.TEST_UUID;
        return List.of(PositionOpened.create(position, fill, id, 0),
                PositionChanged.create(position, fill, id, 0),
                PositionClosed.create(position, fill, id, 0));
    }

    /** {@code test_handle_order_event_logs_and_dispatches_rejection}. */
    @ParameterizedTest
    @CsvSource({"false, false, false, WARN", "false, false, true, WARN",
        "false, true, false, WARN", "false, true, true, WARN", "true, false, false, ",
        "true, false, true, INFO", "true, true, false, WARN", "true, true, true, WARN"})
    void aRejectionIsLoggedAndDispatched(boolean duePostOnly, boolean asWarning,
            boolean logEvents, LogLevel expected) {
        var strategy = fx.register(new TestStrategy(StrategyFixture.config()
                .logRejectedDuePostOnlyAsWarning(asWarning).logEvents(logEvents).build()));
        strategy.start();
        fx.log.clear();
        OrderEvent event = rejected(duePostOnly);

        strategy.handleOrderEvent(event);

        if (expected == null) {
            assertThat(fx.log).isEmpty();
        } else {
            assertThat(fx.log).singleElement().satisfies(line -> {
                assertThat(line.level()).isEqualTo(expected);
                assertThat(line.component()).isEqualTo("TEST-001");
                assertThat(line.message()).isEqualTo("<--[EVT] " + event);
            });
        }
        assertThat(strategy.hooks).containsExactly("onOrderRejected", "onOrderEvent");
    }

    /**
     * {@code test_handle_order_fill_voided_dispatches_to_specific_handler}, for every type: the
     * event published on the strategy's topic reaches its own hook, then the general one.
     */
    @Test
    void everyOrderEventReachesItsHook() {
        TestStrategy strategy = running();

        for (OrderEvent event : everyOrderEvent()) {
            strategy.hooks.clear();
            strategy.received.clear();
            fx.publish(event);
            assertThat(strategy.hooks).containsExactly("on" + event.typeName(), "onOrderEvent");
            assertThat(strategy.received).containsExactly(event, event);
        }
    }

    /** Added: the six refusals are warnings, even when events are not logged. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyRefusalsAreWarnings(boolean logEvents) {
        fx.register(new TestStrategy(StrategyFixture.config().logEvents(logEvents).build()))
                .start();
        fx.log.clear();

        everyOrderEvent().forEach(fx::publish);

        assertThat(fx.logged(LogLevel.WARN)).hasSize(6).allMatch(
                line -> line.matches("<--\\[EVT\\] Order\\w*(Denied|Rejected)\\b.*"));
        assertThat(fx.logged(LogLevel.INFO)).hasSize(logEvents ? 13 : 0);
    }

    /** {@code test_handle_position_event_dispatches_to_handler}. */
    @Test
    void everyPositionEventReachesItsHook() {
        TestStrategy strategy = running();

        for (PositionEvent event : everyPositionEvent()) {
            strategy.hooks.clear();
            fx.publish(event);
            assertThat(strategy.hooks).containsExactly(
                    "on" + event.getClass().getSimpleName(), "onPositionEvent");
        }
        assertThat(fx.logged(LogLevel.INFO)).hasSize(3);
    }

    /** The two {@code …_skips_dispatch_when_stopped} tests. */
    @Test
    void aStoppedStrategyLogsButGetsNoEvents() {
        TestStrategy strategy = running();
        strategy.stop();
        fx.log.clear();

        strategy.handleOrderEvent(rejected(false));
        strategy.handlePositionEvent(everyPositionEvent().getFirst());

        assertThat(strategy.hooks).isEmpty();
        assertThat(fx.log).hasSize(2);
    }

    /** {@code test_strategy_default_handlers_do_not_panic}. */
    @Test
    void theDefaultHooksDoNothing() {
        var strategy = fx.register(new Strategy(StrategyFixture.config().build()) {});
        strategy.start();
        fx.log.clear();

        everyOrderEvent().forEach(strategy::handleOrderEvent);
        everyPositionEvent().forEach(strategy::handlePositionEvent);

        assertThat(fx.logged(LogLevel.ERROR)).isEmpty();
        assertThat(fx.timeline).isEmpty();
    }

    /** Added: a hook that throws is logged, and the general hook still runs. */
    @Test
    void aThrowingHookIsLogged() {
        TestStrategy strategy = running();
        for (String hook : List.of("onOrderRejected", "onOrderEvent", "onPositionOpened",
                "onPositionEvent")) {
            strategy.actions.put(hook, _ -> {
                throw new IllegalStateException(hook + " failed");
            });
        }

        fx.publish(rejected(false));
        fx.publish(everyPositionEvent().getFirst());

        assertThat(strategy.hooks).containsExactly("onOrderRejected", "onOrderEvent",
                "onPositionOpened", "onPositionEvent");
        assertThat(fx.logged(LogLevel.ERROR)).containsExactly("onOrderRejected failed",
                "onOrderEvent failed", "onPositionOpened failed", "onPositionEvent failed");
    }

    /** Added. */
    @Test
    void anErrorInAHookPropagates() {
        TestStrategy strategy = running();
        strategy.actions.put("onOrderRejected", _ -> {
            throw new AssertionError("broken");
        });

        assertThatThrownBy(() -> strategy.handleOrderEvent(rejected(false)))
                .isInstanceOf(AssertionError.class);
    }

    /** Added: the strategy hears its own events only, through a reset, until it is disposed. */
    @Test
    void theStrategysTopicsLastUntilItIsDisposed() {
        TestStrategy strategy = running();
        MutableOrder sibling = StrategyFixture.order(OrderType.MARKET, "O-2")
                .strategyId(new StrategyId("SIBLING-001")).quantity("1").build();
        fx.publish(sibling.initEvent());
        assertThat(strategy.hooks).isEmpty();

        strategy.stop();
        strategy.reset();
        strategy.start();
        fx.publish(rejected(false));
        assertThat(strategy.hooks).containsExactly("onOrderRejected", "onOrderEvent");

        strategy.stop();
        strategy.dispose();
        fx.log.clear();
        fx.publish(rejected(false));
        fx.publish(everyPositionEvent().getFirst());
        assertThat(fx.log).isEmpty();
    }
}
