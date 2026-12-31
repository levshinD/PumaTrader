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
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.accepted;
import static io.pumatrader.trading.StrategyFixture.config;
import static io.pumatrader.trading.StrategyFixture.gtd;
import static io.pumatrader.trading.StrategyFixture.limit;
import static io.pumatrader.trading.StrategyFixture.market;
import static io.pumatrader.trading.StrategyFixture.order;
import static io.pumatrader.trading.StrategyFixture.submitted;
import static io.pumatrader.trading.StrategyFixture.withoutAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.component.ComponentRegistry;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.messages.execution.SubmitOrder;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Currency;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's market exit and managed stop tests, and those marked as added. */
class StrategyMarketExitTest {

    private static final long INTERVAL = 100_000_000L;
    private static final String TIMER = "MARKET_EXIT_CHECK:TEST-001";
    private static final CryptoPerpetual INSTRUMENT =
            InstrumentStubs.testInstrument(px("0.01"), qty("0.50"));

    private final StrategyFixture fx = new StrategyFixture();

    private TestStrategy started(StrategyConfig.Builder config) {
        TestStrategy strategy = fx.register(new TestStrategy(config.build()));
        strategy.start();
        return strategy;
    }

    private TestStrategy started() {
        return started(config());
    }

    private TestStrategy managed() {
        return started(config().manageStop(true));
    }

    /** Lets the clock run through {@code n} checks of the exit. */
    private void checks(int n) {
        for (int i = 0; i < n; i++) {
            fx.advanceTo(fx.clock.timestampNs() + INTERVAL);
        }
    }

    /** Cancels and fills at once, as an engine and a venue without latency. */
    private void fillAtOnce(TradingCommand command) {
        switch (command) {
            case CancelOrder cancel -> {
                Order order = fx.cache.tryOrder(cancel.clientOrderId());
                fx.process(event(order).account(ACCOUNT).canceled());
            }
            case SubmitOrder submit -> {
                Order order = fx.cache.tryOrder(submit.clientOrderId());
                fx.process(event(order).account(ACCOUNT).submitted());
                fx.process(event(order).account(ACCOUNT).venueOrderId(order.clientOrderId().value())
                        .accepted());
                OrderFilled filled = fill(order).account(ACCOUNT.value())
                        .venueOrderId(order.clientOrderId().value())
                        .positionId(Objects.requireNonNull(submit.positionId()).value())
                        .lastPx("10000.00").build();
                fx.process(filled);
                fx.cache.updatePositionFromFill(submit.positionId(), filled);
            }
            default -> throw new AssertionError(command);
        }
    }

    private static void assertIdle(TestStrategy strategy, StrategyFixture fx) {
        assertThat(strategy.isExiting()).isFalse();
        assertThat(fx.clock.timerExists(TIMER)).isFalse();
    }

    // -- Starting an exit ------------------------------------------------------------------------

    /**
     * {@code test_is_exiting_*}, {@code test_market_exit_sets_is_exiting_flag},
     * {@code …_calls_on_market_exit_hook}, {@code …_timer_name_format} and
     * {@code test_check_market_exit_finalizes_when_no_orders_or_positions}.
     */
    @Test
    void anExitWithNothingToDoEndsAtTheFirstCheck() {
        TestStrategy strategy = started();
        assertThat(strategy.isExiting()).isFalse();

        strategy.marketExit();

        assertThat(strategy.isExiting()).isTrue();
        assertThat(strategy.hooks).containsExactly("onMarketExit");
        assertThat(fx.clock.timerNames()).containsExactly(TIMER);
        assertThat(fx.clock.nextTimeNs(TIMER)).hasValue(INTERVAL);
        assertThat(fx.logged(LogLevel.INFO)).contains("Initiating market exit...",
                "Setting market exit timer at 100ms intervals");

        checks(1);
        assertThat(strategy.hooks).containsExactly("onMarketExit", "postMarketExit",
                "onTimeEvent");
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
        assertIdle(strategy, fx);
    }

