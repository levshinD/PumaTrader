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
import static io.pumatrader.model.orders.OrderTestKit.matchingVoid;
import static io.pumatrader.model.orders.OrderTestKit.specVoid;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.accepted;
import static io.pumatrader.trading.StrategyFixture.config;
import static io.pumatrader.trading.StrategyFixture.gtd;
import static io.pumatrader.trading.StrategyFixture.limit;
import static io.pumatrader.trading.StrategyFixture.submitted;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.OrderTestKit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's GTD expiry tests, and those marked as added. */
class StrategyGtdTest {

    private static final long EXPIRY = 1_000_000_000L;

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy =
            fx.register(new TestStrategy(config().manageGtdExpiry(true).build()));

    /** A running strategy with a cached, accepted order whose timer is set. */
    private MutableOrder withTimer() {
        strategy.start();
        MutableOrder order = gtd("O-1", EXPIRY);
        strategy.submitOrder(order);
        fx.process(event(order).account(ACCOUNT).submitted());
        fx.process(event(order).account(ACCOUNT).venueOrderId("O-1").accepted());
        assertThat(fx.hasTimer("O-1")).isTrue();
        fx.log.clear();
        return order;
    }

    private void process(OrderEvent event) {
        fx.process(event);
    }

    private void assertCanceled(int times, String id) {
        assertThat(fx.exec).hasSize(times).allSatisfy(sent ->
                assertThat(sent).isInstanceOfSatisfying(CancelOrder.class,
                        cancel -> assertThat(cancel.clientOrderId()).hasToString(id)));
    }

    /** Added: {@code cancel_gtd_expiry} leaves the order open past its expiry. */
    @Test
    void aTimerCanBeCanceledByHand() {
        MutableOrder order = withTimer();

        strategy.cancelGtdExpiry(order.clientOrderId());
        strategy.cancelGtdExpiry(new ClientOrderId("O-9"));
        fx.advanceTo(EXPIRY);

        assertThat(fx.hasTimer("O-1")).isFalse();
        assertThat(fx.exec).isEmpty();
    }

    // -- Setting and firing ----------------------------------------------------------------------

    /** Added: the whole life of a timer that fires. */
    @Test
    void anOrderIsCanceledWhenItExpires() {
        MutableOrder order = withTimer();
        assertThat(fx.clock.nextTimeNs("GTD-EXPIRY:O-1")).hasValue(EXPIRY);

        fx.advanceTo(EXPIRY - 1);
        assertThat(fx.exec).isEmpty();

        fx.advanceTo(EXPIRY);
        assertCanceled(1, "O-1");
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(fx.logged(LogLevel.INFO)).contains("GTD order O-1 expired");
        assertThat(fx.hasTimer("O-1")).isFalse();
        // The user's hook gets the event as well.
        assertThat(strategy.hooks).contains("onTimeEvent");
    }

    /** {@code test_has_gtd_expiry_timer_*}, and which orders get a timer. */
    @Test
    void onlyGtdOrdersGetATimer() {
        strategy.start();
        strategy.submitOrder(limit("O-1"));
        strategy.submitOrderList(List.of(gtd("O-2", EXPIRY), limit("O-3"), gtd("O-4", EXPIRY)));

        assertThat(fx.clock.timerNames()).containsExactly("GTD-EXPIRY:O-2", "GTD-EXPIRY:O-4");
    }

    /** Added: the timer is set after the command is sent, unless the engine has answered. */
    @Test
    void anOrderClosedInsideItsSubmitGetsNoTimer() {
        strategy.start();
        MutableOrder order = gtd("O-1", EXPIRY);
        fx.engine = _ -> fx.process(event(order).denied());

        strategy.submitOrder(order);

        assertThat(order.status()).isEqualTo(OrderStatus.DENIED);
        assertThat(fx.clock.timerCount()).isZero();
    }

    /** Added. */
    @Test
    void anOrderAlreadyExpiredIsCanceledAtOnce() {
        strategy.start();
        fx.clock.setTime(EXPIRY);

        strategy.submitOrder(gtd("O-1", EXPIRY));

        assertThat(fx.risk).hasSize(1);
        assertCanceled(1, "O-1");
        assertThat(fx.clock.timerCount()).isZero();
        assertThat(fx.logged(LogLevel.INFO))
                .contains("GTD order O-1 already expired, canceling immediately");
    }

