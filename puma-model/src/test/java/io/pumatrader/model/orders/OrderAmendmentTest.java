// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static io.pumatrader.model.orders.OrderLifecycleTest.specFill;
import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.matchingVoid;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static io.pumatrader.model.orders.OrderTestKit.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's amendment tests from {@code orders/mod.rs}: fills that race modify requests,
 * uncorrelated venue updates, timed-out upsizes and legacy zero-leaves updates.
 */
class OrderAmendmentTest {

    private int nextId = 100;

    UUID4 newId() {
        return uuid(nextId++);
    }

    static OrderBase acceptedLimit(int quantity) {
        OrderBase order = order(OrderType.LIMIT).price("1.00000").quantity(String.valueOf(quantity))
                .build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        return order;
    }

    static OrderPendingUpdate pendingUpdate(Order order, @Nullable UUID4 commandId,
            @Nullable Integer quantity) {
        return event(order).causation(commandId)
                .quantity(quantity == null ? null : qty(String.valueOf(quantity)))
                .pendingUpdate();
    }

    static OrderFilled limitFill(Order order, int lastQty, String tradeId) {
        return specFill(order).lastQty(String.valueOf(lastQty)).lastPx("1.00000")
                .tradeId(tradeId).build();
    }

    static OrderBase assertReplays(OrderBase order, OrderStatus expected) {
        OrderBase replayed = replay(order);
        assertThat(order.status()).isEqualTo(expected);
        assertThat(replayed.status()).isEqualTo(expected);
        assertThat(state(replayed)).isEqualTo(state(order));
        return replayed;
    }

    static Quantity q(int value) {
        return qty(String.valueOf(value));
    }

    @ParameterizedTest
    @CsvSource({"false, 100,", "true, 100, 100", "false, 200, 200", "false, 50, 50",
        "false, ,"})
    void pendingUpdateQuantityNormalizesRequestedQuantity(boolean hasPendingUpdate,
            Integer quantity, Integer expected) {
        OrderBase order = acceptedLimit(100);
        if (hasPendingUpdate) {
            order.apply(pendingUpdate(order, newId(), 50));
        }
        assertThat(order.pendingUpdateQuantity(quantity == null ? null : q(quantity)))
                .isEqualTo(expected == null ? null : q(expected));
    }

    @ParameterizedTest
    @CsvSource({"10, 20, 10, 0, 10", "100, 200, 125, 25, 75"})
    void fillBeforeUpsizeUpdateKeepsOrderWorking(int initial, int upsized, int firstFill,
            int expectedOverfill, int secondFill) {
        OrderBase order = acceptedLimit(initial);
        UUID4 commandId = newId();
        order.apply(pendingUpdate(order, commandId, upsized));
        order.apply(limitFill(order, firstFill, "T-1"));

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.filledQty()).isEqualTo(q(firstFill));
        assertThat(order.leavesQty()).isEqualTo(q(0));
        assertThat(order.overfillQty()).isEqualTo(q(expectedOverfill));
        assertThat(order.tsClosed()).isNull();