    /** {@code test_market_exit_second_call_returns_early_when_exiting}. */
    @Test
    void aSecondExitOnlyWarns() {
        TestStrategy strategy = started();
        strategy.marketExit();
        strategy.marketExit();

        assertThat(strategy.isExiting()).isTrue();
        assertThat(strategy.hooks).containsExactly("onMarketExit");
        assertThat(fx.logged(LogLevel.WARN))
                .containsExactly("Market exit called when already in progress");
    }

    /** {@code test_market_exit_returns_early_when_not_running}. */
    @Test
    void anExitNeedsARunningStrategy() {
        TestStrategy strategy = fx.strategy();
        strategy.marketExit();

        assertIdle(strategy, fx);
        assertThat(strategy.hooks).isEmpty();
        assertThat(fx.logged(LogLevel.WARN))
                .containsExactly("Cannot market exit: strategy is not running");
    }

    /** Added. */
    @Test
    void anExitNeedsARegistration() {
        var strategy = new TestStrategy(config().build());
        assertThatThrownBy(strategy::marketExit).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(strategy::cancelMarketExit).isInstanceOf(IllegalStateException.class);
        assertThat(strategy.isExiting()).isFalse();
    }

    /**
     * Added: orders are canceled and positions closed, instrument by instrument in sorted order.
     * With {@code test_market_exit_uses_config_time_in_force_and_reduce_only}.
     */
    @Test
    void theExitCancelsAndClosesByInstrument() {
        TestStrategy strategy = started(config().marketExitTimeInForce(TimeInForce.IOC)
                .marketExitReduceOnly(false));
        fx.cache.addInstrument(INSTRUMENT);
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.50");
        fx.open(INSTRUMENT, "P-2", OrderSide.SELL, "1.00");
        fx.cached(accepted(order(OrderType.LIMIT, "O-3").instrumentId(INSTRUMENT.id())
                .quantity("1.0").price("1.0").build()));
        fx.cached(submitted(limit("O-2")));
        fx.cached(accepted(limit("O-1")));

        strategy.marketExit();

        assertThat(fx.exec).extracting(c -> ((CancelOrder) c).clientOrderId().value())
                .containsExactly("O-1", "O-2", "O-3");
        assertThat(fx.timeline).containsExactly("OrderPendingCancel", "CancelOrder",
                "OrderPendingCancel", "CancelOrder", "OrderPendingCancel", "CancelOrder",
                "OrderInitialized", "SubmitOrder", "OrderInitialized", "SubmitOrder");
        assertThat(fx.risk).extracting(c -> ((SubmitOrder) c).positionId())
                .containsExactly(new PositionId("P-1"), new PositionId("P-2"));
        assertThat(fx.risk).allSatisfy(sent -> {
            Order close = fx.cache.tryOrder(((SubmitOrder) sent).clientOrderId());
            assertThat(close.tags()).containsExactly("MARKET_EXIT");
            assertThat(close.timeInForce()).isEqualTo(TimeInForce.IOC);
            assertThat(close.isReduceOnly()).isFalse();
        });
    }

    /** Added: an instrument that fails does not keep the others from being closed. */
    @Test
    void anErrorDoesNotEndTheExit() {
        TestStrategy strategy = started();
        // BTCUSDT.BINANCE sorts first, and an open order without an account cannot be canceled.
        fx.cached(withoutAccount("O-1"));
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");

        strategy.marketExit();

        assertThat(strategy.isExiting()).isTrue();
        assertThat(fx.logged(LogLevel.ERROR)).containsExactly(
                "Error canceling orders for BTCUSDT.BINANCE: Cannot generate pending cancel "
                        + "event for O-1: account_id is not set",
                "Error closing positions for TEST.VENUE: Cannot close position: instrument "
                        + "TEST.VENUE is not cached");
        assertThat(fx.clock.timerExists(TIMER)).isTrue();
    }