    /** {@code test_cancel_gtd_expiry_*}: a cancel removes the timer, if there is one. */
    @Test
    void aCancelRemovesTheTimer() {
        withTimer();
        strategy.cancelOrder(new ClientOrderId("O-1"));
        assertCanceled(1, "O-1");
        assertThat(fx.hasTimer("O-1")).isFalse();
    }

    /** {@code test_route_time_event_ignores_unregistered_gtd_timer}. */
    @ParameterizedTest
    @ValueSource(strings = {"GTD-EXPIRY:O-PRESENT", "GTD-EXPIRY:"})
    void aTimerItDidNotSetIsLeftToTheHook(String name) {
        MutableOrder order = fx.cached(accepted(limit("O-PRESENT")));
        strategy.start();

        strategy.handleTimeEvent(new TimeEvent(name, UUID4.parse(
                "00000000-0000-4000-8000-000000000002"), 0, 0));

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(fx.exec).isEmpty();
        assertThat(strategy.hooks).containsExactly("onTimeEvent");
    }

    /** Added: a failed or impossible cancel is logged, and the run goes on. */
    @Test
    void aTimerWhoseOrderCannotBeCanceledIsLogged() {
        withTimer();
        fx.engine = _ -> {
            throw new IllegalStateException("no engine");
        };
        fx.advanceTo(EXPIRY);
        assertThat(fx.logged(LogLevel.ERROR))
                .containsExactly("Failed to cancel expired GTD order O-1: no engine");

        fx.engine = _ -> { };
        strategy.submitOrder(gtd("O-2", EXPIRY + 1));
        fx.cache.reset();
        fx.advanceTo(EXPIRY + 1);
        assertThat(fx.logged(LogLevel.WARN)).contains("GTD order O-2 not found in cache");
    }

    // -- Order events ----------------------------------------------------------------------------

    /**
     * {@code test_handle_order_event_cancels_gtd_timer_for_terminal_event} and
     * {@code …_when_stopped}, with the order closed in the cache as well.
     */
    @ParameterizedTest
    @CsvSource({"canceled, true", "expired, true", "filled, true", "canceled, false",
        "expired, false", "filled, false"})
    void theTimerGoesWhenTheOrderCloses(String kind, boolean running) {
        MutableOrder order = withTimer();
        if (!running) {
            strategy.stop();
            assertThat(fx.hasTimer("O-1")).isTrue();
        }

        var kit = event(order).account(ACCOUNT).venueOrderId("O-1");
        process(switch (kind) {
            case "canceled" -> kit.canceled();
            case "expired" -> kit.expired();
            default -> fill(order).account("ACC-001").venueOrderId("O-1").build();
        });

        assertThat(order.isClosed()).isTrue();
        assertThat(fx.clock.timerCount()).isZero();
        assertThat(fx.exec).isEmpty();
    }

    /** The same tests, for events of an order that is not cached. */
    @ParameterizedTest
    @CsvSource({"filled, false", "rejected, false", "voided, false", "reopened, true",
        "updated, true", "accepted, true"})
    void anEventOfAnUncachedOrderIsTakenAtItsWord(String kind, boolean kept) {
        MutableOrder order = withTimer();
        fx.cache.reset();

        var kit = event(order).account(ACCOUNT).venueOrderId("O-1");
        fx.publish(switch (kind) {
            case "filled" -> fill(order).build();
            case "rejected" -> kit.rejected();
            case "voided" -> specVoid(order).reopened(false).build();
            case "reopened" -> specVoid(order).reopened(true).build();
            case "updated" -> kit.quantity("2.0").updated();
            default -> kit.accepted();
        });

        assertThat(fx.hasTimer("O-1")).isEqualTo(kept);
    }

    /**
     * {@code test_handle_order_event_keeps_gtd_timer_when_cached_order_remains_open},
     * {@code …_skips_gtd_cancel_for_non_terminal} and
     * {@code test_handle_reopened_fill_void_keeps_gtd_timer}.
     */
    @Test
    void theTimerStaysWhileTheOrderIsOpen() {
        MutableOrder order = withTimer();
        fx.publish(fill(order).lastQty("0.5").build());
        fx.publish(specVoid(order).reopened(false).build());
        fx.publish(specVoid(order).reopened(true).build());
        fx.publish(event(order).account(ACCOUNT).modifyRejected());

        assertThat(fx.hasTimer("O-1")).isTrue();
        fx.advanceTo(EXPIRY);
        assertCanceled(1, "O-1");
    }