        order.apply(event(order).quantity(q(upsized)).causation(commandId).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(q(upsized));
        assertThat(order.leavesQty()).isEqualTo(q(secondFill));
        assertThat(order.overfillQty()).isEqualTo(q(0));

        order.apply(limitFill(order, secondFill, "T-2"));

        OrderBase replayed = assertReplays(order, OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(q(upsized));
        assertThat(order.leavesQty()).isEqualTo(q(0));
        assertThat(order.overfillQty()).isEqualTo(q(0));
        assertThat(replayed.filledQty()).isEqualTo(q(upsized));
    }

    @Test
    void fillBeforeDownsizeUpdateClosesOrder() {
        OrderBase order = acceptedLimit(20);
        order.apply(pendingUpdate(order, null, 10));
        order.apply(limitFill(order, 10, "T-1"));
        order.apply(event(order).quantity(q(10)).ts(5_000).updated());

        OrderBase replayed = assertReplays(order, OrderStatus.FILLED);
        assertThat(order.quantity()).isEqualTo(q(10));
        assertThat(order.filledQty()).isEqualTo(q(10));
        assertThat(order.leavesQty()).isEqualTo(q(0));
        assertThat(order.tsClosed()).isEqualTo(5_000L);
        assertThat(replayed.tsClosed()).isEqualTo(5_000L);
    }

    @ParameterizedTest
    @CsvSource({"false, false, FILLED", "true, false, FILLED", "false, true, PARTIALLY_FILLED"})
    void fillRefusalSettlesDeferredFill(boolean denied, boolean reconciliation,
            OrderStatus expected) {
        OrderBase order = acceptedLimit(10);
        UUID4 commandId = newId();
        order.apply(pendingUpdate(order, commandId, 20));
        order.apply(limitFill(order, 10, "T-1"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);

        if (denied) {
            order.apply(event(order).causation(commandId).ts(8_000).modifyDenied());
        } else {
            order.apply(event(order).causation(reconciliation ? null : commandId)
                    .reconciliation(reconciliation)
                    .reason(reconciliation ? OrderCore.INFLIGHT_TIMEOUT_REASON
                            : "ORDER_MODIFY_REJECTED")
                    .ts(8_000).modifyRejected());
        }

        assertReplays(order, expected);
        assertThat(order.tsClosed()).isEqualTo(expected == OrderStatus.FILLED ? 8_000L : null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fillPreservesCommandCorrelationAcrossReconciliationAndOverlap(boolean reconciliation) {
        OrderBase order = acceptedLimit(10);
        UUID4 cmd1 = newId();
        UUID4 cmd2 = newId();
        order.apply(pendingUpdate(order, cmd1, 20));
        order.apply(pendingUpdate(order, cmd2, 30));

        order.apply(event(order).quantity(q(20)).reconciliation(reconciliation).updated());
        order.apply(limitFill(order, 20, "T-1"));
        assertThat(order.isClosed()).isFalse();
        assertThat(order.filledQty()).isEqualTo(q(20));

        order.apply(event(order).quantity(q(30)).causation(cmd2).updated());
        order.apply(limitFill(order, 10, "T-2"));

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.quantity()).isEqualTo(q(30));
        assertThat(order.filledQty()).isEqualTo(q(30));
        assertThat(order.leavesQty()).isEqualTo(q(0));
    }

    @Test
    void fillLegacyPendingUpdateWithoutQuantityClosesOnReplay() {
        OrderBase order = acceptedLimit(10);
        order.apply(pendingUpdate(order, null, null));
        order.apply(limitFill(order, 10, "T-1"));

        assertReplays(order, OrderStatus.FILLED);
    }

    @Test
    void cancelAfterFullFillAndPriceUpdateRejected() {
        OrderBase order = acceptedLimit(10);
        order.apply(specFill(order).lastQty("10").lastPx("1.00000").tradeId("T-1").ts(5_000)
                .build());
        order.apply(event(order).quantity(q(10)).price("1.00100").updated());

        assertThatThrownBy(() -> order.apply(event(order).ts(6_000).canceled()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isEqualTo(5_000L);
    }

    @Test
    void triggerAndPendingCancelPreserveUpsizeLimit() {
        OrderBase order = order(OrderType.STOP_LIMIT).price("1.00000").triggerPrice("1.00100")
                .quantity("100").build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        for (int quantity : new int[] {150, 75, 125}) {
            order.apply(pendingUpdate(order, newId(), quantity));
        }

        order.apply(event(order).triggered());
        order.apply(event(order).pendingCancel());

        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(150));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void uncorrelatedUpdatesPreserveLaterRequestsFifo(boolean reconciliation) {
        OrderBase order = acceptedLimit(100);
        for (int quantity : new int[] {150, 75, 125}) {
            order.apply(pendingUpdate(order, newId(), quantity));
        }
        for (int quantity : new int[] {150, 75}) {
            order.apply(event(order).quantity(q(quantity)).reconciliation(reconciliation)
                    .updated());
        }

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(125));
    }

    @Test
    void uncorrelatedPriceOnlyAckDoesNotSkipPendingDownsize() {
        OrderBase order = acceptedLimit(100);
        for (Integer quantity : new Integer[] {null, 50, 100}) {
            order.apply(pendingUpdate(order, newId(), quantity));
        }
        for (int i = 0; i < 2; i++) {
            order.apply(event(order).quantity(q(100)).price("1.00500").updated());
        }
        order.apply(event(order).quantity(q(50)).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(100));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void uncorrelatedClampedDownsizeResolvesWithoutPhantomUpsize(boolean reconciliation) {
        OrderBase order = acceptedLimit(100);
        order.apply(pendingUpdate(order, newId(), 60));

        order.apply(event(order).quantity(q(50)).reconciliation(reconciliation).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(q(50));
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(50));

        order.apply(limitFill(order, 50, "T-CLAMP-50"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void uncorrelatedClampedDownsizePreservesDeeperDownsizeAndLaterUpsize() {
        OrderBase order = acceptedLimit(100);
        for (int quantity : new int[] {80, 60}) {
            order.apply(pendingUpdate(order, newId(), quantity));
        }
        order.apply(event(order).quantity(q(70)).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.quantity()).isEqualTo(q(70));
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(70));

        OrderBase second = acceptedLimit(100);
        for (int quantity : new int[] {80, 60, 120}) {
            second.apply(pendingUpdate(second, newId(), quantity));
        }
        second.apply(event(second).quantity(q(50)).updated());
        assertThat(second.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(second.quantity()).isEqualTo(q(50));
        assertThat(second.pendingFillQuantityLimit()).isEqualTo(q(120));
    }

    @ParameterizedTest
    @CsvSource({"80, ", "150, ", "80, 50", "150, 50"})
    void uncorrelatedFallbackDoesNotClearEarlierUpsize(int updateQty, Integer secondRequest) {
        OrderBase order = acceptedLimit(100);
        order.apply(pendingUpdate(order, newId(), 200));
        order.apply(pendingUpdate(order, newId(), secondRequest));
        order.apply(event(order).quantity(q(updateQty)).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(200));
    }

    @Test
    void reconciliationPriceUpdateResolvesLeadingPriceOnlyBeforeUpsize() {
        OrderBase order = acceptedLimit(100);
        order.apply(pendingUpdate(order, newId(), null));
        order.apply(pendingUpdate(order, newId(), 200));

        order.apply(event(order).quantity(q(100)).price("1.00500").reconciliation(true)
                .updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(200));

        order.apply(specFill(order).lastQty("100").lastPx("1.00500")
                .tradeId("T-RECON-PRICE-UPSIZE").build());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);

        order.apply(event(order).modifyRejected());
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @ParameterizedTest
    @CsvSource({"canceled, CANCELED", "pending_cancel_canceled, CANCELED",
        "pending_cancel_rejected, FILLED", "expired, EXPIRED"})
    void legacyZeroLeavesUpdateFollowedByTerminalOrPendingCancelReplays(String followUp,
            OrderStatus expected) {
        OrderBase order = acceptedLimit(10);
        order.apply(limitFill(order, 4, "T-1"));
        order.apply(event(order).quantity(q(4)).ts(5_000).updated());

        switch (followUp) {
            case "canceled" -> order.apply(event(order).ts(7_000).canceled());
            case "pending_cancel_canceled", "pending_cancel_rejected" -> {
                UUID4 cancel = newId();
                order.apply(event(order).causation(cancel).pendingCancel());
                if (followUp.equals("pending_cancel_rejected")) {
                    order.apply(event(order).causation(cancel).ts(6_000).cancelRejected());
                } else {
                    order.apply(event(order).ts(7_000).canceled());
                }
            }
            case "expired" -> order.apply(event(order).ts(7_000).expired());
            default -> throw new IllegalArgumentException(followUp);
        }

        assertReplays(order, expected);
        assertThat(order.quantity()).isEqualTo(q(4));
        assertThat(order.filledQty()).isEqualTo(q(4));
        assertThat(order.leavesQty()).isEqualTo(q(0));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lateAcceptedPreservesPendingUpsizeAfterEarlyFill(boolean ackUpsize) {
        OrderBase order = order(OrderType.LIMIT).price("1.00000").quantity("10").build();
        UUID4 commandId = newId();
        order.apply(event(order).submitted());
        order.apply(pendingUpdate(order, commandId, 20));
        order.apply(limitFill(order, 10, "T-LATE-ACC"));
        order.apply(event(order).accepted());

        assertThat(order.hasPendingUpdateCommand()).isFalse();
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(20));

        if (ackUpsize) {
            order.apply(event(order).quantity(q(20)).causation(commandId).updated());
            assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
            assertThat(order.quantity()).isEqualTo(q(20));
            assertThat(order.leavesQty()).isEqualTo(q(10));
        } else {
            order.apply(event(order).causation(commandId).ts(9_000).modifyRejected());
            assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
            assertThat(order.tsClosed()).isEqualTo(9_000L);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"late_fill_then_updated", "late_correlated_venue_reject",
        "terminal_reconciliation_update"})
    void reconciliationTimeoutRetainsUnresolvedUpsizeUntilVenueOutcome(String outcome) {
        OrderBase order = acceptedLimit(10);
        UUID4 commandId = newId();
        order.apply(pendingUpdate(order, commandId, 20));
        order.apply(limitFill(order, 10, "T-TO-1"));
        order.apply(event(order).reason("INFLIGHT_TIMEOUT").reconciliation(true).ts(5_000)
                .modifyRejected());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.hasPendingUpdateCommand()).isFalse();
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(20));
        OrderBase replayed = assertReplays(order, OrderStatus.PARTIALLY_FILLED);
        assertThat(replayed.pendingFillQuantityLimit()).isEqualTo(q(20));

        switch (outcome) {
            case "late_fill_then_updated" -> {
                order.apply(limitFill(order, 5, "T-TO-2"));
                assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
                assertThat(order.filledQty()).isEqualTo(q(15));
                assertThat(order.overfillQty()).isEqualTo(q(5));
                assertThat(order.leavesQty()).isEqualTo(q(0));

                order.apply(event(order).quantity(q(20)).causation(commandId).updated());
                assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
                assertThat(order.quantity()).isEqualTo(q(20));
                assertThat(order.filledQty()).isEqualTo(q(15));
                assertThat(order.leavesQty()).isEqualTo(q(5));
                assertThat(order.overfillQty()).isEqualTo(q(0));

                order.apply(limitFill(order, 5, "T-TO-3"));
                assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
                assertThat(order.filledQty()).isEqualTo(q(20));
                assertThat(order.leavesQty()).isEqualTo(q(0));
            }
            case "late_correlated_venue_reject" -> {
                order.apply(event(order).causation(commandId).ts(9_000).modifyRejected());
                assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
                assertThat(order.quantity()).isEqualTo(q(10));
                assertThat(order.filledQty()).isEqualTo(q(10));
                assertThat(order.leavesQty()).isEqualTo(q(0));
                assertThat(order.tsClosed()).isEqualTo(9_000L);
            }
            case "terminal_reconciliation_update" -> {
                order.apply(event(order).quantity(q(10)).reconciliation(true).ts(9_000)
                        .updated());
                assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
                assertThat(order.quantity()).isEqualTo(q(10));
                assertThat(order.filledQty()).isEqualTo(q(10));
                assertThat(order.leavesQty()).isEqualTo(q(0));
                assertThat(order.tsClosed()).isEqualTo(9_000L);
            }
            default -> throw new IllegalArgumentException(outcome);
        }
    }

    @Test
    void uncorrelatedModifyRejectedPopsOnlyOldestPendingUpdate() {
        OrderBase order = acceptedLimit(10);
        order.apply(pendingUpdate(order, newId(), null));
        order.apply(pendingUpdate(order, newId(), 20));

        order.apply(event(order).modifyRejected());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.hasPendingUpdateCommand()).isTrue();
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(20));

        order.apply(limitFill(order, 10, "T-UNCORR-REJ-1"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.isClosed()).isFalse();

        order.apply(event(order).quantity(q(20)).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(q(20));
        assertThat(order.leavesQty()).isEqualTo(q(10));

        order.apply(limitFill(order, 10, "T-UNCORR-REJ-2"));
        assertThat(order.filledQty()).isEqualTo(q(20));
        assertReplays(order, OrderStatus.FILLED);
    }

    @Test
    void uncorrelatedModifyRejectedConsumesUnresolvedUpsizeBeforePending() {
        OrderBase order = acceptedLimit(10);
        order.apply(pendingUpdate(order, newId(), 15));
        order.apply(event(order).reason("INFLIGHT_TIMEOUT").reconciliation(true)
                .modifyRejected());
        assertThat(order.hasPendingQuantityUpsizes()).isTrue();

        order.apply(pendingUpdate(order, newId(), 20));
        order.apply(event(order).modifyRejected());

        assertThat(order.hasPendingQuantityUpsizes()).isFalse();
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.hasPendingUpdateCommand()).isTrue();
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(20));

        order.apply(limitFill(order, 17, "T-UNCORR-UNRES-1"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.filledQty()).isEqualTo(q(17));
        assertReplays(order, OrderStatus.PENDING_UPDATE);
    }

    @Test
    void uncorrelatedCancelRejectedClearsStackedPendingCancels() {
        OrderBase order = acceptedLimit(10);
        order.apply(event(order).causation(newId()).pendingCancel());
        order.apply(event(order).pendingCancel());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);

        order.apply(event(order).reconciliation(true).cancelRejected());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.hasPendingCancelCommand()).isFalse();
        assertReplays(order, OrderStatus.ACCEPTED);
    }

    @Test
    void correlatedReconciliationUpdateKeepsHigherPendingUpsizeOpen() {
        OrderBase order = acceptedLimit(100);
        UUID4 downsize = newId();
        UUID4 upsize = newId();
        order.apply(pendingUpdate(order, downsize, 80));
        order.apply(pendingUpdate(order, upsize, 150));
        order.apply(limitFill(order, 80, "T-CORR-RECON-1"));

        order.apply(event(order).quantity(q(80)).causation(downsize).reconciliation(true)
                .updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.quantity()).isEqualTo(q(80));
        assertThat(order.filledQty()).isEqualTo(q(80));
        assertThat(order.core.hasPendingUpsizeCommand()).isTrue();

        order.apply(limitFill(order, 70, "T-CORR-RECON-2"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.filledQty()).isEqualTo(q(150));

        order.apply(event(order).quantity(q(150)).causation(upsize).updated());
        assertReplays(order, OrderStatus.FILLED);
    }

    @Test
    void uncorrelatedIntermediateUpdateWithPriceOnlyModifyKeepsHigherTimedOutUpsize() {
        OrderBase order = acceptedLimit(100);
        order.apply(pendingUpdate(order, newId(), 200));
        order.apply(event(order).reason("INFLIGHT_TIMEOUT").reconciliation(true)
                .modifyRejected());
        order.apply(pendingUpdate(order, newId(), null));

        order.apply(event(order).quantity(q(150)).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(q(150));
        assertThat(order.hasPendingQuantityUpsizes()).isTrue();
        assertThat(order.pendingFillQuantityLimit()).isEqualTo(q(200));
        assertReplays(order, OrderStatus.ACCEPTED);
    }

    @ParameterizedTest
    @CsvSource({"pending_update_then_updated, PARTIALLY_FILLED",
        "pending_update_then_rejected, FILLED", "direct_updated_reopen, PARTIALLY_FILLED"})
    void legacyZeroLeavesUpdateFollowedByModificationReplays(String followUp,
            OrderStatus expected) {
        OrderBase order = acceptedLimit(10);
        order.apply(limitFill(order, 4, "T-LEG-MOD-1"));
        order.apply(event(order).quantity(q(4)).ts(5_000).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isEqualTo(5_000L);

        switch (followUp) {
            case "pending_update_then_updated" -> {
                order.apply(pendingUpdate(order, null, null));
                order.apply(event(order).quantity(q(8)).ts(6_000).updated());
                assertThat(order.quantity()).isEqualTo(q(8));
                assertThat(order.leavesQty()).isEqualTo(q(4));
                assertThat(order.tsClosed()).isNull();
            }
            case "pending_update_then_rejected" -> {
                order.apply(pendingUpdate(order, null, null));
                order.apply(event(order).ts(6_000).modifyRejected());
                assertThat(order.tsClosed()).isEqualTo(5_000L);
            }
            case "direct_updated_reopen" -> {
                order.apply(event(order).quantity(q(8)).ts(6_000).updated());
                assertThat(order.quantity()).isEqualTo(q(8));
                assertThat(order.leavesQty()).isEqualTo(q(4));
                assertThat(order.tsClosed()).isNull();
            }
            default -> throw new IllegalArgumentException(followUp);
        }

        assertReplays(order, expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancel", "modify"})
    void legacyZeroLeavesUpdateWithCopendingCommandRefusalReplays(String copending) {
        OrderBase order = acceptedLimit(10);
        UUID4 cmdA = newId();
        UUID4 cmdB = newId();
        order.apply(pendingUpdate(order, cmdA, null));
        if (copending.equals("cancel")) {
            order.apply(event(order).causation(cmdB).pendingCancel());
        } else {
            order.apply(pendingUpdate(order, cmdB, null));
        }

        order.apply(limitFill(order, 4, "T-LEG-COPEND-1"));
        order.apply(event(order).quantity(q(4)).causation(cmdA).ts(5_000).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isEqualTo(5_000L);

        if (copending.equals("cancel")) {
            order.apply(event(order).causation(cmdB).ts(6_000).cancelRejected());
        } else {
            order.apply(event(order).causation(cmdB).ts(6_000).modifyRejected());
        }

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isEqualTo(5_000L);
        assertReplays(order, OrderStatus.FILLED);
    }

    @Test
    void legacyConsecutiveZeroLeavesUpdatesAndOverfillReplay() {
        OrderBase canceled = acceptedLimit(10);
        canceled.apply(limitFill(canceled, 4, "T-LEG-CONSEC-1"));
        canceled.apply(event(canceled).quantity(q(4)).ts(5_000).updated());
        canceled.apply(event(canceled).quantity(q(4)).price("1.00010").ts(6_000).updated());
        canceled.apply(event(canceled).ts(7_000).canceled());
        assertReplays(canceled, OrderStatus.CANCELED);

        OrderBase overfilled = acceptedLimit(10);
        overfilled.apply(limitFill(overfilled, 4, "T-LEG-OVER-1"));
        overfilled.apply(event(overfilled).quantity(q(4)).ts(5_000).updated());
        overfilled.apply(limitFill(overfilled, 1, "T-LEG-OVER-2"));
        assertThat(overfilled.filledQty()).isEqualTo(q(5));
        assertThat(overfilled.overfillQty()).isEqualTo(q(1));
        assertReplays(overfilled, OrderStatus.FILLED);

        OrderBase genuinelyFilled = acceptedLimit(10);
        genuinelyFilled.apply(event(genuinelyFilled).quantity(q(4)).ts(4_000).updated());
        genuinelyFilled.apply(limitFill(genuinelyFilled, 4, "T-GEN-FILL-1"));
        genuinelyFilled.apply(event(genuinelyFilled).quantity(q(4)).price("1.00010").ts(5_000)
                .updated());
        assertThatThrownBy(() -> genuinelyFilled.apply(event(genuinelyFilled).ts(6_000)
                .canceled())).isInstanceOf(OrderException.class);
    }

    // --- Amendments with fill voids ----------------------------------------------------------

    @Test
    void fillAfterReopenedVoidDoesNotCloseAsVoided() {
        OrderBase order = acceptedLimit(10);
        UUID4 commandId = newId();
        OrderFilled firstFill = limitFill(order, 5, "T-REOPEN-1");
        order.apply(firstFill);
        order.apply(matchingVoid(firstFill, "5").reopened(true).build());

        order.apply(pendingUpdate(order, commandId, 20));
        order.apply(limitFill(order, 10, "T-REOPEN-2"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.filledQty()).isEqualTo(q(10));

        order.apply(event(order).causation(commandId).quantity(q(20)).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.leavesQty()).isEqualTo(q(10));
    }

    @Test
    void nonReopenedFillVoidDefersVoidedClosureDuringPendingUpsize() {
        // A fill exhausting net leaves after a non-reopened void stays open while the upsize is
        // pending; rejection of the upsize settles it as Voided
        OrderBase order = acceptedLimit(100);
        OrderFilled firstFill = limitFill(order, 40, "T-VOID-UPSIZE-1");
        order.apply(firstFill);
        order.apply(matchingVoid(firstFill, "10").reopened(false).build());
        order.apply(pendingUpdate(order, newId(), 150));
        order.apply(limitFill(order, 60, "T-VOID-UPSIZE-2"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.leavesQty()).isEqualTo(q(0));

        order.apply(event(order).modifyRejected());
        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);

        // If the upsize succeeds instead, the order stays open with new leaves
        OrderBase order2 = acceptedLimit(100);
        order2.apply(firstFill);
        order2.apply(matchingVoid(firstFill, "10").reopened(false).build());
        order2.apply(pendingUpdate(order2, newId(), 150));
        order2.apply(limitFill(order2, 60, "T-VOID-UPSIZE-3"));
        order2.apply(event(order2).quantity(q(150)).updated());
        assertThat(order2.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order2.leavesQty()).isEqualTo(q(50));

        // A non-timeout reconciled ModifyRejected pops only the oldest pending update
        OrderBase ambiguous = acceptedLimit(100);
        ambiguous.apply(pendingUpdate(ambiguous, newId(), null));
        ambiguous.apply(pendingUpdate(ambiguous, newId(), 60));
        ambiguous.apply(event(ambiguous)
                .reason("Original bet remained executable after ambiguous replace")
                .reconciliation(true).modifyRejected());
        assertThat(ambiguous.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(ambiguous.hasPendingUpdateCommand()).isTrue();

        // A reconciled terminal fill void closes at zero leaves even with a pending upsize
        OrderBase voidOrder = acceptedLimit(100);
        voidOrder.apply(pendingUpdate(voidOrder, newId(), 150));
        OrderFilled fullFill = limitFill(voidOrder, 100, "T-RECON-VOID-TERM");
        voidOrder.apply(fullFill);
        voidOrder.apply(matchingVoid(fullFill, "40").reopened(false).reconciliation(true)
                .build());
        assertThat(voidOrder.status()).isEqualTo(OrderStatus.VOIDED);

        // A reconciled reopened fill void on an overfilled pending upsize stays open
        OrderBase reopened = acceptedLimit(100);
        reopened.apply(pendingUpdate(reopened, newId(), 200));
        OrderFilled overFill = limitFill(reopened, 125, "T-RECON-VOID-REOPEN");
        reopened.apply(overFill);
        reopened.apply(matchingVoid(overFill, "15").reopened(true).reconciliation(true).build());
        assertThat(reopened.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        reopened.apply(event(reopened).quantity(q(200)).reconciliation(true).updated());
        assertThat(reopened.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(reopened.leavesQty()).isEqualTo(q(90));

        // An upsize ack whose gross fills already exhaust the new quantity settles as Voided
        OrderBase gross = acceptedLimit(100);
        gross.apply(pendingUpdate(gross, newId(), 150));
        OrderFilled grossFill = limitFill(gross, 150, "T-VOID-GROSS-UPSIZE");
        gross.apply(grossFill);
        gross.apply(matchingVoid(grossFill, "10").reopened(false).build());
        assertThat(gross.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        gross.apply(event(gross).quantity(q(150)).updated());
        assertThat(gross.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(gross.leavesQty()).isEqualTo(q(0));

        // A non-exact reduction keeps separately retained timed-out upsizes
        OrderBase retained = acceptedLimit(100);
        retained.apply(pendingUpdate(retained, newId(), 200));
        retained.apply(event(retained).reason(OrderCore.INFLIGHT_TIMEOUT_REASON)
                .reconciliation(true).modifyRejected());
        retained.apply(pendingUpdate(retained, newId(), 50));
        retained.apply(event(retained).quantity(q(80)).updated());
        assertThat(retained.quantity()).isEqualTo(q(80));
        assertThat(retained.pendingFillQuantityLimit()).isEqualTo(q(200));

        for (OrderBase o : java.util.List.of(order, order2, ambiguous, voidOrder, reopened, gross,
                retained)) {
            assertThat(state(replay(o))).isEqualTo(state(o));
        }
    }

    @Test
    void reopenedFillVoidOnOverfilledUpsizeStaysOpen() {
        OrderBase order = acceptedLimit(100);
        UUID4 commandId = newId();
        order.apply(pendingUpdate(order, commandId, 200));
        OrderFilled fill = limitFill(order, 125, "T-OVER-VOID");
        order.apply(fill);
        order.apply(matchingVoid(fill, "5").reopened(true).build());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.filledQty()).isEqualTo(q(120));

        order.apply(event(order).causation(commandId).quantity(q(200)).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(q(200));
        assertThat(order.leavesQty()).isEqualTo(q(80));
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 95})
    void updatedAtOrBelowQuantitySettlesDeferredVoided(int updatedQty) {
        OrderBase order = acceptedLimit(100);
        OrderFilled filled = limitFill(order, 40, "T-VOID-SETTLE-1");
        order.apply(filled);
        order.apply(matchingVoid(filled, "10").reopened(false).build());

        UUID4 upsizeId = newId();
        order.apply(pendingUpdate(order, upsizeId, 150));
        order.apply(limitFill(order, 60, "T-VOID-SETTLE-2"));
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.leavesQty()).isEqualTo(Quantity.zero(0));

        order.apply(event(order).causation(upsizeId).quantity(q(updatedQty)).updated());

        assertThat(order.leavesQty()).isEqualTo(Quantity.zero(0));
        assertReplays(order, OrderStatus.VOIDED);
    }
}
