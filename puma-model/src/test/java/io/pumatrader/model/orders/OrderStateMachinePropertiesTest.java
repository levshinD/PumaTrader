// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.matchingVoid;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.specVoid;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static io.pumatrader.model.orders.OrderTestKit.uuid;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;
import org.jspecify.annotations.Nullable;

/**
 * Properties of the order state machine over random event sequences, as the plan asks for the
 * order state machine (CLAUDE.md): a refused event changes nothing, the quantities stay
 * consistent, and replaying the history rebuilds the same order.
 */
class OrderStateMachinePropertiesTest {

    enum Kind {
        SUBMITTED, ACCEPTED, REJECTED, DENIED, EMULATED, RELEASED, CANCELED, EXPIRED, TRIGGERED,
        PENDING_UPDATE, PENDING_CANCEL, MODIFY_REJECTED, TIMEOUT, CANCEL_REJECTED, MODIFY_DENIED,
        CANCEL_DENIED, UPDATED, RECONCILED_UPDATE, FILLED, VOIDED, VOIDED_REOPENED
    }

    /** One step: an event kind with the values it may use. */
    record Step(Kind kind, int quantity, int price, int causation, int tradeId) {

        @Nullable UUID4 causationId() {
            return causation == 0 ? null : uuid(causation);
        }

        OrderEvent toEvent(Order order) {
            var e = event(order).causation(causationId()).ts(price);
            Quantity qty = qty(String.valueOf(quantity));
            return switch (kind) {
                case SUBMITTED -> e.submitted();
                case ACCEPTED -> e.accepted();
                case REJECTED -> e.rejected();
                case DENIED -> e.denied();
                case EMULATED -> e.emulated();
                case RELEASED -> e.released();
                case CANCELED -> e.canceled();
                case EXPIRED -> e.expired();
                case TRIGGERED -> e.triggered();
                case PENDING_UPDATE -> e.quantity(quantity % 3 == 0 ? null : qty).pendingUpdate();
                case PENDING_CANCEL -> e.pendingCancel();
                case MODIFY_REJECTED -> e.modifyRejected();
                case TIMEOUT -> e.reason(OrderCore.INFLIGHT_TIMEOUT_REASON).reconciliation(true)
                        .modifyRejected();
                case CANCEL_REJECTED -> e.cancelRejected();
                case MODIFY_DENIED -> e.modifyDenied();
                case CANCEL_DENIED -> e.cancelDenied();
                case UPDATED -> e.quantity(qty).updated();
                case RECONCILED_UPDATE -> e.quantity(qty).reconciliation(true).updated();
                case FILLED -> fill(order).tradeId("T-" + tradeId).lastQty(qty)
                        .lastPx(Price.parse(price + ".5")).causation(causationId()).ts(price)
                        .build();
                case VOIDED, VOIDED_REOPENED -> fillVoid(order);
            };
        }

        // A void of the trade's first fill, or of a trade the order never saw
        private OrderFillVoided fillVoid(Order order) {
            String trade = "T-" + tradeId;
            OrderFilled fill = null;
            for (OrderEvent event : order.events()) {
                if (event instanceof OrderFilled f && f.tradeId().value().equals(trade)) {
                    fill = f;
                    break;
                }
            }
            var builder = fill != null
                    ? matchingVoid(fill, String.valueOf(quantity))
                    : specVoid(order).tradeId(trade).voidedQty(String.valueOf(quantity));
            return builder.reopened(kind == Kind.VOIDED_REOPENED)
                    .reconciliation(causation % 2 == 1).ts(price).build();
        }
    }