    /** Added: an update or refused modify that finds the order closed removes the timer. */
    @ParameterizedTest
    @ValueSource(strings = {"updated", "modifyRejected", "modifyDenied"})
    void aLateAnswerToAModifyOfAClosedOrderRemovesTheTimer(String kind) {
        MutableOrder order = withTimer();
        // Closed in the cache only, so the strategy has not heard of it.
        fx.cache.updateOrder(event(order).account(ACCOUNT).venueOrderId("O-1").canceled());
        assertThat(fx.hasTimer("O-1")).isTrue();

        var kit = event(order).account(ACCOUNT).venueOrderId("O-1").quantity("1.0");
        fx.publish(switch (kind) {
            case "updated" -> kit.updated();
            case "modifyRejected" -> kit.modifyRejected();
            default -> kit.modifyDenied();
        });

        assertThat(fx.hasTimer("O-1")).isFalse();
    }

    /** Added: a voided fill that reopens the order sets the timer again. */
    @Test
    void aReopenedOrderGetsItsTimerBack() {
        MutableOrder order = withTimer();
        var filled = fill(order).account("ACC-001").venueOrderId("O-1").build();
        process(filled);
        assertThat(fx.hasTimer("O-1")).isFalse();

        process(matchingVoid(filled, "1.0")
                .reopened(true).build());

        assertThat(order.isOpen()).isTrue();
        assertThat(fx.hasTimer("O-1")).isTrue();
    }

    // -- Refused cancels -------------------------------------------------------------------------

    /** {@code test_cancel_denied_after_expiry_does_not_resubmit_cancel}. */
    @Test
    void aDeniedCancelOfAnExpiredOrderOnlyWarns() {
        strategy.start();
        fx.clock.setTime(EXPIRY);
        MutableOrder order = fx.cached(accepted(gtd("O-1", 1)));

        fx.publish(event(order).account(ACCOUNT).cancelDenied());

        assertThat(fx.exec).isEmpty();
        assertThat(fx.clock.timerCount()).isZero();
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(fx.logged(LogLevel.WARN))
                .contains("GTD cancel denied for expired order O-1; order remains open");
    }

    /**
     * {@code test_handle_cancel_refusal_restores_future_gtd_timer} and
     * {@code test_restored_gtd_timer_event_cancels_order}.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRefusedCancelRestoresTheTimer(boolean denied) {
        strategy.start();
        MutableOrder order = fx.cached(accepted(gtd("O-1", EXPIRY)));

        var kit = event(order).account(ACCOUNT);
        fx.publish(denied ? kit.cancelDenied() : kit.cancelRejected());

        assertThat(fx.clock.nextTimeNs("GTD-EXPIRY:O-1")).hasValue(EXPIRY);
        fx.advanceTo(EXPIRY);
        assertCanceled(1, "O-1");
    }

    /** {@code test_cancel_rejected_restores_timer_after_cancel_order_removes_it}. */
    @Test
    void aRejectedCancelPutsBackTheTimerItRemoved() {
        MutableOrder order = withTimer();
        strategy.cancelOrder(order.clientOrderId());
        assertThat(fx.hasTimer("O-1")).isFalse();

        process(event(order).account(ACCOUNT).cancelRejected());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(fx.hasTimer("O-1")).isTrue();
        assertCanceled(1, "O-1");
    }

