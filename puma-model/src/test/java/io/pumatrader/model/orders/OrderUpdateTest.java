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
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static io.pumatrader.model.orders.OrderTestKit.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's update, cancel rejection, fill report and expiry tests from {@code orders/mod.rs}. */
class OrderUpdateTest {

    static void expectKind(Runnable apply, OrderException.Kind kind) {
        assertThatThrownBy(apply::run).isInstanceOfSatisfying(OrderException.class,
                e -> assertThat(e.kind()).isEqualTo(kind));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "                                      | SUBMITTED        | false",
        "ACCEPTED                              | ACCEPTED         | false",
        "PENDING_CANCEL                        | SUBMITTED        | false",
        "ACCEPTED PENDING_CANCEL               | ACCEPTED         | false",
        "PENDING_CANCEL ACCEPTED               | ACCEPTED         | false",
        "ACCEPTED PENDING_CANCEL ACCEPTED      | ACCEPTED         | false",
        "ACCEPTED TRIGGERED                    | TRIGGERED        | false",
        "ACCEPTED PARTIALLY_FILLED             | PARTIALLY_FILLED | false",
        "ACCEPTED TRIGGERED PENDING_CANCEL     | TRIGGERED        | false",
        "ACCEPTED PARTIALLY_FILLED PENDING_CANCEL | PARTIALLY_FILLED | false",
        "ACCEPTED PENDING_CANCEL PARTIALLY_FILLED | PARTIALLY_FILLED | false",
        "ACCEPTED PENDING_UPDATE               | PENDING_UPDATE   | false",
        "ACCEPTED PENDING_UPDATE               | PENDING_UPDATE   | true",
        "ACCEPTED TRIGGERED PENDING_UPDATE     | PENDING_UPDATE   | false",
        "ACCEPTED TRIGGERED PENDING_UPDATE     | PENDING_UPDATE   | true",
        "ACCEPTED PARTIALLY_FILLED PENDING_UPDATE | PENDING_UPDATE | false",
        "ACCEPTED PARTIALLY_FILLED PENDING_UPDATE | PENDING_UPDATE | true",
    })
    void cancelRejectedPreservesOrderState(String path, OrderStatus expectedStatus,
            boolean modifyRejected) {
        List<OrderStatus> statuses = new ArrayList<>();
        if (path != null) {
            java.util.Arrays.stream(path.trim().split(" ", -1)).filter(n -> !n.isEmpty())
                    .map(OrderStatus::valueOf).forEach(statuses::add);
        }
        OrderType type = statuses.contains(OrderStatus.TRIGGERED) ? OrderType.STOP_LIMIT
                : OrderType.MARKET;
        var builder = order(type).quantity("100000");
        if (type == OrderType.STOP_LIMIT) {
            builder.price("1.00000").triggerPrice("1.00000").triggerType(TriggerType.LAST_PRICE);
        }
        OrderBase order = builder.build();
        order.apply(event(order).submitted());

        for (OrderStatus status : statuses) {
            OrderStatus source = order.status();
            OrderEvent event = switch (status) {
                case ACCEPTED -> event(order).accepted();
                case TRIGGERED -> event(order).triggered();
                case PARTIALLY_FILLED -> specFill(order).lastQty("40000").build();
                case PENDING_UPDATE -> event(order).pendingUpdate();
                case PENDING_CANCEL -> event(order).pendingCancel();
                default -> throw new IllegalArgumentException(status.toString());
            };
            order.apply(event);
            OrderStatus expected = status == OrderStatus.PARTIALLY_FILLED
                    && source == OrderStatus.PENDING_CANCEL ? OrderStatus.PENDING_CANCEL : status;
            assertThat(order.status()).isEqualTo(expected);
        }

        OrderStatus previous = order.previousStatus();
        Quantity quantity = order.quantity();
        Quantity filled = order.filledQty();
        Quantity leaves = order.leavesQty();
        VenueOrderId venueOrderId = order.venueOrderId();
        int eventCount = order.eventCount();
        OrderCancelRejected cancelRejected = event(order).cancelRejected();

        order.apply(cancelRejected);

        assertThat(order.status()).isEqualTo(expectedStatus);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.quantity()).isEqualTo(quantity);
        assertThat(order.filledQty()).isEqualTo(filled);
        assertThat(order.leavesQty()).isEqualTo(leaves);
        assertThat(order.venueOrderId()).isEqualTo(venueOrderId);
        assertThat(order.eventCount()).isEqualTo(eventCount + 1);
        assertThat(order.lastEvent()).isEqualTo(cancelRejected);

        if (expectedStatus == OrderStatus.SUBMITTED) {
            order.apply(event(order).accepted());
            assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        }

        if (expectedStatus == OrderStatus.PENDING_UPDATE) {
            OrderEvent resolution = modifyRejected ? event(order).modifyRejected()
                    : event(order).quantity("80000").updated();
            order.apply(resolution);

            assertThat(order.status()).isEqualTo(previous);
            assertThat(order.previousStatus()).isEqualTo(previous);
            assertThat(order.quantity()).isEqualTo(modifyRejected ? quantity : qty("80000"));
            assertThat(order.filledQty()).isEqualTo(filled);
            assertThat(order.leavesQty()).isEqualTo(order.quantity().subtract(filled));
            assertThat(order.venueOrderId()).isEqualTo(venueOrderId);
        }

        order.apply(event(order).pendingCancel());
        order.apply(event(order).canceled());
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
    }

    @Test
    void rejectedEventPreservesCancelRejectedRestoration() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        OrderStatus previous = order.previousStatus();

        expectKind(() -> order.apply(event(order).submitted()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.previousStatus()).isEqualTo(previous);

        order.apply(event(order).pendingCancel());
        order.apply(event(order).cancelRejected());
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @ParameterizedTest
    @CsvSource({"true, false, client_order_id", "false, true, strategy_id"})
    void updateIdentityMismatchPrecedesFieldValidation(boolean wrongClient,
            boolean wrongStrategy, String field) {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        OrderStatus status = order.status();
        OrderStatus previous = order.previousStatus();
        long tsLast = order.tsLast();
        int events = order.eventCount();

        OrderUpdated template = event(order).price("95.00").updated();
        OrderUpdated updated = new OrderUpdated(template.traderId(),
                wrongStrategy ? new StrategyId("OTHER-001") : template.strategyId(),
                template.instrumentId(),
                wrongClient ? new ClientOrderId("O-INVALID") : template.clientOrderId(),
                null, null, template.quantity(), template.price(), null, null, false,
                template.eventId(), 0, 0, false, null);

        assertThatThrownBy(() -> order.apply(updated))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVARIANT))
                .hasMessageContaining(field);
        assertThat(order.status()).isEqualTo(status);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.tsLast()).isEqualTo(tsLast);
        assertThat(order.eventCount()).isEqualTo(events);
    }

    @Test
    void identityMismatchMessagesNameBothIds() {
        MutableOrder order = market().build();
        OrderUpdated template = event(order).updated();
        OrderUpdated other = new OrderUpdated(template.traderId(), template.strategyId(),
                template.instrumentId(), new ClientOrderId("O-INVALID"), null, null,
                template.quantity(), null, null, null, false, template.eventId(), 0, 0, false,
                null);
        assertThatThrownBy(() -> order.apply(other)).hasMessage(
                "Event client_order_id O-INVALID does not match order client_order_id "
                        + order.clientOrderId());
    }

    @Test
    void updateInvalidTransitionPrecedesFieldValidation() {
        MutableOrder order = market().build();
        order.apply(event(order).denied());
        OrderStatus status = order.status();
        long tsLast = order.tsLast();
        int events = order.eventCount();

        expectKind(() -> order.apply(event(order).price("95.00").updated()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.status()).isEqualTo(status);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(order.tsLast()).isEqualTo(tsLast);
        assertThat(order.eventCount()).isEqualTo(events);
    }

    @Test
    void updateWithInvalidFieldIsRejectedBeforeMutation() {
        // Upstream's direct update panics; through apply the fields are checked first
        MutableOrder order = market().build();
        Quantity original = order.quantity();

        expectKind(() -> order.apply(event(order).quantity("50000").price("95.00").updated()),
                OrderException.Kind.INVALID_ORDER_EVENT);

        assertThat(order.quantity()).isEqualTo(original);
        assertThat(order.eventCount()).isEqualTo(1);
    }

    @Test
    void partiallyFilledOrderCanBeUpdated() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("40000").build());
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("40000"));

        order.apply(event(order).quantity("80000").updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(qty("80000"));
        assertThat(order.leavesQty()).isEqualTo(qty("40000"));
    }

    @ParameterizedTest
    @CsvSource({"false, false, MARKET", "true, true, MARKET", "true, false, LIMIT"})
    void fillReportTagDoesNotExtendOrdinaryAcceptedOrder(boolean reconciliation,
            boolean submitted, OrderType type) {
        var builder = order(type).quantity("1").reconciliation(reconciliation)
                .tags(List.of(OrderCore.FILL_REPORT_ORDER_TAG));
        if (type == OrderType.LIMIT) {
            builder.price("1.10");
        }
        OrderBase order = builder.build();
        if (submitted) {
            order.apply(event(order).submitted());
        }
        order.apply(event(order).accepted());
        order.apply(specFill(order).tradeId("T-OWNED-1").lastQty("1").build());
        var before = state(order);

        expectKind(() -> order.apply(specFill(order).tradeId("T-OWNED-2").lastQty("1").build()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.isFillReportOrder()).isFalse();
        assertThat(state(order)).isEqualTo(before);
    }

    static OrderBase acceptedFillReportOrder() {
        OrderBase order = market().quantity("1").reconciliation(true)
                .tags(List.of(OrderCore.FILL_REPORT_ORDER_TAG)).build();
        order.apply(event(order).accepted());
        return order;
    }

    @ParameterizedTest
    @CsvSource({"instrument", "side", "account", "venue"})
    void fillReportOrderRejectsMismatchedFillIdentity(String field) {
        OrderBase order = acceptedFillReportOrder();
        order.apply(specFill(order).tradeId("T-IDENTITY-1").lastQty("1").build());
        var before = state(order);
        var invalid = specFill(order).tradeId("T-IDENTITY-2").lastQty("1").eventId(uuid(9));
        switch (field) {
            case "instrument" -> invalid.instrumentId(InstrumentId.parse("GBP/USD.SIM"));
            case "side" -> invalid.side(OrderSide.SELL);
            case "account" -> invalid.account("OTHER-001");
            case "venue" -> invalid.venueOrderId("V-OTHER");
            default -> throw new IllegalArgumentException(field);
        }

        expectKind(() -> order.apply(invalid.build()), OrderException.Kind.INVALID_ORDER_EVENT);
        assertThat(state(order)).isEqualTo(before);
    }

    @Test
    void fillReportOrderExpandsAndReplays() {
        OrderBase order = acceptedFillReportOrder();
        String[][] fills = {{"T-1", "1", "1.10"}, {"T-2", "2", "1.20"}, {"T-3", "3", "1.30"}};
        for (String[] fill : fills) {
            order.apply(specFill(order).tradeId(fill[0]).lastQty(fill[1]).lastPx(fill[2])
                    .commission("0.10 USD").build());
        }
        OrderBase replayed = replay(order);

        assertThat(order.isFillReportOrder()).isTrue();
        assertThat(order.quantity()).isEqualTo(qty("6"));
        assertThat(order.filledQty()).isEqualTo(qty("6"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.overfillQty()).isEqualTo(qty("0"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tradeIds()).containsExactly(new TradeId("T-1"), new TradeId("T-2"),
                new TradeId("T-3"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("0.30 USD"));
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    @Test
    void fillReportOrderPartialFillClearsClosedTimestamp() {
        OrderBase order = acceptedFillReportOrder();
        order.apply(specFill(order).tradeId("T-1").lastQty("1").ts(10).build());
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isEqualTo(10L);

        order.apply(event(order).quantity("4").reconciliation(true).updated());
        order.apply(specFill(order).tradeId("T-2").lastQty("1").ts(20).build());
        OrderBase replayed = replay(order);

        assertThat(order.quantity()).isEqualTo(qty("4"));
        assertThat(order.filledQty()).isEqualTo(qty("2"));
        assertThat(order.leavesQty()).isEqualTo(qty("2"));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.tsClosed()).isNull();
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    @Test
    void reconciliationUpdateClosesOrderAtFilledQuantity() {
        OrderBase order = market().quantity("100").build();
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("40").build());
        OrderUpdated updated = event(order).quantity("40").reconciliation(true).ts(5_000)
                .updated();

        order.apply(updated);
        OrderBase replayed = replay(order);

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.quantity()).isEqualTo(qty("40"));
        assertThat(order.filledQty()).isEqualTo(qty("40"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.tsClosed()).isEqualTo(5_000L);
        assertThat(order.tsLast()).isEqualTo(5_000L);
        assertThat(order.eventCount()).isEqualTo(4);
        assertThat(order.lastEvent()).isEqualTo(updated);
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    @Test
    void triggeredOrderCanBeUpdated() {
        OrderBase order = order(OrderType.STOP_LIMIT)
                .instrumentId(InstrumentId.parse("ETHUSDT-LINEAR.BYBIT")).quantity("100000")
                .price("0.99500").triggerPrice("1.00000").triggerType(TriggerType.LAST_PRICE)
                .build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).triggered());
        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);

        order.apply(event(order).quantity("80000").updated());

        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(order.quantity()).isEqualTo(qty("80000"));
    }

    @Test
    void updatedWithIsQuoteQuantityClearsFlag() {
        MutableOrder order = market().quantity("10.000000").quoteQuantity(true).build();
        assertThat(order.isQuoteQuantity()).isTrue();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());

        order.apply(event(order).quantity("47.393365").isQuoteQuantity(false).updated());

        assertThat(order.isQuoteQuantity()).isFalse();
        assertThat(order.quantity()).isEqualTo(qty("47.393365"));
        assertThat(order.leavesQty()).isEqualTo(qty("47.393365"));
    }

    @Test
    void updatedDefaultIsQuoteQuantityClearsFlag() {
        MutableOrder order = market().quantity("10.000000").quoteQuantity(true).build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());

        order.apply(event(order).quantity("8.000000").updated());

        assertThat(order.isQuoteQuantity()).isFalse();
        assertThat(order.quantity()).isEqualTo(qty("8.000000"));
    }

    @ParameterizedTest
    @CsvSource({"40000, EXPIRED, 10", "100000, FILLED, 20"})
    void expiredOrderReceivingFill(String fillQty, OrderStatus expected, long closedAt) {
        OrderBase order = order(OrderType.LIMIT).quantity("100000").price("1.00000")
                .timeInForce(TimeInForce.GTD).expireTime(10L).build();
        order.apply(event(order).accepted());
        order.apply(event(order).ts(10).expired());
        OrderFilled fill = specFill(order).lastQty(fillQty).lastPx("1.25000")
                .commission("2 USD").ts(20).build();
        order.apply(fill);
        OrderEvent repeatedExpiry = event(order).ts(30).expired();
        order.apply(repeatedExpiry);
        OrderBase replayed = replay(order);
        Quantity leaves = qty("100000").subtract(qty(fillQty));

        assertThat(order.status()).isEqualTo(expected);
        assertThat(order.filledQty()).isEqualTo(qty(fillQty));
        assertThat(order.leavesQty()).isEqualTo(leaves);
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.25"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("2 USD"));
        assertThat(order.tsClosed()).isEqualTo(closedAt);
        assertThat(order.tsLast()).isEqualTo(20L);
        assertThat(order.eventCount()).isEqualTo(5);
        assertThat(order.lastEvent()).isEqualTo(repeatedExpiry);
        assertThat(state(replayed)).isEqualTo(state(order));
        assertThat(replayed.events()).isEqualTo(order.events());

        expectKind(() -> order.apply(repeatedExpiry), OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.events()).isEqualTo(replayed.events());
        assertThat(order.isClosed()).isTrue();
        assertThat(order.isOpen()).isFalse();
        expectKind(() -> order.apply(fill), OrderException.Kind.DUPLICATE_FILL);
        assertThat(order.filledQty()).isEqualTo(qty(fillQty));
    }

    @Test
    void expiredOrderRejectsExpiryWithoutNewFill() {
        MutableOrder order = market().build();
        order.apply(event(order).accepted());
        order.apply(event(order).ts(10).expired());
        List<OrderEvent> events = List.copyOf(order.events());

        expectKind(() -> order.apply(event(order).ts(30).expired()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.status()).isEqualTo(OrderStatus.EXPIRED);
        assertThat(order.tsClosed()).isEqualTo(10L);
        assertThat(order.tsLast()).isEqualTo(10L);
        assertThat(order.events()).isEqualTo(events);
    }

    @Test
    void filledOrderRejectsExpiryWithoutPriorExpiry() {
        MutableOrder order = market().build();
        order.apply(event(order).accepted());
        order.apply(specFill(order).build());

        expectKind(() -> order.apply(event(order).expired()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("100000"));
        assertThat(order.eventCount()).isEqualTo(3);
    }

    @Test
    void canceledOrderAcceptsRepeatedCancelAfterPartialFill() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).canceled());
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(order.isClosed()).isTrue();

        order.apply(specFill(order).lastQty("50000").tradeId("FILL-1").build());
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(order.filledQty()).isEqualTo(qty("50000"));
        assertThat(order.leavesQty()).isEqualTo(qty("50000"));
        assertThat(order.isClosed()).isTrue();
        assertThat(order.isOpen()).isFalse();

        order.apply(event(order).canceled());
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(order.filledQty()).isEqualTo(qty("50000"));
        assertThat(order.leavesQty()).isEqualTo(qty("50000"));
        assertThat(order.events()).filteredOn(e -> e instanceof OrderCanceled).hasSize(2);
        assertThat(order.isClosed()).isTrue();
    }

    @Test
    void canceledOrderRejectsRepeatedCancelWithoutFill() {
        MutableOrder order = market().build();
        order.apply(event(order).accepted());
        order.apply(event(order).canceled());

        expectKind(() -> order.apply(event(order).canceled()),
                OrderException.Kind.INVALID_STATE_TRANSITION);
    }

    @Test
    void updatedPreservesPendingCancelAfterFill() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        Long tsAccepted = order.tsAccepted();
        List<VenueOrderId> venueOrderIds = List.copyOf(order.venueOrderIds());
        order.apply(event(order).pendingCancel());
        order.apply(specFill(order).lastQty("10000").build());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.previousStatus()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        order.apply(event(order).quantity("150000").updated());

        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_CANCEL);
        assertThat(order.hasPendingCancelCommand()).isTrue();
        assertThat(order.quantity()).isEqualTo(qty("150000"));
        assertThat(order.filledQty()).isEqualTo(qty("10000"));
        assertThat(order.leavesQty()).isEqualTo(qty("140000"));
        assertThat(order.tsAccepted()).isEqualTo(tsAccepted);
        assertThat(order.venueOrderIds()).isEqualTo(venueOrderIds);
    }

    @Test
    void triggeredOnStopMarketOrderIsInvalid() {
        // Market-style stops execute on trigger and have no triggered state
        OrderBase order = order(OrderType.STOP_MARKET)
                .instrumentId(InstrumentId.parse("ETHUSDT-LINEAR.BYBIT")).quantity("1")
                .triggerPrice("1.00000").triggerType(TriggerType.LAST_PRICE).build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());

        assertThatThrownBy(() -> order.apply(event(order).triggered()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_ORDER_EVENT))
                .hasMessage("Invalid event for order type");
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void triggeredOnStopLimitOrderSucceeds() {
        OrderBase order = order(OrderType.STOP_LIMIT)
                .instrumentId(InstrumentId.parse("ETHUSDT-LINEAR.BYBIT")).quantity("1")
                .price("0.99500").triggerPrice("1.00000").triggerType(TriggerType.LAST_PRICE)
                .build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(event(order).ts(7).triggered());

        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(order.isTriggered()).isTrue();
        assertThat(((StopLimitOrder) order).tsTriggered()).isEqualTo(7L);
    }

    @Test
    void submittedSetsAccountAndTimestamp() {
        MutableOrder order = market().build();
        Consumer<MutableOrder> submit =
                o -> o.apply(event(o).account("SIM-009").ts(42).submitted());
        submit.accept(order);
        assertThat(order.accountId()).isEqualTo(new AccountId("SIM-009"));
        assertThat(order.tsSubmitted()).isEqualTo(42L);
        assertThat(order.isInflight()).isTrue();
    }
}