    /** Added: difference from upstream, where a hook that panics ends the run. */
    @Test
    void aThrowingHookDoesNotEndTheExit() {
        TestStrategy strategy = started();
        fx.cached(accepted(limit("O-1")));
        strategy.actions.put("onMarketExit", _ -> {
            throw new IllegalStateException("bad hook");
        });

        strategy.marketExit();

        assertThat(fx.logged(LogLevel.ERROR)).containsExactly("bad hook");
        assertThat(fx.exec).hasSize(1);
        assertThat(strategy.isExiting()).isTrue();
    }

    /** Added: an exit whose timer cannot be set is given up. */
    @Test
    void anExitWithoutATimerIsGivenUp() {
        TestStrategy strategy = started(config()
                .marketExitIntervalMs(StrategyConfig.MAX_MARKET_EXIT_INTERVAL_MS));
        fx.clock.setTime(1_700_000_000_000_000_000L);

        assertThatThrownBy(strategy::marketExit).isInstanceOf(RuntimeException.class);
        assertIdle(strategy, fx);
    }

    /** Added: a stop goes ahead if its exit cannot start. */
    @Test
    void aStopWhoseExitFailsGoesAhead() {
        TestStrategy strategy = started(config().manageStop(true)
                .marketExitIntervalMs(StrategyConfig.MAX_MARKET_EXIT_INTERVAL_MS));
        fx.clock.setTime(1_700_000_000_000_000_000L);

        strategy.stop();

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertIdle(strategy, fx);
        assertThat(fx.logged(LogLevel.WARN)).singleElement().asString()
                .startsWith("Market exit failed during stop: ")
                .endsWith(", proceeding with stop");
    }

    // -- Checking --------------------------------------------------------------------------------

    /** {@code test_check_market_exit_waits_for_open_or_inflight_order}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theExitWaitsForAnOrder(boolean open) {
        TestStrategy strategy = started();
        MutableOrder order = fx.cached(open ? accepted(limit("O-1")) : submitted(limit("O-1")));
        strategy.marketExit();
        // The venue refuses the cancel, so the order goes back to what it was.
        fx.process(event(order).account(ACCOUNT).cancelRejected());

        checks(3);
        assertThat(strategy.isExiting()).isTrue();
        assertThat(order.status())
                .isEqualTo(open ? OrderStatus.ACCEPTED : OrderStatus.SUBMITTED);
        assertThat(fx.exec).hasSize(1);

        fx.process(event(order).account(ACCOUNT).canceled());
        checks(1);
        assertIdle(strategy, fx);
    }

    /**
     * {@code test_market_exit_cancels_active_local_orders_before_finalizing}, for an order that is
     * initialized; the emulated and released ones come with the emulator.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theExitCancelsLocalOrders(boolean manageStop) {
        TestStrategy strategy = started(config().manageStop(manageStop));
        MutableOrder order = limit("O-1");
        strategy.submitOrder(order);

        if (manageStop) {
            strategy.stop();
        } else {
            strategy.marketExit();
        }

        assertThat(fx.exec).singleElement().isInstanceOf(CancelOrder.class);
        checks(1);
        assertThat(strategy.isExiting()).isTrue();

        fx.process(event(order).account(ACCOUNT).canceled());
        checks(1);
        assertIdle(strategy, fx);
        assertThat(strategy.state())
                .isEqualTo(manageStop ? ComponentState.STOPPED : ComponentState.RUNNING);
    }

    /**
     * {@code test_check_market_exit_finalizes_when_max_attempts_reached}, and that a new exit
     * counts from zero ({@code test_market_exit_resets_attempt_counter},
     * {@code test_check_market_exit_increments_attempts_before_finalizing}).
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theExitGivesUpAfterTheLastAttempt(boolean stops) {
        TestStrategy strategy = started(config().manageStop(true).marketExitMaxAttempts(3));
        MutableOrder order = market("O-1");
        strategy.submitOrder(order);
        fx.cached(submitted(limit("O-2")));
        fx.cache.addInstrument(INSTRUMENT);
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");
        if (stops) {
            strategy.stop();
        } else {
            strategy.marketExit();
        }

        checks(2);
        assertThat(strategy.isExiting()).isTrue();
        checks(1);

        assertIdle(strategy, fx);
        assertThat(order.status()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(strategy.state())
                .isEqualTo(stops ? ComponentState.STOPPED : ComponentState.RUNNING);
        assertThat(strategy.hooks).contains("postMarketExit");
        // The local orders are O-1 and the one that closes the position.
        assertThat(fx.logged(LogLevel.WARN)).contains("Market exit max attempts (3) reached, "
                + "completing with open orders: 1, inflight orders: 1, emulated orders: 0, "
                + "active-local orders: 2, open positions: 1");

        if (!stops) {
            strategy.marketExit();
            checks(2);
            assertThat(strategy.isExiting()).isTrue();
        }
    }

    /**
     * {@code test_close_positions_retains_fee_dust}, the retry cases: positions left without
     * orders are closed again, unless they are too small.
     */
    @ParameterizedTest
    @CsvSource({"0.75, 0.50", "0.49, ", "1.00, 1.00"})
    void positionsLeftAreClosedAgain(String quantity, String expected) {
        TestStrategy strategy = started();
        fx.cache.addInstrument(INSTRUMENT);
        strategy.marketExit();
        // Opened by a late fill, after the exit started.
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, quantity);