    /** {@code test_cancel_rejected_while_submitted_restores_timer_through_acceptance}. */
    @Test
    void aCancelRejectedWhileSubmittedRestoresTheTimer() {
        strategy.start();
        MutableOrder order = gtd("O-1", EXPIRY);
        strategy.submitOrder(order);
        process(event(order).account(ACCOUNT).submitted());
        strategy.cancelOrder(order.clientOrderId());
        assertThat(fx.hasTimer("O-1")).isFalse();

        process(event(order).account(ACCOUNT).cancelRejected());
        assertThat(order.status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(fx.hasTimer("O-1")).isTrue();

        process(event(order).account(ACCOUNT).accepted());
        assertThat(fx.clock.timerNames()).containsExactly("GTD-EXPIRY:O-1");
        assertCanceled(1, "O-1");
    }

    /** {@code test_cancel_rejected_after_acceptance_restores_gtd_expiry}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aCancelRejectedAfterTheAcceptRestoresTheExpiry(boolean expired) {
        strategy.start();
        MutableOrder order = gtd("O-1", EXPIRY);
        strategy.submitOrder(order);
        process(event(order).account(ACCOUNT).submitted());
        strategy.cancelOrder(order.clientOrderId());
        process(event(order).account(ACCOUNT).accepted());
        assertThat(fx.hasTimer("O-1")).isFalse();
        if (expired) {
            fx.clock.setTime(EXPIRY);
        }

        process(event(order).account(ACCOUNT).cancelRejected());
        if (!expired) {
            assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
            assertThat(fx.hasTimer("O-1")).isTrue();
            assertCanceled(1, "O-1");
            fx.advanceTo(EXPIRY);
        }

        assertThat(fx.hasTimer("O-1")).isFalse();
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertCanceled(2, "O-1");
    }

    /**
     * {@code test_cancel_rejected_while_submitted_retries_already_expired_gtd_order} and
     * {@code test_handle_cancel_rejected_retries_already_expired_gtd_order}.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRejectedCancelOfAnExpiredOrderIsRetried(boolean accepted) {
        strategy.start();
        fx.clock.setTime(EXPIRY);
        MutableOrder order = gtd("O-1", 1);
        fx.cached(accepted ? accepted(order) : submitted(order));

        fx.publish(event(order).account(ACCOUNT).cancelRejected());

        assertCanceled(1, "O-1");
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(fx.clock.timerCount()).isZero();
    }

    /**
     * {@code test_cancel_rejected_while_submitted_preserves_existing_gtd_timer},
     * {@code test_handle_cancel_rejected_preserves_existing_gtd_timer} and
     * {@code …_preserves_existing_timer_for_expired_order}: with a timer, nothing is done.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRejectedCancelLeavesAnExistingTimerAlone(boolean expired) {
        MutableOrder order = withTimer();
        if (expired) {
            fx.clock.setTime(EXPIRY + 5);
        }

        fx.publish(event(order).account(ACCOUNT).cancelRejected());

        assertThat(fx.clock.nextTimeNs("GTD-EXPIRY:O-1")).hasValue(EXPIRY);
        assertThat(fx.exec).isEmpty();
        assertThat(fx.logged(LogLevel.DEBUG)).isEmpty();
    }

    /** The {@code test_handle_cancel_rejected_does_not_restore_*} tests, but the emulated one. */
    @ParameterizedTest
    @ValueSource(strings = {"missing", "closed", "nonGtd", "disabled", "stopped"})
    void aRejectedCancelRestoresNothing(String why) {
        StrategyFixture fixture = why.equals("disabled") ? new StrategyFixture() : fx;
        TestStrategy tested = why.equals("disabled") ? fixture.strategy() : strategy;
        tested.start();
        MutableOrder order = accepted(why.equals("nonGtd") ? limit("O-1") : gtd("O-1", EXPIRY));
        OrderEvent rejected = event(order).account(ACCOUNT).cancelRejected();
        if (why.equals("closed")) {
            order.apply(event(order).account(ACCOUNT).canceled());
        }
        if (!why.equals("missing")) {
            fixture.cached(order);
        }
        if (why.equals("stopped")) {
            tested.stop();
        }

        fixture.publish(rejected);

        assertThat(fixture.clock.timerCount()).isZero();
        assertThat(fixture.exec).isEmpty();
    }

    /** Added: while another cancel is still waiting, a rejected one restores nothing. */
    @Test
    void aRejectedCancelWaitsForTheOtherOne() {
        MutableOrder order = withTimer();
        strategy.cancelOrder(order.clientOrderId());

        fx.publish(event(order).account(ACCOUNT).cancelRejected());

        assertThat(order.hasPendingCancelCommand()).isTrue();
        assertThat(fx.clock.timerCount()).isZero();
    }

    /**
     * {@code test_maintain_order_event_restores_gtd_timer_only_in_the_current_lifecycle}: an event
     * from before a restart restores nothing, but one that closes the order still counts.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void queuedEventsRestoreATimerOnlyInTheirOwnLifecycle(boolean current) {
        CallbackQueue queue = fx.bus.callbacks();
        strategy.start();
        MutableOrder closing = gtd("O-2", EXPIRY);
        strategy.submitOrder(closing);
        assertThat(fx.hasTimer("O-2")).isTrue();
        MutableOrder restored = fx.cached(accepted(gtd("O-3", EXPIRY)));
        queue.setQueued(true);

        fx.publish(event(restored).account(ACCOUNT).cancelRejected());
        fx.process(event(closing).denied());
        if (!current) {
            strategy.stop();
            strategy.resume();
        }
        assertThat(queue.drain(100)).isFalse();

        assertThat(fx.hasTimer("O-3")).isEqualTo(current);
        assertThat(fx.hasTimer("O-2")).isFalse();
    }

    // -- Lifecycle -------------------------------------------------------------------------------

    /** {@code test_component_start_reactivates_cached_gtd_orders}, and the two for on_start. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aStartSetsTheTimersOfTheCachedOrders(boolean enabled) {
        var fixture = new StrategyFixture();
        TestStrategy tested = fixture.register(
                new TestStrategy(config().manageGtdExpiry(enabled).build()) {
                    @Override
                    protected void onStart() {
                        fixture.timeline.add("onStart " + fixture.clock.timerNames());
                    }
                });
        fixture.clock.setTime(2_000_000_000L);
        fixture.cached(accepted(gtd("O-FUTURE", 3_000_000_000L)));
        MutableOrder expired = fixture.cached(accepted(gtd("O-EXPIRED", 1_000_000_000L)));
        fixture.cached(accepted(OrderTestKit.order(OrderType.LIMIT)
                .strategyId(new StrategyId("OTHER-002"))
                .instrumentId(StrategyFixture.BTCUSDT).clientOrderId("O-OTHER").quantity("1.0")
                .price("1.0").timeInForce(TimeInForce.GTD)
                .expireTime(3_000_000_000L).build()));

        tested.start();

        if (enabled) {
            assertThat(fixture.timeline).containsExactly("OrderPendingCancel", "CancelOrder",
                    "onStart [GTD-EXPIRY:O-FUTURE]");
            assertThat(expired.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        } else {
            assertThat(fixture.timeline).containsExactly("onStart []");
            assertThat(expired.status()).isEqualTo(OrderStatus.ACCEPTED);
        }
    }

    /** Added: an order that cannot be canceled at the start does not stop the start. */
    @Test
    void aStartGoesOnAfterAnError() {
        fx.clock.setTime(EXPIRY);
        fx.cached(accepted(gtd("O-1", 1)));
        fx.cached(accepted(gtd("O-2", EXPIRY + 1)));
        fx.engine = _ -> {
            throw new IllegalStateException("no engine");
        };

        strategy.start();

        assertThat(strategy.isRunning()).isTrue();
        assertThat(fx.logged(LogLevel.ERROR))
                .containsExactly("Failed to set GTD expiry for O-1: no engine");
        assertThat(fx.hasTimer("O-2")).isTrue();
    }

    /** Added: a timer that fires while stopped does nothing, and a resume does not make up. */
    @Test
    void aTimerThatFiresWhileStoppedDoesNothing() {
        withTimer();
        strategy.stop();
        fx.advanceTo(EXPIRY);
        assertThat(fx.exec).isEmpty();

        strategy.resume();
        assertThat(fx.exec).isEmpty();
    }

    /** Added: a timer kept through a stop fires after the resume. */
    @Test
    void aTimerLastsThroughAStop() {
        withTimer();
        strategy.stop();
        strategy.resume();

        fx.advanceTo(EXPIRY);
        assertCanceled(1, "O-1");
    }

    /** Added. */
    @Test
    void aResetCancelsTheTimersAndAStartSetsThemAgain() {
        withTimer();
        strategy.stop();
        strategy.reset();
        assertThat(fx.clock.timerCount()).isZero();

        strategy.start();
        assertThat(fx.hasTimer("O-1")).isTrue();
        strategy.stop();
        strategy.dispose();
        assertThat(fx.clock.timerCount()).isZero();
    }

    /** Added: a fault ends the strategy, so its timers go too. */
    @Test
    void aFaultCancelsTheTimers() {
        withTimer();
        strategy.fault();
        assertThat(fx.clock.timerCount()).isZero();
    }

    /** Added: releasing only the data subscriptions of a running strategy keeps the timers. */
    @Test
    void releasingSubscriptionsKeepsTheTimers() {
        withTimer();
        strategy.releaseSubscriptions();
        assertThat(fx.hasTimer("O-1")).isTrue();
    }

    /** Added: with the setting off, nothing is set. */
    @Test
    void withoutTheSettingNothingIsManaged() {
        var fixture = new StrategyFixture();
        TestStrategy tested = fixture.strategy();
        tested.start();
        MutableOrder order = gtd("O-1", EXPIRY);
        tested.submitOrder(order);
        fixture.publish(event(order).account(ACCOUNT).cancelRejected());

        assertThat(fixture.clock.timerCount()).isZero();
    }
}
