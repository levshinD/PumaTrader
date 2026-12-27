// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/*.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import static io.pumatrader.model.events.order.OrderEventStubs.ACCOUNT_ID;
import static io.pumatrader.model.events.order.OrderEventStubs.CLIENT_ORDER_ID;
import static io.pumatrader.model.events.order.OrderEventStubs.INSTRUMENT_ID;
import static io.pumatrader.model.events.order.OrderEventStubs.STRATEGY_ID;
import static io.pumatrader.model.events.order.OrderEventStubs.TRADER_ID;
import static io.pumatrader.model.events.order.OrderEventStubs.UUID;
import static io.pumatrader.model.events.order.OrderEventStubs.VENUE_ORDER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.types.Money;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class OrderEventsTest {

    // Display tests, from each upstream event file's tests.

    @Test
    void orderInitializedDisplay() {
        assertThat(OrderEventStubs.orderInitializedBuyLimit()).hasToString(
                "OrderInitialized(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, side=BUY, type=LIMIT,"
                        + " quantity=0.561, time_in_force=DAY, post_only=true, reduce_only=true,"
                        + " quote_quantity=false, price=22000, emulation_trigger=BID_ASK,"
                        + " trigger_instrument_id=BTCUSDT.COINBASE, contingency_type=OTO,"
                        + " order_list_id=1, linked_order_ids=[O-2020872378424],"
                        + " parent_order_id=None, exec_algorithm_id=None,"
                        + " exec_algorithm_params=None, exec_spawn_id=None, tags=None)");
    }

    @Test
    void orderDeniedDisplay() {
        assertThat(OrderEventStubs.orderDeniedMaxSubmittedRate()).hasToString(
                "OrderDenied(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1,"
                        + " reason='RATE_LIMIT_EXCEEDED')");
    }

    @Test
    void orderEmulatedDisplay() {
        assertThat(OrderEventStubs.orderEmulated()).hasToString(
                "OrderEmulated(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1)");
    }

    @Test
    void orderReleasedDisplay() {
        assertThat(OrderEventStubs.orderReleased()).hasToString(
                "OrderReleased(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, released_price=22_000)");
    }

    @Test
    void orderSubmittedDisplay() {
        assertThat(OrderEventStubs.orderSubmitted()).hasToString(
                "OrderSubmitted(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, account_id=SIM-001,"
                        + " ts_event=0)");
    }

    @Test
    void orderAcceptedDisplay() {
        assertThat(OrderEventStubs.orderAccepted()).hasToString(
                "OrderAccepted(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, ts_event=0)");
    }

    @Test
    void orderRejectedDisplay() {
        assertThat(OrderEventStubs.orderRejectedInsufficientMargin()).hasToString(
                "OrderRejected(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, account_id=SIM-001,"
                        + " reason='INSUFFICIENT_MARGIN', due_post_only=false, ts_event=0)");
    }

    @Test
    void orderExpiredDisplay() {
        assertThat(OrderEventStubs.orderExpired()).hasToString(
                "OrderExpired(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, ts_event=0)");
    }

    @Test
    void orderTriggeredDisplay() {
        assertThat(OrderEventStubs.orderTriggered()).hasToString(
                "OrderTriggered(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, ts_event=0)");
    }

    @Test
    void orderPendingUpdateDisplay() {
        assertThat(OrderEventStubs.orderPendingUpdate()).hasToString(
                "OrderPendingUpdate(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, ts_event=0)");
    }

    @Test
    void orderPendingCancelDisplay() {
        assertThat(OrderEventStubs.orderPendingCancel()).hasToString(
                "OrderPendingCancel(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, ts_event=0)");
    }

    @Test
    void orderModifyRejectedDisplay() {
        assertThat(OrderEventStubs.orderModifyRejected()).hasToString(
                "OrderModifyRejected(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, reason='ORDER_DOES_NOT_EXIST', ts_event=0)");
    }

    @Test
    void orderCancelRejectedDisplay() {
        assertThat(OrderEventStubs.orderCancelRejected()).hasToString(
                "OrderCancelRejected(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, reason='ORDER_DOES_NOT_EXIST', ts_event=0)");
    }

    @Test
    void orderUpdatedDisplay() {
        assertThat(OrderEventStubs.orderUpdated()).hasToString(
                "OrderUpdated(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=001,"
                        + " account_id=SIM-001, quantity=100, price=22_000, trigger_price=None,"
                        + " protection_price=None, ts_event=0)");
    }

    static Stream<Arguments> filledCommissions() {
        return Stream.of(
                Arguments.of(Money.parse("12.2 USDT"), "12.20000000 USDT"),
                Arguments.of(Money.parse("0 USDT"), "0.00000000 USDT"),
                Arguments.of(null, "None"));
    }

    @ParameterizedTest
    @MethodSource("filledCommissions")
    void orderFilledDisplay(@Nullable Money commission, String expected) {
        OrderFilled fill = OrderEventStubs.orderFilled();
        OrderFilled event = withCommission(fill, commission);

        assertThat(event).hasToString(
                "OrderFilled(instrument_id=BTCUSDT.COINBASE,"
                        + " client_order_id=O-19700101-000000-001-001-1, venue_order_id=123456,"
                        + " account_id=SIM-001, trade_id=1, position_id=None, order_side=BUY,"
                        + " order_type=LIMIT, last_qty=0.561, last_px=22_000 USDT, commission="
                        + expected + ", liquidity_side=TAKER, ts_event=0)");
    }

    /** {@code OrderEventAny::venue_order_id}: events with a venue order ID return it, the rest null. */
    @Test
    void venueOrderIdThroughTheEventInterface() {
        assertThat(((OrderEvent) OrderEventStubs.orderFilled()).venueOrderId())
                .isEqualTo(OrderEventStubs.orderFilled().venueOrderId());
        List<OrderEvent> withId = List.of(OrderEventStubs.orderFilled(),
                OrderEventStubs.orderAccepted(), OrderEventStubs.orderUpdated(),
                OrderEventStubs.orderPendingCancel(), OrderEventStubs.orderCancelRejected(),
                OrderEventStubs.orderExpired(), OrderEventStubs.orderTriggered());
        for (OrderEvent event : withId) {
            assertThat(event.venueOrderId()).as(event.typeName()).isNotNull();
        }
        List<OrderEvent> withoutId = List.of(OrderEventStubs.orderInitializedBuyLimit(),
                OrderEventStubs.orderSubmitted(), OrderEventStubs.orderDeniedMaxSubmittedRate(),
                OrderEventStubs.orderRejectedInsufficientMargin(), OrderEventStubs.orderEmulated(),
                OrderEventStubs.orderReleased());
        for (OrderEvent event : withoutId) {
            assertThat(event.venueOrderId()).as(event.typeName()).isNull();
        }
    }

    @Test
    void orderFilledWithoutPositionIdDisplay() {
        String display = OrderEventStubs.orderFilled().toString();

        assertThat(display).contains("position_id=None").doesNotContain("position_id=P-001");
        assertThat(OrderEventStubs.filled().positionId(new PositionId("P-001")).build().toString())
                .contains("position_id=P-001");
    }

    @Test
    void orderFilledIsBuy() {
        OrderFilled fill = OrderEventStubs.orderFilled();

        assertThat(fill.isBuy()).isTrue();
        assertThat(fill.isSell()).isFalse();
    }

    @Test
    void orderFilledIsSell() {
        OrderFilled fill = OrderEventStubs.filled().orderSide(OrderSide.SELL).build();

        assertThat(fill.isSell()).isTrue();
        assertThat(fill.isBuy()).isFalse();
    }

    // From rejected.rs.

    @Test
    void orderRejectedDifferentReasons() {
        OrderRejected insufficientMargin = rejected("INSUFFICIENT_MARGIN", false);
        OrderRejected invalidPrice = rejected("INVALID_PRICE", false);
        OrderRejected marketClosed = rejected("MARKET_CLOSED", false);

        assertThat(insufficientMargin).isNotEqualTo(invalidPrice);
        assertThat(invalidPrice).isNotEqualTo(marketClosed);
        assertThat(insufficientMargin.reason()).isEqualTo("INSUFFICIENT_MARGIN");
        assertThat(invalidPrice.reason()).isEqualTo("INVALID_PRICE");
        assertThat(marketClosed.reason()).isEqualTo("MARKET_CLOSED");
    }

    @Test
    void orderRejectedWithDuePostOnly() {
        OrderRejected event = rejected("POST_ONLY_WOULD_EXECUTE", true);

        assertThat(event.duePostOnly()).isTrue();
        assertThat(event.reason()).isEqualTo("POST_ONLY_WOULD_EXECUTE");
    }

    // From modify_denied.rs and cancel_denied.rs: denials never come from reconciliation.

    @Test
    void deniedCommandsAreNotReconciliation() {
        OrderEvent modifyDenied = new OrderModifyDenied(TRADER_ID, STRATEGY_ID, INSTRUMENT_ID,
                CLIENT_ORDER_ID, "COMMAND_NOT_SENT", UUID, 123, 456, VENUE_ORDER_ID, ACCOUNT_ID,
                null);
        OrderEvent cancelDenied = new OrderCancelDenied(TRADER_ID, STRATEGY_ID, INSTRUMENT_ID,
                CLIENT_ORDER_ID, "COMMAND_NOT_SENT", UUID, 123, 456, null, null, UUID);

        assertThat(modifyDenied.reconciliation()).isFalse();
        assertThat(cancelDenied.reconciliation()).isFalse();
        assertThat(cancelDenied.causationId()).isEqualTo(UUID);
    }

    // From initialized.rs.

    @Test
    void orderInitializedExposesTagsAndExecAlgorithmParams() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("speed", "fast");
        List<String> tags = List.of("tag-1", "tag-2");

        OrderInitialized event = OrderEventStubs.initialized()
                .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execSpawnId(CLIENT_ORDER_ID)
                .execAlgorithmParams(params)
                .tags(tags)
                .build();

        assertThat(event.execAlgorithmParams()).isEqualTo(params);
        assertThat(event.tags()).isEqualTo(tags);
    }

    @Test
    void orderInitializedRequiresLinkedOrderIdsForContingentOrders() {
        String message = "`linked_order_ids` is required for contingent orders";

        assertThatThrownBy(() -> OrderEventStubs.initialized()
                        .contingencyType(ContingencyType.OCO)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
        assertThatThrownBy(() -> OrderEventStubs.initialized()
                        .contingencyType(ContingencyType.OCO)
                        .linkedOrderIds(List.of())
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
        assertThat(OrderEventStubs.initialized()
                        .contingencyType(ContingencyType.OCO)
                        .linkedOrderIds(List.of(new ClientOrderId("O-2")))
                        .build()
                        .linkedOrderIds())
                .containsExactly(new ClientOrderId("O-2"));
    }

    @Test
    void orderInitializedRequiresSpawnIdWithExecAlgorithm() {
        assertThatThrownBy(() -> OrderEventStubs.initialized()
                        .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`exec_spawn_id` is required when `exec_algorithm_id` is set");
        assertThat(OrderEventStubs.initialized().execSpawnId(CLIENT_ORDER_ID).build()
                        .execSpawnId())
                .isEqualTo(CLIENT_ORDER_ID);
    }

    @Test
    void listsAndMapsAreCopiedUnmodifiableAndKeepInsertionOrder() {
        List<ClientOrderId> linked = new ArrayList<>(List.of(new ClientOrderId("O-2")));
        Map<String, String> params = new LinkedHashMap<>();
        params.put("z", "1");
        params.put("a", "2");
        List<String> tags = new ArrayList<>(List.of("t"));

        OrderInitialized event = OrderEventStubs.initialized()
                .contingencyType(ContingencyType.OTO)
                .linkedOrderIds(linked)
                .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execSpawnId(CLIENT_ORDER_ID)
                .execAlgorithmParams(params)
                .tags(tags)
                .build();
        linked.add(new ClientOrderId("O-3"));
        params.put("m", "3");
        tags.add("u");

        assertThat(event.linkedOrderIds()).containsExactly(new ClientOrderId("O-2"));
        assertThat(event.execAlgorithmParams()).containsExactly(
                Map.entry("z", "1"), Map.entry("a", "2"));
        assertThat(event.tags()).containsExactly("t");
        assertThatThrownBy(() -> nonNull(event.tags()).add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> nonNull(event.execAlgorithmParams()).put("x", "y"))
                .isInstanceOf(UnsupportedOperationException.class);

        Map<String, String> info = new LinkedHashMap<>();
        info.put("liquidation", "true");
        info.put("maker_order_id", "ABC-123");
        OrderFilled fill = OrderEventStubs.filled().info(info).build();
        info.clear();

        assertThat(fill.info()).containsExactly(
                Map.entry("liquidation", "true"), Map.entry("maker_order_id", "ABC-123"));
        assertThatThrownBy(() -> nonNull(fill.info()).clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void nullListsAndMapsStayNull() {
        OrderInitialized event = OrderEventStubs.initialized().build();

        assertThat(event.linkedOrderIds()).isNull();
        assertThat(event.execAlgorithmParams()).isNull();
        assertThat(event.tags()).isNull();
        assertThat(OrderEventStubs.filled().build().info()).isNull();
    }

    // From mod.rs: test_type_name_matches_variant, and the event kinds.

    @Test
    void typeNameAndKindMatchTheEvent() {
        for (OrderEvent event : oneOfEach()) {
            assertThat(event.typeName()).isEqualTo(event.getClass().getSimpleName());
            assertThat(event.toString()).startsWith(event.typeName() + "(");
            assertThat(event.toDebugString()).startsWith(event.typeName() + "(");
            String expectedKind = event.typeName()
                    .substring("Order".length())
                    .replaceAll("([a-z])([A-Z])", "$1_$2")
                    .toUpperCase(Locale.ROOT);
            assertThat(event.kind().name()).isEqualTo(expectedKind);
        }
        assertThat(oneOfEach()).extracting(OrderEvent::kind).doesNotHaveDuplicates()
                .doesNotContain(OrderEventType.PARTIALLY_FILLED);
        assertThat(oneOfEach()).hasSize(OrderEventType.values().length - 1);
    }

    /**
     * Replaces upstream's {@code optional_fields_present} test: every record has upstream's
     * fields, in upstream's order, so the Java events keep upstream's shape.
     */
    @Test
    void recordsHaveUpstreamFieldsInUpstreamOrder() {
        Map<Class<?>, String> expected = new LinkedHashMap<>();
        String ids = "traderId strategyId instrumentId clientOrderId ";
        String tail = "eventId tsEvent tsInit ";
        expected.put(OrderInitialized.class, ids
                + "orderSide orderType quantity timeInForce postOnly reduceOnly quoteQuantity"
                + " reconciliation " + tail + "price activationPrice triggerPrice triggerType"
                + " limitOffset trailingOffset trailingOffsetType expireTime displayQty"
                + " emulationTrigger triggerInstrumentId contingencyType orderListId"
                + " linkedOrderIds parentOrderId execAlgorithmId execAlgorithmParams execSpawnId"
                + " tags causationId");
        expected.put(OrderDenied.class, ids + "reason " + tail + "causationId");
        expected.put(OrderEmulated.class, ids + tail + "causationId");
        expected.put(OrderReleased.class, ids + "releasedPrice " + tail + "causationId");
        expected.put(OrderSubmitted.class, ids + "accountId " + tail + "causationId");
        expected.put(OrderAccepted.class,
                ids + "venueOrderId accountId " + tail + "reconciliation causationId");
        expected.put(OrderRejected.class,
                ids + "accountId reason " + tail + "reconciliation duePostOnly causationId");
        expected.put(OrderCanceled.class,
                ids + tail + "reconciliation venueOrderId accountId reason causationId");
        expected.put(OrderExpired.class,
                ids + tail + "reconciliation venueOrderId accountId causationId");
        expected.put(OrderTriggered.class,
                ids + tail + "reconciliation venueOrderId accountId causationId");
        expected.put(OrderPendingUpdate.class, ids + "accountId " + tail
                + "reconciliation venueOrderId causationId quantity");
        expected.put(OrderPendingCancel.class,
                ids + "accountId " + tail + "reconciliation venueOrderId causationId");
        expected.put(OrderModifyDenied.class,
                ids + "reason " + tail + "venueOrderId accountId causationId");
        expected.put(OrderModifyRejected.class,
                ids + "reason " + tail + "reconciliation venueOrderId accountId causationId");
        expected.put(OrderCancelDenied.class,
                ids + "reason " + tail + "venueOrderId accountId causationId");
        expected.put(OrderCancelRejected.class,
                ids + "reason " + tail + "reconciliation venueOrderId accountId causationId");
        expected.put(OrderUpdated.class, ids + "venueOrderId accountId quantity price"
                + " triggerPrice protectionPrice isQuoteQuantity " + tail
                + "reconciliation causationId");
        expected.put(OrderFilled.class, ids + "venueOrderId accountId tradeId orderSide"
                + " orderType lastQty lastPx currency liquiditySide " + tail
                + "reconciliation positionId commission info causationId");
        expected.put(OrderFillVoided.class, ids + "venueOrderId accountId correctionId tradeId"
                + " voidedQty commissionVoided orderSide orderType lastPx currency"
                + " liquiditySide positionId reason info " + tail
                + "reconciliation isReopened causationId");

        assertThat(expected.keySet()).containsExactlyInAnyOrder(
                OrderEvent.class.getPermittedSubclasses());
        for (Map.Entry<Class<?>, String> entry : expected.entrySet()) {
            List<String> names = Arrays.stream(entry.getKey().getRecordComponents())
                    .map(RecordComponent::getName)
                    .toList();
            assertThat(names).as(entry.getKey().getSimpleName())
                    .containsExactly(entry.getValue().split(" "));
        }
    }

    @Test
    void eventsAreEqualByValue() {
        assertThat(OrderEventStubs.orderFilled()).isEqualTo(OrderEventStubs.orderFilled())
                .hasSameHashCodeAs(OrderEventStubs.orderFilled());
        assertThat(OrderEventStubs.orderFilled())
                .isNotEqualTo(OrderEventStubs.filled().build());
        UUID4 other = UUID4.parse("2d89666b-1a1e-4a75-b193-4eb3b454c757");
        assertThat(OrderEventStubs.filled().causationId(other).build())
                .isNotEqualTo(OrderEventStubs.filled().build());
    }

    private static List<OrderEvent> oneOfEach() {
        return List.of(
                OrderEventStubs.orderInitializedBuyLimit(),
                OrderEventStubs.orderDeniedMaxSubmittedRate(),
                OrderEventStubs.orderEmulated(),
                OrderEventStubs.orderReleased(),
                OrderEventStubs.orderSubmitted(),
                OrderEventStubs.orderAccepted(),
                OrderEventStubs.orderRejectedInsufficientMargin(),
                new OrderCanceled(TRADER_ID, STRATEGY_ID, INSTRUMENT_ID, CLIENT_ORDER_ID, UUID,
                        0, 0, false, null, null, null, null),
                OrderEventStubs.orderExpired(),
                OrderEventStubs.orderTriggered(),
                OrderEventStubs.orderPendingUpdate(),
                OrderEventStubs.orderPendingCancel(),
                new OrderModifyDenied(TRADER_ID, STRATEGY_ID, INSTRUMENT_ID, CLIENT_ORDER_ID,
                        "TEST", UUID, 0, 0, null, null, null),
                OrderEventStubs.orderModifyRejected(),
                new OrderCancelDenied(TRADER_ID, STRATEGY_ID, INSTRUMENT_ID, CLIENT_ORDER_ID,
                        "TEST", UUID, 0, 0, null, null, null),
                OrderEventStubs.orderCancelRejected(),
                OrderEventStubs.orderUpdated(),
                OrderEventStubs.orderFilled(),
                OrderEventStringsTest.event("fill-voided.minimal"));
    }

    private static OrderRejected rejected(String reason, boolean duePostOnly) {
        return new OrderRejected(TRADER_ID, new StrategyId("EMA-CROSS"),
                InstrumentId.parse("EURUSD.SIM"), CLIENT_ORDER_ID, ACCOUNT_ID, reason, UUID, 1_000_000_000L, 2_000_000_000L, false,
                duePostOnly, null);
    }

    private static OrderFilled withCommission(OrderFilled f, @Nullable Money commission) {
        return new OrderFilled(f.traderId(), f.strategyId(), f.instrumentId(), f.clientOrderId(),
                f.venueOrderId(), f.accountId(), f.tradeId(), f.orderSide(), f.orderType(),
                f.lastQty(), f.lastPx(), f.currency(), f.liquiditySide(), f.eventId(),
                f.tsEvent(), f.tsInit(), f.reconciliation(), f.positionId(), commission, f.info(),
                f.causationId());
    }

    private static <T> T nonNull(@Nullable T value) {
        assertThat(value).isNotNull();
        return Objects.requireNonNull(value);
    }
}