        checks(1);

        assertThat(strategy.isExiting()).isEqualTo(expected != null);
        if (expected == null) {
            assertThat(fx.risk).isEmpty();
        } else {
            assertThat(fx.risk).singleElement().satisfies(sent -> {
                Order close = fx.cache.tryOrder(((SubmitOrder) sent).clientOrderId());
                assertThat(close.quantity()).isEqualTo(qty(expected));
                assertThat(close.orderSide()).isEqualTo(OrderSide.SELL);
                assertThat(close.isReduceOnly()).isTrue();
                assertThat(close.tags()).containsExactly("MARKET_EXIT");
            });
        }
    }

    /** Added: a position that cannot be checked keeps the exit going, with an error each time. */
    @Test
    void aPositionWithoutItsInstrumentKeepsTheExitGoing() {
        TestStrategy strategy = started();
        strategy.marketExit();
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");

        checks(2);

        assertThat(strategy.isExiting()).isTrue();
        assertThat(fx.logged(LogLevel.ERROR)).hasSize(2);
    }

    /** {@code test_market_exit_retry_sorts_and_deduplicates_instruments}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void instrumentsAreSortedAndClosedOnce(boolean retry) {
        TestStrategy strategy = started();
        if (retry) {
            strategy.marketExit();
        }
        for (String venue : List.of("C", "A", "B")) {
            CryptoPerpetual instrument = at(venue);
            fx.cache.addInstrument(instrument);
            fx.open(instrument, "P-" + venue, OrderSide.BUY, "1.00");
        }
        fx.open(at("A"), "Z-DUP", OrderSide.BUY, "1.00");

        if (retry) {
            checks(1);
        } else {
            strategy.marketExit();
        }

        assertThat(fx.risk).extracting(sent -> ((SubmitOrder) sent).positionId())
                .extracting(id -> Objects.requireNonNull(id).value())
                .containsExactly("P-A", "Z-DUP", "P-B", "P-C");
    }

    private static CryptoPerpetual at(String venue) {
        return CryptoPerpetual.builder().instrumentId(InstrumentId.parse("TEST." + venue))
                .rawSymbol(new Symbol("TEST")).baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USD).settlementCurrency(Currency.USD).isInverse(false)
                .pricePrecision(2).sizePrecision(2).priceIncrement(px("0.01"))
                .sizeIncrement(qty("0.50")).tsEvent(0).tsInit(0).build();
    }

    /** {@code test_route_time_event_ignores_unowned_market_exit_timer}. */
    @Test
    void anotherStrategysTimerIsIgnored() {
        TestStrategy strategy = started();
        strategy.marketExit();

        strategy.handleTimeEvent(timeEvent("MARKET_EXIT_CHECK:OTHER-001"));
        assertThat(strategy.isExiting()).isTrue();

        strategy.handleTimeEvent(timeEvent(TIMER));
        assertThat(strategy.isExiting()).isFalse();
        // Added: a check that arrives after the end does nothing.
        strategy.handleTimeEvent(timeEvent(TIMER));
        assertThat(strategy.hooks).containsOnlyOnce("postMarketExit");
    }

    private static TimeEvent timeEvent(String name) {
        return new TimeEvent(name, UUID4.parse("00000000-0000-4000-8000-000000000002"), 0, 0);
    }

    /** Added: a venue that answers at once, inside each command. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anExitThatClosesEverythingAtOnce(boolean stops) {
        TestStrategy strategy = managed();
        fx.engine = this::fillAtOnce;
        fx.cache.addInstrument(INSTRUMENT);
        fx.cached(accepted(limit("O-1")));
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");
        fx.open(INSTRUMENT, "P-2", OrderSide.SELL, "1.50");

        if (stops) {
            strategy.stop();
        } else {
            strategy.marketExit();
        }
        assertThat(fx.cache.positionsOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(strategy.isExiting()).isTrue();
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);

        checks(1);
        assertIdle(strategy, fx);
        assertThat(fx.risk).hasSize(2);
        assertThat(strategy.state())
                .isEqualTo(stops ? ComponentState.STOPPED : ComponentState.RUNNING);
    }

    // -- Ending ----------------------------------------------------------------------------------

    /**
     * {@code test_finalize_market_exit_handles_hook_panic}, {@code …_resets_state},
     * {@code …_calls_post_market_exit_hook} and {@code …_stops_strategy_when_pending}.
     */
    @Test
    void aThrowingLastHookDoesNotKeepTheStrategyRunning() {
        TestStrategy strategy = managed();
        strategy.actions.put("postMarketExit", _ -> {
            assertThat(strategy.isExiting()).isFalse();
            throw new IllegalStateException("bad hook");
        });

        strategy.stop();
        checks(1);

        assertThat(fx.logged(LogLevel.ERROR)).containsExactly("bad hook");
        assertThat(fx.logged(LogLevel.INFO))
                .contains("Market exit complete, stopping strategy");
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertIdle(strategy, fx);
    }

    /** Added: a stop that fails after its exit is logged. */
    @Test
    void aStopThatFailsAfterItsExitIsLogged() {
        TestStrategy strategy = fx.register(new TestStrategy(config().manageStop(true).build()) {
            @Override
            protected void onStop() {
                throw new IllegalStateException("bad stop");
            }
        });
        strategy.start();
        strategy.stop();
        checks(1);

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPING);
        assertThat(fx.logged(LogLevel.ERROR)).containsExactly("Failed to stop: bad stop");
    }

    /** {@code test_cancel_market_exit_resets_state_without_hooks}: and the stop is dropped. */
    @Test
    void aCanceledExitRunsNoHook() {
        TestStrategy strategy = managed();
        strategy.stop();

        strategy.cancelMarketExit();

        assertIdle(strategy, fx);
        checks(2);
        assertThat(strategy.hooks).containsExactly("onMarketExit");
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
    }

    // -- Stopping --------------------------------------------------------------------------------

    /** {@code test_stop_with_manage_stop_false_cleans_up_active_exit}. */
    @Test
    void aPlainStopEndsTheExit() {
        TestStrategy strategy = started();
        strategy.marketExit();

        strategy.stop();

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertIdle(strategy, fx);
        assertThat(strategy.hooks).containsExactly("onMarketExit");
    }

    /**
     * {@code test_stop_with_manage_stop_true_defers_when_running} and
     * {@code …_returns_early_if_pending}.
     */
    @Test
    void aManagedStopWaitsForItsExit() {
        TestStrategy strategy = managed();

        strategy.stop();
        strategy.stop();

        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
        assertThat(strategy.hooks).containsExactly("onMarketExit");
        assertThat(fx.logged(LogLevel.INFO)).contains("Initiating market exit before stop");
        checks(1);
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertThat(strategy.hooks).containsExactly("onMarketExit", "postMarketExit",
                "onTimeEvent");
    }

    /** Added: a stop during an exit waits for that exit. */
    @Test
    void aStopDuringAnExitWaitsForIt() {
        TestStrategy strategy = managed();
        strategy.marketExit();
        strategy.stop();
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);

        checks(1);
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertThat(strategy.hooks).containsOnlyOnce("onMarketExit");
    }

    /**
     * {@code test_stop_with_manage_stop_true_proceeds_when_not_running}, for a degraded strategy;
     * a stop before the start is an invalid transition, as without a managed stop. Added: it ends
     * the exit that was running.
     */
    @Test
    void aManagedStopOfADegradedStrategyIsImmediate() {
        TestStrategy strategy = managed();
        strategy.marketExit();
        strategy.degrade();

        strategy.stop();

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertIdle(strategy, fx);
        assertThatThrownBy(() -> new TestStrategy(config().manageStop(true).build()).stop())
                .isInstanceOf(RuntimeException.class);
    }

    /** {@code test_finalize_market_exit_stays_running_when_not_pending}, with a managed stop. */
    @Test
    void anExitAloneDoesNotStop() {
        TestStrategy strategy = managed();
        strategy.marketExit();
        checks(1);

        assertIdle(strategy, fx);
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
    }

    /** Added: the registry's stop is managed too, and is not busy when the exit ends. */
    @Test
    void theRegistrysStopIsManaged() {
        TestStrategy strategy = managed();
        var registry = new ComponentRegistry();
        registry.register(strategy);

        registry.stop(strategy.componentId());
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
        assertThat(registry.isBusy(strategy.componentId())).isFalse();

        checks(1);
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
    }

    /** {@code test_exit_ends_when_its_hook_cancels_it}: a stop then goes ahead at once. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aHookCanCancelTheExit(boolean stops) {
        TestStrategy strategy = managed();
        fx.cached(accepted(limit("O-1")));
        strategy.actions.put("onMarketExit", _ -> strategy.cancelMarketExit());

        if (stops) {
            strategy.stop();
        } else {
            strategy.marketExit();
        }

        assertIdle(strategy, fx);
        assertThat(fx.exec).isEmpty();
        assertThat(strategy.state())
                .isEqualTo(stops ? ComponentState.STOPPED : ComponentState.RUNNING);
    }

    /**
     * Added: a stop from inside a hook, at every point of an exit. The strategy ends up stopped,
     * with no exit or timer left.
     */
    @ParameterizedTest
    @CsvSource({
        "onMarketExit, false, false", "onMarketExit, true, false",
        "onMarketExit, false, true", "onMarketExit, true, true",
        "onOrderPendingCancel, false, false", "onOrderPendingCancel, true, false",
        "onOrderPendingCancel, false, true", "onOrderPendingCancel, true, true",
        "onOrderInitialized, false, false", "onOrderInitialized, true, false",
        "onOrderInitialized, false, true", "onOrderInitialized, true, true",
        "postMarketExit, false, false", "postMarketExit, true, false",
        "postMarketExit, false, true", "postMarketExit, true, true",
        "onTimeEvent, false, false", "onTimeEvent, true, false",
        "onTimeEvent, false, true", "onTimeEvent, true, true"})
    void aStopInsideAHook(String hook, boolean manageStop, boolean queued) {
        TestStrategy strategy = started(config().manageStop(manageStop));
        fx.cache.addInstrument(INSTRUMENT);
        fx.engine = this::fillAtOnce;
        fx.cached(accepted(limit("O-1")));
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");
        strategy.actions.put(hook, _ -> {
            strategy.actions.clear();
            strategy.stop();
        });
        CallbackQueue queue = fx.bus.callbacks();
        queue.setQueued(queued);

        strategy.marketExit();
        assertThat(queue.drain(1_000)).isFalse();
        for (int i = 0; i < 4; i++) {
            checks(1);
            assertThat(queue.drain(1_000)).isFalse();
        }

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertIdle(strategy, fx);
        assertThat(fx.logged(LogLevel.ERROR)).isEmpty();
        if (manageStop) {
            assertThat(fx.cache.positionsOpenCount(QueryFilter.ALL, null)).isZero();
        }
    }

    /** Added: a stop that already waits is not made twice if the last hook stops as well. */
    @Test
    void theLastHookCanStopWhileAStopWaits() {
        TestStrategy strategy = managed();
        strategy.actions.put("postMarketExit", _ -> strategy.stop());

        strategy.stop();
        checks(1);

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertThat(strategy.hooks).containsOnlyOnce("onMarketExit", "postMarketExit");
        assertThat(fx.logged(LogLevel.ERROR)).isEmpty();
    }

    /** Added: a hook that takes the strategy out of running ends the exit. */
    @Test
    void aHookThatDegradesTheStrategyEndsTheExit() {
        TestStrategy strategy = started();
        fx.cached(accepted(limit("O-1")));
        strategy.actions.put("onMarketExit", _ -> strategy.degrade());

        strategy.marketExit();

        assertThat(strategy.state()).isEqualTo(ComponentState.DEGRADED);
        assertIdle(strategy, fx);
        assertThat(fx.exec).isEmpty();
    }

    /** Added: after a plain stop inside a hook, the exit sends nothing more. */
    @Test
    void aStopInsideAHookEndsTheCommands() {
        TestStrategy strategy = started();
        fx.cache.addInstrument(INSTRUMENT);
        fx.cached(accepted(limit("O-1")));
        fx.open(INSTRUMENT, "P-1", OrderSide.BUY, "1.00");
        strategy.actions.put("onOrderPendingCancel", _ -> strategy.stop());

        strategy.marketExit();

        assertThat(fx.exec).hasSize(1);
        assertThat(fx.risk).isEmpty();
        assertThat(fx.clock.timerCount()).isZero();
    }

    /** Added: a reset or dispose during an exit leaves no timer and no waiting stop. */
    @ParameterizedTest
    @ValueSource(strings = {"reset", "dispose", "fault"})
    void theLifecycleEndsTheExit(String how) {
        TestStrategy strategy = managed();
        strategy.stop();
        assertThat(strategy.isExiting()).isTrue();

        switch (how) {
            case "reset" -> {
                // A running strategy cannot be reset, and degrading ends the wait.
                strategy.degrade();
                strategy.stop();
                strategy.reset();
            }
            case "dispose" -> {
                strategy.degrade();
                strategy.stop();
                strategy.dispose();
            }
            default -> strategy.fault();
        }

        assertIdle(strategy, fx);
        assertThat(fx.clock.timerCount()).isZero();
    }

    /** Added: the strategy can start again after a managed stop, and exit again. */
    @Test
    void aStrategyCanExitAgainAfterAResume() {
        TestStrategy strategy = managed();
        strategy.stop();
        checks(1);
        strategy.resume();
        strategy.hooks.clear();

        strategy.stop();
        checks(1);
        assertThat(strategy.hooks).containsExactly("onMarketExit", "postMarketExit",
                "onTimeEvent");
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
    }

    // -- New orders during an exit ---------------------------------------------------------------

    /** {@code test_submit_order_denied_during_market_exit_when_not_reduce_only}. */
    @Test
    void aNewOrderIsDenied() {
        TestStrategy strategy = started();
        strategy.marketExit();
        MutableOrder order = gtd("O-1", 1_000_000_000L);

        strategy.submitOrder(order);

        assertThat(order.status()).isEqualTo(OrderStatus.DENIED);
        assertThat(fx.cache.order(order.clientOrderId())).isSameAs(order);
        assertThat(fx.timeline).containsExactly("OrderInitialized", "OrderDenied");
        assertThat(fx.events.get(1)).isInstanceOfSatisfying(OrderDenied.class, denied ->
                assertThat(denied.reason()).isEqualTo("MARKET_EXIT_IN_PROGRESS"));
        assertThat(fx.logged(LogLevel.WARN))
                .contains("Order O-1 denied: MARKET_EXIT_IN_PROGRESS");
        assertThat(fx.clock.timerNames()).containsExactly(TIMER);
    }

    /**
     * {@code test_submit_order_list_denied_during_market_exit_publishes_init_then_denied_events}.
     * Added: one order that is not allowed is enough.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aNewListIsDeniedOrderByOrder(boolean firstAllowed) {
        TestStrategy strategy = started();
        strategy.marketExit();
        MutableOrder first = order(OrderType.MARKET, "O-1").quantity("1")
                .reduceOnly(firstAllowed).build();
        MutableOrder second = market("O-2");

        strategy.submitOrderList(List.of(first, second));

        assertThat(fx.timeline).containsExactly("OrderInitialized", "OrderDenied",
                "OrderInitialized", "OrderDenied");
        assertThat(fx.events).extracting(e -> e.clientOrderId().value())
                .containsExactly("O-1", "O-1", "O-2", "O-2");
        assertThat(first.status()).isEqualTo(OrderStatus.DENIED);
        assertThat(second.status()).isEqualTo(OrderStatus.DENIED);
        assertThat(first.orderListId()).isNull();
    }

    /** {@code test_submit_order_list_market_exit_rejects_non_initialized_without_events}. */
    @Test
    void aListWithASentOrderIsRefusedAsBefore() {
        TestStrategy strategy = started();
        strategy.marketExit();

        assertThatThrownBy(() -> strategy.submitOrderList(List.of(accepted(market("O-1")))))
                .hasMessageContaining("expected INITIALIZED");
        assertThat(fx.events).isEmpty();
    }

    /**
     * {@code test_submit_order_allowed_during_market_exit_when_reduce_only} and
     * {@code …_when_tagged}. Added: the same for a list.
     */
    @ParameterizedTest
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void reduceOnlyAndTaggedOrdersAreSent(boolean reduceOnly, boolean list) {
        TestStrategy strategy = started();
        strategy.marketExit();
        MutableOrder order = order(OrderType.MARKET, "O-1").quantity("1").reduceOnly(reduceOnly)
                .tags(reduceOnly ? null : List.of("MARKET_EXIT")).build();

        if (list) {
            strategy.submitOrderList(List.of(order));
        } else {
            strategy.submitOrder(order);
        }

        assertThat(order.status()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(fx.risk).hasSize(1);
    }

    /** Added: an order of a list whose ID is taken by an open order leaves that order alone. */
    @Test
    void aDenialCannotCloseAnOpenOrder() {
        TestStrategy strategy = started();
        strategy.marketExit();
        MutableOrder open = fx.cached(accepted(limit("O-1")));

        strategy.submitOrderList(List.of(limit("O-1")));

        assertThat(open.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(fx.events).isEmpty();
        assertThat(fx.logged(LogLevel.WARN)).anySatisfy(line ->
                assertThat(line).startsWith("Failed to apply OrderDenied event: "));
    }

    /** Added: a new order is accepted again once the exit is over. */
    @Test
    void ordersAreAcceptedAfterTheExit() {
        TestStrategy strategy = started();
        strategy.marketExit();
        checks(1);

        strategy.submitOrder(market("O-1"));
        assertThat(fx.risk).hasSize(1);
    }
}
