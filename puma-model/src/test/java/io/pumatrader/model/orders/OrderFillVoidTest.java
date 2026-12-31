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

import static io.pumatrader.model.orders.OrderLifecycleTest.f;
import static io.pumatrader.model.orders.OrderLifecycleTest.marketWithFills;
import static io.pumatrader.model.orders.OrderLifecycleTest.specFill;
import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.market;
import static io.pumatrader.model.orders.OrderTestKit.matchingVoid;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static io.pumatrader.model.orders.OrderTestKit.specVoid;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static io.pumatrader.model.orders.OrderTestKit.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's fill-void tests from {@code orders/mod.rs}. Upstream's clone and serde
 * restorations become replays through {@code MutableOrder.fromEvents} compared with
 * {@link OrderTestKit#state}; the fill-index padding variants collapse, as the Java index is
 * always kept.
 */
class OrderFillVoidTest {

    static final InstrumentId ETHUSDT = InstrumentId.parse("ETHUSDT-LINEAR.BYBIT");

    static Quantity q(String value) {
        return qty(value);
    }

    static void expectError(MutableOrder order, OrderEvent event, OrderException.Kind kind) {
        assertThatThrownBy(() -> order.apply(event))
                .isInstanceOfSatisfying(OrderException.class,
                        e -> assertThat(e.kind()).isEqualTo(kind));
    }

    // --- fill_totals_through (used by reconciliation) ----------------------------------------

    @Test
    void fillTotalsThroughUsesCorrectedTradesByExecutionTime() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "20", List.of());
        OrderFilled earlier = specFill(order).tradeId("T-1").lastQty("4").lastPx("1.00").ts(10)
                .build();
        OrderFilled later = specFill(order).tradeId("T-2").lastQty("2").lastPx("3.00").ts(20)
                .build();
        OrderFilled repriced = specFill(order).tradeId("T-1").lastQty("4").lastPx("2.00").ts(30)
                .build();
        OrderFillVoided voided = matchingVoid(earlier, "2").build();

        order.apply(later);
        order.apply(earlier);
        order.apply(repriced);
        order.apply(voided);

        assertThat(order.fillTotalsThrough(9))
                .isEqualTo(new Order.FillTotalsThrough(q("0"), null));
        assertThat(order.fillTotalsThrough(10))
                .isEqualTo(new Order.FillTotalsThrough(q("2"), Decimal.parse("2")));
        assertThat(order.fillTotalsThrough(20))
                .isEqualTo(new Order.FillTotalsThrough(q("4"), Decimal.parse("2.5")));
        assertThat(order.fillTotalsThrough(30))
                .isEqualTo(new Order.FillTotalsThrough(order.filledQty(), order.avgPx()));
    }

    record TotalsStep(OrderEvent event, boolean duplicate, int filled, int voided, int leaves,
            @Nullable String average) { }

    @Test
    void fillTotalsSurviveCorrectionsAndReplay() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "20", List.of());
        OrderFilled first = specFill(order).tradeId("T-1").lastQty("4").lastPx("1.00").build();
        OrderFilled second = specFill(order).tradeId("T-2").lastQty("2").lastPx("2.00").build();
        OrderFilled third = specFill(order).tradeId("T-3").lastQty("1").lastPx("-3.00").build();
        OrderFilled fourth = specFill(order).tradeId("T-4").lastQty("2").lastPx("0.15").build();
        OrderFilled restated = specFill(order).tradeId("T-1").lastQty("4").lastPx("1.50").build();

        List<TotalsStep> steps = List.of(
                new TotalsStep(first, false, 4, 0, 16, "1"),
                new TotalsStep(second, false, 6, 0, 14, "1.3333333333333333333333333333"),
                new TotalsStep(first, true, 6, 0, 14, "1.3333333333333333333333333333"),
                new TotalsStep(restated, false, 6, 0, 14, "1.6666666666666666666666666667"),
                new TotalsStep(restated, true, 6, 0, 14, "1.6666666666666666666666666667"),
                new TotalsStep(first, false, 6, 0, 14, "1.3333333333333333333333333333"),
                new TotalsStep(matchingVoid(first, "1").build(), false, 5, 1, 15, "1.4"),
                new TotalsStep(matchingVoid(first, "3").build(), false, 3, 3, 17,
                        "1.6666666666666666666666666667"),
                new TotalsStep(third, false, 4, 3, 16, "0.5"),
                new TotalsStep(matchingVoid(first, "4").build(), false, 3, 4, 17,
                        "0.3333333333333333333333333333"),
                new TotalsStep(first, true, 3, 4, 17, "0.3333333333333333333333333333"),
                new TotalsStep(matchingVoid(second, "2").build(), false, 1, 6, 19, "-3"),
                new TotalsStep(matchingVoid(third, "1").build(), false, 0, 7, 20, null),
                new TotalsStep(fourth, false, 2, 7, 18, "0.15"));

        List<OrderEvent> expectedEvents = new ArrayList<>(order.events());
        OrderBase live = order;
        for (TotalsStep step : steps) {
            OrderBase restored = (OrderBase) MutableOrder.fromEvents(expectedEvents);
            if (step.duplicate()) {
                expectError(live, step.event(), OrderException.Kind.DUPLICATE_FILL);
                expectError(restored, step.event(), OrderException.Kind.DUPLICATE_FILL);
            } else {
                live.apply(step.event());
                restored.apply(step.event());
                expectedEvents.add(step.event());
            }

            assertThat(restored.avgPx()).as("%s", step)
                    .isEqualTo(step.average() == null ? null : Decimal.parse(step.average()));
            assertThat(restored.filledQty()).isEqualTo(q(String.valueOf(step.filled())));
            assertThat(restored.voidedQty()).isEqualTo(q(String.valueOf(step.voided())));
            assertThat(restored.leavesQty()).isEqualTo(q(String.valueOf(step.leaves())));
            assertThat(restored.events()).isEqualTo(expectedEvents);
            assertThat(state(restored)).isEqualTo(state(live));
        }
    }

    @Test
    void restoredUnknownFillVoidAppliesAfterMatchingFill() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "10", List.of());
        OrderFilled first = specFill(order).tradeId("T-RESTORED").lastQty("4").lastPx("1.00")
                .build();
        order.apply(matchingVoid(first, "2").reopened(false).build());
        // Upstream edits the snapshot's status and leaves before restoring it
        order.core.setStatus(OrderStatus.ACCEPTED);
        order.core.setLeavesQty(q("8"));

        order.apply(first);
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1"));
        order.apply(specFill(order).tradeId("T-NEXT").lastQty("2").lastPx("3.00").build());

        assertThat(order.avgPx()).isEqualTo(Decimal.parse("2"));
        assertThat(order.filledQty()).isEqualTo(q("6"));
        assertThat(order.voidedQty()).isEqualTo(q("2"));
        assertThat(order.leavesQty()).isEqualTo(q("2"));
    }

    // --- Average price and slippage ----------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = OrderType.class, names = {"LIMIT", "STOP_LIMIT", "STOP_MARKET"})
    void fillVoidRecomputesSlippage(OrderType type) {
        VenueOrderId venue = new VenueOrderId("V-SLIPPAGE");
        AccountId account = new AccountId("SIM-SLIPPAGE");
        OrderBase order = order(type).instrumentId(ETHUSDT).clientOrderId("O-SLIPPAGE")
                .quantity("10").price("100.00").triggerPrice("100.00")
                .triggerType(TriggerType.LAST_PRICE).build();
        order.apply(event(order).venueOrderId(venue).account(account).accepted());

        OrderFilled unfavorable = specFill(order).venueOrderId(venue.value())
                .account(account.value()).tradeId("T-SLIPPAGE-1").lastQty("5").lastPx("110.00")
                .build();
        OrderFilled reference = specFill(order).venueOrderId(venue.value())
                .account(account.value()).tradeId("T-SLIPPAGE-2").lastQty("5").lastPx("100.00")
                .build();
        order.apply(unfavorable);
        order.apply(reference);
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("105"));
        assertThat(order.slippage()).isEqualTo(Decimal.parse("5"));

        int eventCount = order.eventCount();
        order.apply(matchingVoid(unfavorable, "5").build());
        OrderBase replayed = replay(order);

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("5"));
        assertThat(order.voidedQty()).isEqualTo(q("5"));
        assertThat(order.leavesQty()).isEqualTo(q("5"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("100"));
        assertThat(order.slippage()).isNull();
        assertThat(order.eventCount()).isEqualTo(eventCount + 1);
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    @Test
    void avgPxAfterFillVoidMatchesOrderWithoutVoidedFill() {
        MarketOrder expected = marketWithFills(OrderSide.BUY, "6",
                List.of(f("TRADE-1", "1", "0.05"), f("TRADE-2", "3", "0.15")));
        MarketOrder corrected = marketWithFills(OrderSide.BUY, "6", List.of(
                f("TRADE-1", "1", "0.05"), f("TRADE-2", "3", "0.15"),
                f("TRADE-VOIDED", "2", "0.13")));
        corrected.apply(specVoid(corrected).tradeId("TRADE-VOIDED").voidedQty("2")
                .lastPx("0.13").build());
        OrderBase replayed = replay(corrected);

        // (1 * 0.05) + (3 * 0.15) = 0.50 over 4 filled: 0.125 exactly
        assertThat(expected.avgPx()).isEqualTo(Decimal.parse("0.125"));
        assertThat(corrected.avgPx()).isEqualTo(expected.avgPx());
        assertThat(replayed.avgPx()).isEqualTo(expected.avgPx());
        assertThat(corrected.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(corrected.filledQty()).isEqualTo(q("4"));
        assertThat(corrected.voidedQty()).isEqualTo(q("2"));
        assertThat(corrected.leavesQty()).isEqualTo(q("0"));
        assertThat(state(replayed)).isEqualTo(state(corrected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.000"})
    void fractionalFillCorrectionPreservesQuantityPrecision(String quantity) {
        MarketOrder order = marketWithFills(OrderSide.BUY, quantity,
                List.of(f("TRADE-1", "0.750", "1.00")));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty().asDecimal()).isEqualTo(Decimal.parse("0.750"));
        assertThat(order.leavesQty().asDecimal()).isEqualTo(Decimal.parse("0.250"));

        order.apply(specVoid(order).tradeId("TRADE-1").voidedQty("0.125").lastPx("1.00")
                .build());

        assertThat(order.filledQty().asDecimal()).isEqualTo(Decimal.parse("0.625"));
        assertThat(order.voidedQty().asDecimal()).isEqualTo(Decimal.parse("0.125"));
        assertThat(order.leavesQty().asDecimal()).isEqualTo(Decimal.parse("0.250"));
        assertThat(order.overfillQty().asDecimal()).isEqualTo(Decimal.ZERO);
    }

    @Test
    void avgPxRecomputedFromPartiallyVoidedFill() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "6",
                List.of(f("TRADE-1", "4", "1.00"), f("TRADE-2", "2", "1.14")));
        order.apply(specVoid(order).tradeId("TRADE-1").voidedQty("2").lastPx("1.00").build());

        // Surviving (2 * 1.00) + (2 * 1.14) = 4.28 over 4 filled: 1.07 exactly
        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("4"));
        assertThat(order.voidedQty()).isEqualTo(q("2"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.07"));
    }

    @Test
    void avgPxOverReopenedFillVoidAndReplacementFill() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "6",
                List.of(f("TRADE-1", "4", "1.00")));
        order.apply(specVoid(order).tradeId("TRADE-1").voidedQty("2").lastPx("1.00")
                .reopened(true).build());
        order.apply(specFill(order).tradeId("TRADE-2").lastQty("2").lastPx("1.14").build());
        order.core.setSlippage(px("1.00"));

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("4"));
        assertThat(order.voidedQty()).isEqualTo(q("2"));
        assertThat(order.leavesQty()).isEqualTo(q("2"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.07"));
        assertThat(order.slippage()).isEqualTo(Decimal.parse("0.07"));
    }

    @Test
    void avgPxClearedWhenEveryFillIsVoided() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "6",
                List.of(f("TRADE-1", "4", "1.50")));
        order.apply(specVoid(order).tradeId("TRADE-1").voidedQty("4").lastPx("1.50").build());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.filledQty()).isEqualTo(q("0"));
        assertThat(order.voidedQty()).isEqualTo(q("4"));
        assertThat(order.leavesQty()).isEqualTo(q("2"));
        assertThat(order.avgPx()).isNull();
    }

    // --- Reopening and status ----------------------------------------------------------------

    static MarketOrder acceptedMarket(String quantity) {
        MarketOrder order = (MarketOrder) market().quantity(quantity).build();
        order.apply(event(order).accepted());
        return order;
    }

    @Test
    void fillVoidReopensOnlyWhenExplicitlyMarked() {
        MarketOrder terminal = acceptedMarket("100000");
        MarketOrder order = acceptedMarket("100000");
        for (MarketOrder o : List.of(terminal, order)) {
            o.apply(specFill(o).tradeId("TRADE-VOID").lastQty("100000").commission("1.00 USD")
                    .build());
        }
        var voided = specVoid(order).tradeId("TRADE-VOID").voidedQty("40000")
                .commission("0.40 USD");
        OrderFilled laterFill = specFill(order).tradeId("TRADE-AFTER-REOPEN").lastQty("40000")
                .build();

        terminal.apply(voided.build());
        expectError(terminal, laterFill, OrderException.Kind.INVALID_STATE_TRANSITION);

        order.apply(voided.reopened(true).build());
        OrderStatus statusAfterCorrection = order.status();
        order.apply(laterFill);

        assertThat(terminal.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(statusAfterCorrection).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(q("100000"));
        assertThat(order.voidedQty()).isEqualTo(q("40000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("0.60 USD"));
    }

    @Test
    void fillVoidPreservesExistingWorkingRemainder() {
        MarketOrder order = acceptedMarket("100000");
        OrderFilled filled = specFill(order).tradeId("TRADE-VOID").lastQty("40000").build();
        order.apply(filled);

        order.apply(specVoid(order).tradeId("TRADE-VOID").voidedQty(filled.lastQty()).build());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.filledQty()).isEqualTo(q("0"));
        assertThat(order.voidedQty()).isEqualTo(q("40000"));
        assertThat(order.leavesQty()).isEqualTo(q("60000"));
        assertThat(order.isOpen()).isTrue();

        order.apply(specFill(order).tradeId("TRADE-REMAINDER").lastQty("60000").build());

        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("60000"));
        assertThat(order.voidedQty()).isEqualTo(q("40000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.isClosed()).isTrue();
    }

    @Test
    void canceledOrderWithVoidedQtyBecomesVoidedWhenLateFillExhaustsLeaves() {
        MarketOrder order = (MarketOrder) market().quantity("100000").build();
        order.apply(event(order).ts(1_000).accepted());
        order.apply(specFill(order).tradeId("TRADE-VOID").lastQty("60000").ts(2_000).build());
        order.apply(specVoid(order).tradeId("TRADE-VOID").voidedQty("20000").ts(3_000)
                .reopened(false).build());
        order.apply(event(order).ts(4_000).canceled());

        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(order.filledQty()).isEqualTo(q("40000"));
        assertThat(order.voidedQty()).isEqualTo(q("20000"));
        assertThat(order.leavesQty()).isEqualTo(q("40000"));
        assertThat(order.tsClosed()).isEqualTo(4_000L);
        assertThat(order.lastTradeId()).isEqualTo(new TradeId("TRADE-VOID"));
        assertThat(order.isClosed()).isTrue();
        assertThat(order.isOpen()).isFalse();

        order.apply(specFill(order).tradeId("TRADE-LATE").lastQty("40000").ts(5_000).build());

        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("80000"));
        assertThat(order.voidedQty()).isEqualTo(q("20000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.overfillQty()).isEqualTo(q("0"));
        assertThat(order.tsClosed()).isEqualTo(5_000L);
        assertThat(order.lastTradeId()).isEqualTo(new TradeId("TRADE-LATE"));
        assertThat(order.tradeIds())
                .containsExactly(new TradeId("TRADE-VOID"), new TradeId("TRADE-LATE"));
        assertThat(order.isClosed()).isTrue();
    }

    @Test
    void reopenedFillVoidRequiresExistingFill() {
        MarketOrder order = acceptedMarket("100000");
        var earlyVoid = specVoid(order).tradeId("TRADE-OUT-OF-ORDER").voidedQty("10000")
                .reopened(true).build();

        expectError(order, earlyVoid, OrderException.Kind.INVALID_ORDER_EVENT);
        order.apply(specFill(order).tradeId("TRADE-OUT-OF-ORDER").lastQty("40000").build());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("40000"));
        assertThat(order.voidedQty()).isEqualTo(q("0"));
        assertThat(order.leavesQty()).isEqualTo(q("60000"));
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"ACCEPTED", "CANCELED", "EXPIRED"})
    void terminalFillVoidRejectsLaterOrderEvents(OrderStatus statusBeforeVoid) {
        MarketOrder order = acceptedMarket("100000");
        switch (statusBeforeVoid) {
            case ACCEPTED -> { }
            case CANCELED -> order.apply(event(order).canceled());
            case EXPIRED -> order.apply(event(order).expired());
            default -> throw new IllegalArgumentException(statusBeforeVoid.name());
        }

        order.apply(specVoid(order).tradeId("TRADE-TERMINAL-VOID").voidedQty("40000")
                .commission("0 USD").build());

        expectError(order, event(order).quantity("120000").updated(),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        expectError(order, event(order).canceled(), OrderException.Kind.INVALID_STATE_TRANSITION);
        expectError(order, specFill(order).tradeId("TRADE-TERMINAL-VOID").lastQty("40000")
                .build(), OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("0"));
        assertThat(order.voidedQty()).isEqualTo(q("40000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
    }

    @ParameterizedTest
    @CsvSource(value = {"100001,", "100000, 1 USD"})
    void terminalFillVoidRejectsInvalidEconomicValues(String voidedQty,
            @Nullable String commission) {
        MarketOrder order = acceptedMarket("100000");
        var invalid = specVoid(order).tradeId("TRADE-TERMINAL-VOID").voidedQty(voidedQty)
                .commission(commission).build();

        assertThatThrownBy(() -> order.apply(invalid))
                .isInstanceOfSatisfying(OrderException.class,
                        e -> assertThat(e.kind()).isEqualTo(OrderException.Kind.OVER_VOID))
                .hasMessage("Fill void quantity exceeds the original fill for trade_id "
                        + "TRADE-TERMINAL-VOID");
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.voidedQty()).isEqualTo(q("0"));
    }

    @Test
    void terminalFillVoidAcceptsCurrentVenueOrderIdAfterFillBeforeAccept() {
        MarketOrder order = (MarketOrder) market().quantity("100000").build();
        order.apply(event(order).submitted());
        OrderFilled filled = specFill(order).tradeId("TRADE-APPLIED").lastQty("40000").build();
        order.apply(filled);

        order.apply(specVoid(order).venueOrderId(filled.venueOrderId())
                .accountId(filled.accountId()).tradeId("TRADE-TERMINAL-VOID")
                .voidedQty("10000").build());

        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("40000"));
        assertThat(order.voidedQty()).isEqualTo(q("10000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
    }

    @Test
    void terminalFillVoidRequiresMatchingOrderIdentity() {
        MarketOrder order = acceptedMarket("100000");
        var mismatched = specVoid(order).instrumentId(InstrumentId.parse("OTHER.SIM"))
                .tradeId("TRADE-TERMINAL-VOID").voidedQty("100000").build();

        expectError(order, mismatched, OrderException.Kind.INVALID_ORDER_EVENT);
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.voidedQty()).isEqualTo(q("0"));
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"CANCELED", "EXPIRED"})
    void fillVoidDoesNotReopenCanceledOrExpiredOrder(OrderStatus terminalStatus) {
        MarketOrder order = acceptedMarket("100000");
        order.apply(specFill(order).tradeId("TRADE-TERMINAL-VOID").lastQty("60000").build());
        order.apply(terminalStatus == OrderStatus.CANCELED
                ? event(order).canceled() : event(order).expired());

        order.apply(specVoid(order).tradeId("TRADE-TERMINAL-VOID").voidedQty("20000")
                .reopened(true).build());

        assertThat(order.status()).isEqualTo(terminalStatus);
        assertThat(order.filledQty()).isEqualTo(q("40000"));
        assertThat(order.voidedQty()).isEqualTo(q("20000"));
        assertThat(order.isClosed()).isTrue();
        assertThat(order.tsClosed()).isNotNull();
    }

    @Test
    void unknownFillVoidDoesNotReverseSurvivingFill() {
        MarketOrder order = acceptedMarket("100000");
        order.apply(specFill(order).tradeId("TRADE-APPLIED").lastQty("60000").build());

        order.apply(specVoid(order).tradeId("TRADE-NEVER-APPLIED").voidedQty("40000").build());
        order.apply(specVoid(order).tradeId("TRADE-APPLIED").voidedQty("10000").reopened(true)
                .build());

        expectError(order, specFill(order).tradeId("TRADE-LATE").lastQty("10000").build(),
                OrderException.Kind.INVALID_STATE_TRANSITION);
        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.filledQty()).isEqualTo(q("50000"));
        assertThat(order.voidedQty()).isEqualTo(q("50000"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.isClosed()).isTrue();
    }

    // --- Validation --------------------------------------------------------------------------

    @Test
    void fillVoidRejectsDuplicateStaleAndOverVoid() {
        MarketOrder order = acceptedMarket("100000");
        order.apply(specFill(order).tradeId("TRADE-VOID").lastQty("100000").build());
        order.apply(specVoid(order).tradeId("TRADE-VOID").voidedQty("40000").build());

        assertThatThrownBy(() -> order.apply(
                specVoid(order).tradeId("TRADE-VOID").voidedQty("40000").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.DUPLICATE_FILL_VOID))
                .hasMessage("Duplicate fill void: trade_id TRADE-VOID already has this "
                        + "cumulative correction");
        assertThatThrownBy(() -> order.apply(
                specVoid(order).tradeId("TRADE-VOID").voidedQty("30000").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.STALE_FILL_VOID))
                .hasMessage("Fill void for trade_id TRADE-VOID is older than the applied "
                        + "correction");
        assertThatThrownBy(() -> order.apply(
                specVoid(order).tradeId("TRADE-VOID").voidedQty("100001").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.OVER_VOID));
        assertThat(order.filledQty()).isEqualTo(q("60000"));
        assertThat(order.voidedQty()).isEqualTo(q("40000"));
    }

    /** Upstream's {@code filled_market_order_for_void}. */
    static OrderFilled fillForVoid(MarketOrder order) {
        return specFill(order).venueOrderId("V-FILL-VOID").account("SIM-FILL-VOID")
                .tradeId("T-FILL-VOID").lastQty("100").lastPx("1.25").positionId("P-FILL-VOID")
                .commission("1.00 USD").build();
    }

    static MarketOrder filledMarketOrderForVoid() {
        MarketOrder order = (MarketOrder) market().quantity("100").build();
        order.apply(event(order).venueOrderId("V-FILL-VOID").account("SIM-FILL-VOID")
                .accepted());
        order.apply(fillForVoid(order));
        return order;
    }

    static void assertFillVoidRejectedWithoutMutation(MarketOrder order,
            OrderTestKit.State before) {
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(q("100"));
        assertThat(order.voidedQty()).isEqualTo(q("0"));
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.25"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("1.00 USD"));
        assertThat(state(order)).isEqualTo(before);
    }

    enum IdentityField {
        VENUE_ORDER_ID, ACCOUNT_ID, ORDER_SIDE, ORDER_TYPE, LAST_PX, CURRENCY, LIQUIDITY_SIDE,
        POSITION_ID
    }

    @ParameterizedTest
    @EnumSource(IdentityField.class)
    void fillVoidRejectsKnownFillIdentityMismatch(IdentityField field) {
        MarketOrder order = filledMarketOrderForVoid();
        OrderFilled fill = fillForVoid(order);
        var before = state(order);
        var correction = matchingVoid(fill, "40").commission("0.40 USD");
        switch (field) {
            case VENUE_ORDER_ID -> correction.venueOrderId(new VenueOrderId("V-OTHER"));
            case ACCOUNT_ID -> correction.accountId(new AccountId("SIM-OTHER"));
            case ORDER_SIDE -> correction.side(OrderSide.SELL);
            case ORDER_TYPE -> correction.orderType(OrderType.LIMIT);
            case LAST_PX -> correction.lastPx("1.50");
            case CURRENCY -> correction.currency(Currency.EUR);
            case LIQUIDITY_SIDE -> correction.liquiditySide(LiquiditySide.MAKER);
            case POSITION_ID -> correction.positionId(new PositionId("P-OTHER"));
        }

        expectError(order, correction.build(), OrderException.Kind.INVALID_ORDER_EVENT);
        assertFillVoidRejectedWithoutMutation(order, before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.40 EUR", "-0.40 USD", "1.01 USD"})
    void fillVoidRejectsInvalidCommissionWithoutMutation(String commission) {
        MarketOrder order = filledMarketOrderForVoid();
        OrderFilled fill = fillForVoid(order);
        var before = state(order);

        assertThatThrownBy(() -> order.apply(
                matchingVoid(fill, "40").commission(commission).build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_FILL_VOID_COMMISSION))
                .hasMessage("Fill void commission is missing or conflicts with trade_id "
                        + "T-FILL-VOID");
        assertFillVoidRejectedWithoutMutation(order, before);
    }

    @Test
    void fillVoidRejectsZeroQuantityWithoutMutation() {
        MarketOrder order = filledMarketOrderForVoid();
        OrderFilled fill = fillForVoid(order);
        var before = state(order);

        expectError(order, matchingVoid(fill, "0").commission("0.00 USD").build(),
                OrderException.Kind.OVER_VOID);
        assertFillVoidRejectedWithoutMutation(order, before);
    }

    @Test
    void fillVoidUsesLatestCumulativeCorrection() {
        MarketOrder order = filledMarketOrderForVoid();
        OrderFilled fill = fillForVoid(order);
        order.apply(matchingVoid(fill, "40").commission("0.40 USD").build());
        int eventCount = order.eventCount();

        expectError(order, matchingVoid(fill, "50").commission("0.30 USD").build(),
                OrderException.Kind.INVALID_FILL_VOID_COMMISSION);
        assertThat(order.eventCount()).isEqualTo(eventCount);
        assertThat(order.filledQty()).isEqualTo(q("60"));
        assertThat(order.voidedQty()).isEqualTo(q("40"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("0.60 USD"));

        order.apply(matchingVoid(fill, "60").commission("0.60 USD").build());
        OrderBase replayed = replay(order);

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("40"));
        assertThat(order.voidedQty()).isEqualTo(q("60"));
        assertThat(order.leavesQty()).isEqualTo(q("60"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.25"));
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("0.40 USD"));
        assertThat(order.tradeIds()).containsExactly(fill.tradeId());
        assertThat(order.lastTradeId()).isEqualTo(fill.tradeId());
        assertThat(order.eventCount()).isEqualTo(eventCount + 1);
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    @Test
    void matchingLiquiditySideFollowsFillStateChanges() {
        MarketOrder filled = filledMarketOrderForVoid();
        OrderFilled fill = fillForVoid(filled);
        List<OrderEvent> history = filled.events().subList(0, filled.eventCount() - 1);
        OrderBase order = (OrderBase) MutableOrder.fromEvents(history);
        order.setMatchingLiquiditySide(LiquiditySide.MAKER);

        order.apply(fill);
        assertThat(order.matchingLiquiditySide()).isEqualTo(LiquiditySide.TAKER);

        order.setMatchingLiquiditySide(LiquiditySide.MAKER);
        expectError(order, fill, OrderException.Kind.DUPLICATE_FILL);
        assertThat(order.matchingLiquiditySide()).isEqualTo(LiquiditySide.MAKER);

        order.apply(specFill(order).venueOrderId("V-FILL-VOID").account("SIM-FILL-VOID")
                .tradeId("T-FILL-VOID").lastQty("100").lastPx("1.50").positionId("P-FILL-VOID")
                .commission("1.00 USD").build());
        assertThat(order.matchingLiquiditySide()).isEqualTo(LiquiditySide.MAKER);
        assertThat(order.liquiditySide()).isEqualTo(LiquiditySide.TAKER);

        order.apply(matchingVoid(fill, "100").commission(fill.commission()).build());

        assertThat(order.matchingLiquiditySide()).isEqualTo(LiquiditySide.NO_LIQUIDITY_SIDE);
        assertThat(order.liquiditySide()).isEqualTo(LiquiditySide.NO_LIQUIDITY_SIDE);
    }

    @Test
    void sameTradeIdNewPriceRestatesAverageAndVoidMatchesOriginalPrice() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "2", List.of(f("TRADE-1", "2", "12")));
        OrderFilled restatement = specFill(order).tradeId("TRADE-1").lastQty("2")
                .lastPx("9.47").eventId(uuid(1)).build();
        order.apply(restatement);
        expectError(order, restatement, OrderException.Kind.DUPLICATE_FILL);
        OrderBase replayed = replay(order);

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        order.apply(specFill(order).tradeId("TRADE-1").lastQty("2").lastPx("12")
                .eventId(uuid(2)).build());
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("12"));
        assertThat(replayed.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(replayed.filledQty()).isEqualTo(q("2"));
        assertThat(replayed.avgPx()).isEqualTo(Decimal.parse("9.47"));

        // The void names the price of the trade's first fill, not the restated one
        order.apply(specVoid(order).tradeId("TRADE-1").voidedQty("2").lastPx("12").build());

        MarketOrder mismatched = marketWithFills(OrderSide.BUY, "2",
                List.of(f("TRADE-1", "2", "12")));
        mismatched.apply(specFill(mismatched).tradeId("TRADE-1").lastQty("2").lastPx("9.47")
                .eventId(uuid(3)).build());
        expectError(mismatched, specVoid(mismatched).tradeId("TRADE-1").voidedQty("2")
                .lastPx("9.47").build(), OrderException.Kind.INVALID_ORDER_EVENT);
    }

    @Test
    void fillCommissionBoundsSurviveCorrectionsAndReplay() {
        Currency aud = Currency.fromCode("AUD");
        Money unit = Money.parse("1 USD");
        Money max = Money.fromRaw(Money.RAW_MAX, Currency.USD);
        Money otherMax = Money.fromRaw(Money.RAW_MAX, aud);
        MarketOrder order = acceptedMarket("6");
        OrderFilled first = specFill(order).tradeId("TRADE-1").lastQty("2")
                .commission(max.subtract(unit)).build();
        order.apply(first);
        order.apply(specFill(order).tradeId("TRADE-2").lastQty("1").commission(unit).build());
        order.apply(specFill(order).tradeId("TRADE-3").lastQty("1").commission(otherMax).build());
        order.apply(matchingVoid(first, "1").commission(unit).build());
        assertThat(order.commission(Currency.USD)).isEqualTo(max.subtract(unit));
        order.apply(specFill(order).tradeId("TRADE-4").lastQty("1").commission(unit).build());
        OrderBase replayed = replay(order);
        var before = state(order);

        expectError(order, specFill(order).tradeId("TRADE-5").lastQty("1").commission(unit)
                .build(), OrderException.Kind.INVARIANT);

        assertThat(state(order)).isEqualTo(before);
        assertThat(order.commission(Currency.USD)).isEqualTo(max);
        assertThat(order.commission(aud)).isEqualTo(otherMax);
        assertThat(order.filledQty()).isEqualTo(q("4"));
        assertThat(order.leavesQty()).isEqualTo(q("2"));
        assertThat(state(replayed)).isEqualTo(state(order));
    }

    // --- Updates after voids -----------------------------------------------------------------

    static final VenueOrderId VOID_UPDATE_VENUE = new VenueOrderId("V-VOID-UPDATE");
    static final AccountId VOID_UPDATE_ACCOUNT = new AccountId("SIM-VOID-UPDATE");

    static OrderTestKit.EventBuilder voidUpdate(Order order, String quantity) {
        return event(order).quantity(quantity).venueOrderId(VOID_UPDATE_VENUE)
                .account(VOID_UPDATE_ACCOUNT);
    }

    static OrderFilled voidUpdateFill(Order order, String tradeId, String quantity) {
        return specFill(order).venueOrderId(VOID_UPDATE_VENUE.value())
                .account(VOID_UPDATE_ACCOUNT.value()).tradeId(tradeId).lastQty(quantity)
                .lastPx("100.00").build();
    }

    static OrderBase voidUpdateOrder(OrderType type) {
        OrderBase order = order(type).instrumentId(ETHUSDT).clientOrderId("O-VOID-UPDATE")
                .quantity("10").price("100.00").triggerPrice("100.00")
                .triggerType(TriggerType.LAST_PRICE).build();
        order.apply(event(order).venueOrderId(VOID_UPDATE_VENUE).account(VOID_UPDATE_ACCOUNT)
                .accepted());
        return order;
    }

    /** Upstream's {@code accepted_order_with_first_fill}: a 10 lot limit filled 4. */
    static OrderBase acceptedOrderWithFirstFill() {
        OrderBase order = voidUpdateOrder(OrderType.LIMIT);
        order.apply(voidUpdateFill(order, "T-VOID-UPDATE-1", "4"));
        return order;
    }

    static OrderFilled firstFill(Order order) {
        return (OrderFilled) order.events().get(2);
    }

    @ParameterizedTest
    @CsvSource({"MARKET, 8", "MARKET, 10", "MARKET, 12", "LIMIT, 8", "LIMIT, 10", "LIMIT, 12",
            "STOP_LIMIT, 8", "STOP_LIMIT, 10", "STOP_LIMIT, 12", "STOP_MARKET, 8",
            "STOP_MARKET, 10", "STOP_MARKET, 12"})
    void orderUpdatedAfterNonReopenedFillVoidKeepsVoidOutOfLeaves(OrderType type,
            int updatedQty) {
        OrderBase order = voidUpdateOrder(type);
        // The one non-reopened voided unit stays out of working leaves
        int expectedLeaves = updatedQty - 4;
        OrderFilled first = voidUpdateFill(order, "T-VOID-UPDATE-1", "4");
        order.apply(first);
        order.apply(matchingVoid(first, "1").reopened(false).build());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("3"));
        assertThat(order.leavesQty()).isEqualTo(q("6"));

        order.apply(voidUpdate(order, String.valueOf(updatedQty)).updated());
        assertThat(order.leavesQty()).isEqualTo(q(String.valueOf(expectedLeaves)));

        order.apply(voidUpdateFill(order, "T-VOID-UPDATE-2", String.valueOf(expectedLeaves)));

        assertThat(order.status()).isEqualTo(OrderStatus.VOIDED);
        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.isClosed()).isTrue();
    }

    @Test
    void orderUpdatedAfterReopenedFillVoidKeepsVoidInLeaves() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(true).build());

        assertThat(order.filledQty()).isEqualTo(q("3"));
        assertThat(order.nonReopenedVoidedQty()).isEqualTo(q("0"));
        // A reopened void puts its quantity back into leaves rather than excluding it
        assertThat(order.leavesQty()).isEqualTo(q("7"));

        order.apply(voidUpdate(order, "12").updated());

        assertThat(order.nonReopenedVoidedQty()).isEqualTo(q("0"));
        assertThat(order.leavesQty()).isEqualTo(q("9"));
    }

    @Test
    void orderUpdatedUsesLatestSupersedingCorrection() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(false).build());
        assertThat(order.nonReopenedVoidedQty()).isEqualTo(q("1"));

        // A larger correction for the same trade supersedes the first rather than stacking
        order.apply(matchingVoid(firstFill(order), "3").reopened(false).build());
        assertThat(order.filledQty()).isEqualTo(q("1"));
        assertThat(order.nonReopenedVoidedQty()).isEqualTo(q("3"));

        order.apply(voidUpdate(order, "12").updated());

        // 12 - filled(1) - superseding correction(3), not 12 - 1 - (1 + 3)
        assertThat(order.leavesQty()).isEqualTo(q("8"));
    }

    @Test
    void orderUpdatedToZeroLeavesSetsNoNewTerminalTransition() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(false).build());
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(q("3"));
        assertThat(order.nonReopenedVoidedQty()).isEqualTo(q("1"));

        // 4 - filled(3) - non-reopened voided(1) = 0 leaves, without reconciliation
        order.apply(voidUpdate(order, "4").reconciliation(false).updated());

        assertThat(order.leavesQty()).isEqualTo(q("0"));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.tsClosed()).isNull();
        assertThat(order.isClosed()).isFalse();

        // The venue's own cancellation still applies normally afterward
        order.apply(event(order).venueOrderId(VOID_UPDATE_VENUE).account(VOID_UPDATE_ACCOUNT)
                .canceled());
        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
    }

    @Test
    void reconciliationToFilledExceptionFiresWithNonReopenedVoidPresent() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(false).build());
        assertThat(order.filledQty()).isEqualTo(q("3"));

        order.apply(voidUpdate(order, "3").reconciliation(true).updated());

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tsClosed()).isNotNull();
        assertThat(order.leavesQty()).isEqualTo(q("0"));
    }

    @Test
    void orderUpdatedRestoresPendingStatusWithNonReopenedVoidPresent() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(false).build());
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        order.apply(event(order).account(VOID_UPDATE_ACCOUNT).pendingUpdate());
        assertThat(order.status()).isEqualTo(OrderStatus.PENDING_UPDATE);

        order.apply(voidUpdate(order, "12").updated());

        // Restored to the pre-PendingUpdate status, with leaves still excluding the void
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.leavesQty()).isEqualTo(q("8"));
    }

    @Test
    void orderUpdatedAfterFillVoidReplaysToSameState() {
        OrderBase order = acceptedOrderWithFirstFill();
        order.apply(matchingVoid(firstFill(order), "1").reopened(false).build());
        order.apply(voidUpdate(order, "12").updated());

        OrderBase replayed = replay(order);

        assertThat(state(replayed)).isEqualTo(state(order));
        assertThat(replayed.leavesQty()).isEqualTo(q("8"));
    }

    // --- Pending commands after voids --------------------------------------------------------

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void deniedCancelAfterFillVoidResolvesOnlyCurrentLifecycle(boolean filledBeforeVoid) {
        OrderBase order = order(OrderType.LIMIT).quantity("10").price("98.00").submit(true)
                .build();
        order.apply(event(order).accepted());
        UUID4 firstCommand = uuid(1);
        order.apply(event(order).causation(firstCommand).pendingCancel());
        String fillQty = filledBeforeVoid ? "10" : "4";
        order.apply(specFill(order).lastQty(fillQty).lastPx("97.50").build());
        order.apply(specVoid(order).orderType(OrderType.LIMIT).voidedQty(fillQty)
                .lastPx("97.50").reopened(true).build());

        UUID4 deniedCommand = firstCommand;
        if (filledBeforeVoid) {
            deniedCommand = uuid(2);
            order.apply(event(order).causation(deniedCommand).pendingCancel());
        }
        order.apply(event(order).causation(deniedCommand).cancelDenied());

        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(order.quantity()).isEqualTo(q("10"));
        assertThat(order.price()).isEqualTo(px("98.00"));
        assertThat(order.filledQty()).isEqualTo(Quantity.zero(0));
        assertThat(order.leavesQty()).isEqualTo(q("10"));
        assertThat(order.tsClosed()).isNull();
        assertThat(order.hasPendingCancelCommand()).isFalse();
    }

    @ParameterizedTest(name = "{0} {1} {2} reopened={3}")
    @CsvSource({
            "LIMIT, SUBMITTED, PENDING_CANCEL, true, ACCEPTED",
            "LIMIT, SUBMITTED, PENDING_UPDATE, false, ACCEPTED",
            "LIMIT, PARTIALLY_FILLED, PENDING_CANCEL, true, ACCEPTED",
            "LIMIT, PARTIALLY_FILLED, PENDING_UPDATE, false, ACCEPTED",
            "STOP_LIMIT, TRIGGERED, PENDING_UPDATE, true, TRIGGERED",
            "STOP_LIMIT, PARTIALLY_FILLED, PENDING_CANCEL, true, ACCEPTED"})
    void pendingCommandAfterFillVoid(OrderType type, OrderStatus beforePending,
            OrderStatus pendingStatus, boolean reopened, OrderStatus restored) {
        boolean triggered = type == OrderType.STOP_LIMIT;
        var builder = order(type).quantity("10").price("98.00").submit(true);
        if (triggered) {
            builder.triggerPrice("97.00");
        }
        OrderBase order = builder.build();
        if (beforePending != OrderStatus.SUBMITTED) {
            order.apply(event(order).accepted());
        }
        if (triggered) {
            order.apply(event(order).triggered());
        }

        OrderFilled fill = specFill(order).lastQty("4").lastPx("97.50").build();
        UUID4 id = uuid(1);
        OrderEvent pending;
        OrderEvent resolved;
        if (pendingStatus == OrderStatus.PENDING_UPDATE) {
            pending = event(order).causation(id).pendingUpdate();
            resolved = event(order).causation(id).quantity("10").price("97.00").updated();
        } else {
            pending = event(order).causation(id).pendingCancel();
            resolved = event(order).causation(id).cancelDenied();
        }

        if (beforePending == OrderStatus.PARTIALLY_FILLED) {
            order.apply(fill);
        }
        assertThat(order.status()).isEqualTo(beforePending);
        order.apply(pending);
        if (beforePending != OrderStatus.PARTIALLY_FILLED) {
            order.apply(fill);
        }
        order.apply(matchingVoid(fill, "4").reopened(reopened).build());

        assertThat(order.status()).isEqualTo(pendingStatus);
        order.apply(resolved);

        for (OrderBase result : List.of(order, replay(order))) {
            assertThat(result.status()).isEqualTo(restored);
            assertThat(result.isOpen()).isTrue();
            assertThat(result.filledQty()).isEqualTo(Quantity.zero(0));
            assertThat(result.leavesQty()).isEqualTo(q(reopened ? "10" : "6"));
        }
    }

    @Test
    void deniedCancelAfterTriggeredFillVoidPreservesTriggeredStatus() {
        OrderBase order = order(OrderType.STOP_LIMIT).quantity("10").price("98.00")
                .triggerPrice("97.00").submit(true).build();
        order.apply(event(order).accepted());
        order.apply(event(order).triggered());
        UUID4 command = uuid(1);
        order.apply(event(order).causation(command).pendingCancel());

        OrderFilled fill = specFill(order).lastQty("4").lastPx("97.50").build();
        order.apply(fill);
        order.apply(specVoid(order).tradeId(fill.tradeId().value()).orderType(OrderType.STOP_LIMIT)
                .lastPx("97.50").voidedQty(fill.lastQty()).reopened(true).build());
        order.apply(event(order).causation(command).cancelDenied());

        assertThat(order.status()).isEqualTo(OrderStatus.TRIGGERED);
        assertThat(order.filledQty()).isEqualTo(Quantity.zero(0));
        assertThat(order.leavesQty()).isEqualTo(q("10"));
        assertThat(order.tsClosed()).isNull();
        assertThat(order.hasPendingCancelCommand()).isFalse();
    }
}