    @Provide
    Arbitrary<List<Step>> steps() {
        // Weighted toward the events that reach fills and voids; every kind still appears
        List<Tuple.Tuple2<Integer, Kind>> weights = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            int weight = switch (kind) {
                case SUBMITTED, ACCEPTED -> 3;
                case FILLED -> 8;
                case VOIDED, VOIDED_REOPENED -> 4;
                default -> 1;
            };
            weights.add(Tuple.of(weight, kind));
        }
        Arbitrary<Step> step = Combinators.combine(
                Arbitraries.frequency(weights),
                Arbitraries.integers().between(1, 30),
                Arbitraries.integers().between(1, 9),
                Arbitraries.integers().between(0, 3),
                Arbitraries.integers().between(1, 6)).as(Step::new);
        return step.list().ofMinSize(1).ofMaxSize(25);
    }

    @Provide
    Arbitrary<OrderType> types() {
        return Arbitraries.of(OrderType.MARKET, OrderType.LIMIT, OrderType.STOP_MARKET,
                OrderType.STOP_LIMIT);
    }

    static OrderBase newOrder(OrderType type) {
        return order(type).quantity("20").price("5.0").triggerPrice("4.0").build();
    }

    /** Applies each step, returning the steps the order accepted. */
    static int run(OrderBase order, List<Step> steps, StepCheck check) {
        int applied = 0;
        for (Step step : steps) {
            OrderEvent event = step.toEvent(order);
            var before = state(order);
            try {
                order.apply(event);
                applied++;
                check.afterApply(order, before, event);
            } catch (OrderException e) {
                assertThat(state(order)).as("refused %s left the order unchanged", step)
                        .isEqualTo(before);
            }
        }
        return applied;
    }

    @FunctionalInterface
    interface StepCheck {
        void afterApply(OrderBase order, OrderTestKit.State before, OrderEvent event);
    }

    @Property(tries = 400)
    void refusedEventsChangeNothingAndAcceptedOnesAppendOneEvent(
            @ForAll("types") OrderType type, @ForAll("steps") List<Step> steps) {
        OrderBase order = newOrder(type);
        int applied = run(order, steps, (o, before, event) -> {
            Statistics.label("applied event is a fill void")
                    .collect(event instanceof OrderFillVoided);
            Statistics.label("status after an applied fill void")
                    .collect(event instanceof OrderFillVoided ? o.status() : "n/a");
            assertThat(o.eventCount()).isEqualTo(before.events() + 1);
            assertThat(o.lastEvent()).isEqualTo(event);
        });
        assertThat(order.eventCount()).isEqualTo(1 + applied);
    }

    @Property(tries = 400)
    void quantitiesStayConsistent(@ForAll("types") OrderType type,
            @ForAll("steps") List<Step> steps) {
        OrderBase order = newOrder(type);
        run(order, steps, (o, before, event) -> {
            Decimal quantity = o.quantity().asDecimal();
            Decimal filled = o.filledQty().asDecimal();
            Decimal unfilled = quantity.checkedSubtract(filled);
            boolean overfilled = unfilled.compareTo(Decimal.ZERO) < 0;
            assertThat(o.overfillQty().asDecimal())
                    .isEqualTo(overfilled ? unfilled.negate() : Decimal.ZERO);
            assertThat(o.voidedQty().compareTo(o.nonReopenedVoidedQty())).isGreaterThanOrEqualTo(0);
            if (o.isOpen()) {
                // Voids not marked reopened never become working again
                Decimal working = unfilled.checkedSubtract(o.nonReopenedVoidedQty().asDecimal());
                assertThat(o.leavesQty().asDecimal()).isEqualTo(
                        working.compareTo(Decimal.ZERO) < 0 ? Decimal.ZERO : working);
            } else if (o.status() == OrderStatus.VOIDED) {
                assertThat(o.leavesQty().isZero()).isTrue();
            }
            assertThat(o.filledQty().isZero()).isEqualTo(o.avgPx() == null);
            if (o.isClosed()) {
                assertThat(o.pendingCommandIds(null)).isEmpty();
                assertThat(o.hasPendingQuantityUpsizes()).isFalse();
            }
            // No claim about tsClosed on open orders: upstream leaves it set after a
            // zero-leaves close is reopened (see legacyZeroLeavesCloseKeepsTsClosed).
        });
    }

    @Property(tries = 400)
    void averagePriceStaysWithinTheFillPrices(@ForAll("types") OrderType type,
            @ForAll("steps") List<Step> steps) {
        OrderBase order = newOrder(type);
        run(order, steps, (o, before, event) -> {
            if (o.avgPx() == null) {
                return;
            }
            Decimal min = null;
            Decimal max = null;
            for (OrderEvent e : o.events()) {
                if (e instanceof OrderFilled f) {
                    Decimal px = f.lastPx().asDecimal();
                    min = min == null || px.compareTo(min) < 0 ? px : min;
                    max = max == null || px.compareTo(max) > 0 ? px : max;
                }
            }
            assertThat(o.avgPx()).isBetween(min, max);
        });
    }

    @Property(tries = 400)
    void replayingTheHistoryRebuildsTheSameOrder(@ForAll("types") OrderType type,
            @ForAll("steps") List<Step> steps) {
        OrderBase order = newOrder(type);
        run(order, steps, (o, before, event) -> { });

        OrderBase replayed = OrderTestKit.replay(order);

        assertThat(state(replayed)).isEqualTo(state(order));
        assertThat(replayed.events()).isEqualTo(order.events());
        assertThat(replayed.getClass()).isEqualTo(order.getClass());
    }

    /**
     * Upstream at 3bc9d273 keeps {@code ts_closed} when an order closed by a zero-leaves update
     * goes through a pending update and an {@code OrderAccepted}: the table takes it to ACCEPTED
     * and the accepted handler does not clear the close time. Pinned so the behaviour is explicit.
     */
    @Example
    void legacyZeroLeavesCloseKeepsTsClosed() {
        OrderBase order = newOrder(OrderType.MARKET);
        List<Step> steps = List.of(
                new Step(Kind.SUBMITTED, 1, 1, 0, 1),
                new Step(Kind.FILLED, 1, 1, 0, 1),
                new Step(Kind.UPDATED, 1, 2, 0, 1),
                new Step(Kind.PENDING_UPDATE, 1, 3, 0, 1),
                new Step(Kind.ACCEPTED, 1, 4, 0, 1));
        for (Step step : steps) {
            order.apply(step.toEvent(order));
        }

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.tsClosed()).isEqualTo(2L); // the update closed it
        assertThat(state(OrderTestKit.replay(order))).isEqualTo(state(order));
    }
}
