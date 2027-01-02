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
import static io.pumatrader.model.orders.OrderTestKit.market;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static io.pumatrader.model.orders.OrderTestKit.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderEventType;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.VenueOrderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's pending modify and cancel command tests from {@code orders/mod.rs}. */
class OrderPendingCommandTest {

    /** Upstream's accepted 10 @ 98.00 limit order, submitted by the test builder. */
    static OrderBase acceptedLimit() {
        OrderBase order = order(OrderType.LIMIT).quantity("10").price("98.00").submit(true)
                .build();
        order.apply(event(order).accepted());
        return order;
    }

    @Test
    void pendingUpdateOrderRestoresStatusOnUpdated() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);

        order.apply(event(order).pendingUpdate());
        order.apply(specFill(order).lastQty("10000").build());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("10000"));

        order.apply(event(order).quantity("50000").updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(qty("50000"));
        assertThat(order.leavesQty()).isEqualTo(qty("40000"));
    }

    @Test
    void pendingCancelSupersedesPendingUpdateWithoutLosingPreviousStatus() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).pendingUpdate());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);

        order.apply(event(order).pendingCancel());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);

        OrderEvent repeated = event(order).pendingCancel();
        order.apply(repeated);
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.eventCount()).isEqualTo(6);
        assertThat(order.lastEvent()).isEqualTo(repeated);
    }

    @Test
    void lateFillForHistoricalVenueOrderKeepsCurrentVenueOrderId() {
        VenueOrderId oldId = new VenueOrderId("V-OLD");
        VenueOrderId newId = new VenueOrderId("V-NEW");
        MutableOrder order = market().quantity("10").build();
        order.apply(event(order).venueOrderId(oldId).accepted());
        order.apply(event(order).quantity("10").venueOrderId(newId).updated());
        order.apply(specFill(order).venueOrderId("V-OLD").lastQty("2").tradeId("T-LATE")
                .build());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.filledQty()).isEqualTo(qty("2"));
        assertThat(order.leavesQty()).isEqualTo(qty("8"));
        assertThat(order.venueOrderId()).isEqualTo(newId);
        assertThat(order.venueOrderIds()).containsExactly(oldId, newId);
        assertThat(((io.pumatrader.model.events.order.OrderFilled) order.lastEvent())
                .venueOrderId()).isEqualTo(oldId);
    }

    @Test
    void pendingUpdateAcceptsDelayedSubmitted() {
        MutableOrder order = market().build();
        order.apply(event(order).ts(1_000).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).pendingUpdate());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.accountId()).isEqualTo(new AccountId("SIM-001"));
        assertThat(order.tsSubmitted()).isEqualTo(1_000L);

        order.apply(event(order).account("SIM-002").ts(3_000).submitted());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.accountId()).isEqualTo(new AccountId("SIM-002"));
        assertThat(order.tsSubmitted()).isEqualTo(3_000L);

        order.apply(event(order).quantity("50000").updated());
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(qty("50000"));
    }

    @ParameterizedTest
    @CsvSource({"false, SUBMITTED", "true, ACCEPTED"})
    void rejectedEventPreservesStatusRestoration(boolean acceptedFirst, OrderStatus restored) {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        if (acceptedFirst) {
            order.apply(event(order).accepted());
        }
        OrderStatus previous = order.previousStatus();

        assertThatThrownBy(() -> order.apply(event(order).submitted()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION));
        assertThat(order.previousStatus()).isEqualTo(previous);

        order.apply(event(order).pendingUpdate());
        order.apply(event(order).modifyRejected());
        assertThat(order.status()).isEqualTo(restored);
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, false", "false, true, false", "true, false, false", "true, true, false",
        "false, false, true", "false, true, true", "true, false, true", "true, true, true",
    })
    void commandRefusalsPreserveOtherPendingCommands(boolean secondIsCancel,
            boolean firstDeniedFirst, boolean venueRejected) {
        OrderBase order = acceptedLimit();
        UUID4 first = uuid(1);
        UUID4 second = uuid(2);
        order.apply(event(order).causation(first).pendingUpdate());
        OrderStatus secondKind;
        if (secondIsCancel) {
            order.apply(event(order).causation(second).pendingCancel());
            secondKind = OrderStatus.PENDING_CANCEL;
        } else {
            order.apply(event(order).causation(second).pendingUpdate());
            secondKind = OrderStatus.PENDING_UPDATE;
        }

        OrderEvent refuseFirst = venueRejected
                ? event(order).causation(first).modifyRejected()
                : event(order).causation(first).modifyDenied();
        OrderEvent refuseSecond;
        if (venueRejected) {
            refuseSecond = secondIsCancel ? event(order).causation(second).cancelRejected()
                    : event(order).causation(second).modifyRejected();
        } else {
            refuseSecond = secondIsCancel ? event(order).causation(second).cancelDenied()
                    : event(order).causation(second).modifyDenied();
        }
        OrderEvent firstEvent = firstDeniedFirst ? refuseFirst : refuseSecond;
        OrderEvent secondEvent = firstDeniedFirst ? refuseSecond : refuseFirst;
        OrderStatus remaining = firstDeniedFirst ? secondKind : OrderStatus.PENDING_UPDATE;

        order.apply(firstEvent);
        assertThat(order.status()).isEqualTo(remaining);
        assertThat(order.hasPendingCancelCommand()).isEqualTo(secondIsCancel && firstDeniedFirst);

        OrderBase restored = replay(order);
        assertThat(restored.status()).isEqualTo(remaining);
        assertThat(restored.hasPendingCancelCommand()).isEqualTo(order.hasPendingCancelCommand());
        restored.apply(secondEvent);
        order.apply(secondEvent);

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.price()).isEqualTo(px("98.00"));
        assertThat(order.filledQty()).isEqualTo(qty("0"));
        assertThat(order.leavesQty()).isEqualTo(qty("10"));
        assertThat(order.tsClosed()).isNull();
        assertThat(order.hasPendingCancelCommand()).isFalse();
        assertThat(state(restored)).isEqualTo(state(order));
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void knownModifyOutcomePreservesLegacyPendingCommand(boolean legacyCancel, boolean updated) {
        OrderBase order = acceptedLimit();
        UUID4 cause = uuid(1);
        OrderStatus legacyStatus;
        if (legacyCancel) {
            order.apply(event(order).causation(cause).pendingUpdate());
            order.apply(event(order).pendingCancel());
            legacyStatus = OrderStatus.PENDING_CANCEL;
        } else {
            order.apply(event(order).pendingUpdate());
            order.apply(event(order).causation(cause).pendingUpdate());
            legacyStatus = OrderStatus.PENDING_UPDATE;
        }

        if (updated) {
            order.apply(event(order).quantity("21").price("99.00").causation(cause).updated());
        } else {
            order.apply(event(order).causation(cause).modifyDenied());
        }

        assertThat(order.status()).isEqualTo(legacyStatus);
        assertThat(order.hasPendingCancelCommand()).isEqualTo(legacyCancel);
        OrderBase replayed = replay(order);

        OrderEvent resolution = legacyCancel ? event(order).cancelRejected()
                : event(order).modifyRejected();
        replayed.apply(resolution);
        order.apply(resolution);
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(qty(updated ? "21" : "10"));
        assertThat(order.price()).isEqualTo(px(updated ? "99.00" : "98.00"));
        assertThat(order.filledQty()).isEqualTo(qty("0"));
        assertThat(order.tsClosed()).isNull();
        assertThat(state(order)).isEqualTo(state(replayed));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deniedCommandPreservesInterveningFill(boolean fullyFilled) {
        OrderBase order = acceptedLimit();
        UUID4 commandId = uuid(1);
        order.apply(event(order).causation(commandId).pendingCancel());
        String filledQty = fullyFilled ? "10" : "4";
        order.apply(specFill(order).lastQty(filledQty).lastPx("97.50").build());
        Long closed = order.tsClosed();
        OrderStatus previous = order.previousStatus();

        order.apply(event(order).causation(commandId).cancelDenied());

        assertThat(order.status())
                .isEqualTo(fullyFilled ? OrderStatus.FILLED : OrderStatus.PARTIALLY_FILLED);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.price()).isEqualTo(px("98.00"));
        assertThat(order.filledQty()).isEqualTo(qty(filledQty));
        assertThat(order.leavesQty()).isEqualTo(qty(fullyFilled ? "0" : "6"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("97.50"));
        assertThat(order.tsClosed()).isEqualTo(closed);
        assertThat(order.hasPendingCancelCommand()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deniedCommandDoesNotRestoreSupersededPendingStatus(boolean triggered) {
        OrderBase order = order(OrderType.STOP_LIMIT).quantity("10").price("98.00")
                .triggerPrice("97.00").submit(true).build();
        order.apply(event(order).accepted());
        UUID4 first = uuid(1);
        if (triggered) {
            order.apply(event(order).causation(first).pendingUpdate());
            order.apply(event(order).triggered());
        } else {
            order.apply(event(order).causation(first).pendingCancel());
            order.apply(event(order).accepted());
        }
        OrderStatus expected = triggered ? OrderStatus.TRIGGERED : OrderStatus.ACCEPTED;

        UUID4 second = uuid(2);
        order.apply(event(order).causation(second).pendingCancel());
        order.apply(event(order).causation(second).cancelDenied());

        assertThat(order.status()).isEqualTo(expected);
        assertThat(order.hasPendingCancelCommand()).isFalse();
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.filledQty()).isEqualTo(qty("0"));
    }

    @Test
    void commandUpdatePreservesAnotherPendingCancel() {
        OrderBase order = acceptedLimit();
        UUID4 modify = uuid(1);
        UUID4 cancel = uuid(2);
        order.apply(event(order).causation(modify).pendingUpdate());
        order.apply(event(order).causation(cancel).pendingCancel());

        order.apply(event(order).quantity("11").price("99.00").causation(modify).updated());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.hasPendingCancelCommand()).isTrue();

        order.apply(event(order).causation(cancel).cancelDenied());
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(qty("11"));
        assertThat(order.price()).isEqualTo(px("99.00"));
        assertThat(order.hasPendingCancelCommand()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deniedCommandWithoutMatchingCausationKeepsPending(boolean withCausation) {
        OrderBase order = acceptedLimit();
        order.apply(event(order).causation(uuid(1)).pendingCancel());
        OrderStatus previous = order.previousStatus();

        order.apply(event(order).causation(withCausation ? uuid(2) : null).cancelDenied());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.price()).isEqualTo(px("98.00"));
        assertThat(order.tsClosed()).isNull();
        assertThat(order.hasPendingCancelCommand()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"SUBMITTED", "ACCEPTED", "PARTIALLY_FILLED"})
    void modifyRejectedAfterVenueUpdate(OrderStatus expected) {
        OrderBase order = order(OrderType.LIMIT).quantity("10").price("98.00").build();
        order.apply(event(order).submitted());
        if (expected != OrderStatus.SUBMITTED) {
            order.apply(event(order).accepted());
        }
        String filledQty = "0";
        if (expected == OrderStatus.PARTIALLY_FILLED) {
            order.apply(specFill(order).lastQty("3").build());
            filledQty = "3";
        }
        order.apply(event(order).pendingUpdate());
        order.apply(event(order).quantity("20").price("97.00").updated());
        assertThat(order.status()).isEqualTo(expected);
        OrderStatus previous = order.previousStatus();
        int eventsBefore = order.eventCount();

        OrderModifyRejected rejection = event(order).modifyRejected();
        order.apply(rejection);

        assertThat(order.status()).isEqualTo(expected);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.quantity()).isEqualTo(qty("20"));
        assertThat(order.price()).isEqualTo(px("97.00"));
        assertThat(order.filledQty()).isEqualTo(qty(filledQty));
        assertThat(order.leavesQty()).isEqualTo(qty("20").subtract(qty(filledQty)));
        assertThat(order.eventCount()).isEqualTo(eventsBefore + 1);
        assertThat(order.lastEvent()).isEqualTo(rejection);
    }

    @Test
    void modifyRejectedPreservesTriggeredWithStalePreviousStatus() {
        OrderBase order = order(OrderType.STOP_LIMIT).quantity("10").price("98.00")
                .triggerPrice("99.00").build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).pendingUpdate());
        order.apply(event(order).quantity("20").price("97.00").triggerPrice("98.00").updated());
        order.apply(event(order).triggered());
        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.ACCEPTED);

        OrderModifyRejected rejection = event(order).modifyRejected();
        order.apply(rejection);

        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(order.quantity()).isEqualTo(qty("20"));
        assertThat(order.price()).isEqualTo(px("97.00"));
        assertThat(order.triggerPrice()).isEqualTo(px("98.00"));
        assertThat(order.lastEvent()).isEqualTo(rejection);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class,
            names = {"SUBMITTED", "ACCEPTED", "PENDING_UPDATE", "PENDING_CANCEL"})
    void modifyRejectedWithoutPreviousStatus(OrderStatus status) {
        OrderBase order = market().quantity("10").build();
        if (status == OrderStatus.SUBMITTED) {
            order.apply(event(order).submitted());
        } else {
            order.apply(event(order).accepted());
        }
        if (status == OrderStatus.PENDING_UPDATE) {
            order.apply(event(order).pendingUpdate());
        } else if (status == OrderStatus.PENDING_CANCEL) {
            order.apply(event(order).pendingCancel());
        }

        order.core.clearPreviousStatus();
        int eventsBefore = order.eventCount();
        OrderModifyRejected rejection = event(order).modifyRejected();

        if (status == OrderStatus.PENDING_UPDATE) {
            assertThatThrownBy(() -> order.apply(rejection))
                    .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                            .isEqualTo(OrderException.Kind.NO_PREVIOUS_STATE))
                    .hasMessage("Order had no previous state");
            assertThat(order.eventCount()).isEqualTo(eventsBefore);
        } else {
            order.apply(rejection);
            assertThat(order.lastEvent()).isEqualTo(rejection);
        }

        assertThat(order.status()).isEqualTo(status);
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.previousStatus()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"false, SUBMITTED", "true, ACCEPTED"})
    void modifyRejectedPreservesPendingCancel(boolean acceptedFirst, OrderStatus restored) {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        if (acceptedFirst) {
            order.apply(event(order).accepted());
        }
        order.apply(event(order).pendingUpdate());
        order.apply(event(order).pendingCancel());
        order.apply(event(order).modifyRejected());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.previousStatus()).isEqualTo(restored);

        order.apply(event(order).cancelRejected());
        assertThat(order.status()).isEqualTo(restored);
    }

    @ParameterizedTest
    @EnumSource(OrderStatus.class)
    void modifyAndCancelRejectedTransitionMatrix(OrderStatus status) {
        boolean expected = switch (status) {
            case SUBMITTED, ACCEPTED, TRIGGERED, PARTIALLY_FILLED, PENDING_UPDATE,
                    PENDING_CANCEL -> true;
            case INITIALIZED, EMULATED, RELEASED, DENIED, REJECTED, CANCELED, EXPIRED, FILLED,
                    VOIDED -> false;
        };
        for (OrderEventType kind : new OrderEventType[] {
                OrderEventType.MODIFY_REJECTED, OrderEventType.CANCEL_REJECTED}) {
            if (expected) {
                assertThat(OrderStatusTransitions.transition(status, kind)).isEqualTo(status);
            } else {
                assertThatThrownBy(() -> OrderStatusTransitions.transition(status, kind))
                        .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                                .isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION))
                        .hasMessage("Invalid order state transition");
            }
        }
    }
}
