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

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.market;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's order life-cycle and fill accounting tests from {@code orders/mod.rs}. */
class OrderLifecycleTest {

    /** A fill as upstream's {@code OrderFilledSpec} default: trade 1, 1.00000, TAKER, no fee. */
    static OrderTestKit.FillBuilder specFill(Order order) {
        return fill(order).tradeId("1").lastPx("1.00000").lastQty("100000")
                .liquiditySide(LiquiditySide.TAKER).withoutCommission().withoutPositionId()
                .venueOrderId("001").account("SIM-001");
    }

    record Fill(String tradeId, String qty, String px) {}

    static Fill f(String tradeId, String qty, String px) {
        return new Fill(tradeId, qty, px);
    }

    static MarketOrder marketWithFills(OrderSide side, String quantity, List<Fill> fills) {
        MarketOrder order = (MarketOrder) market().side(side).quantity(quantity).build();
        order.apply(event(order).accepted());
        for (Fill fill : fills) {
            order.apply(specFill(order).side(side).tradeId(fill.tradeId()).lastQty(fill.qty())
                    .lastPx(fill.px()).build());
        }
        return order;
    }

    @ParameterizedTest
    @CsvSource({"BUY, SELL", "SELL, BUY"})
    void oppositeSide(OrderSide side, OrderSide expected) {
        assertThat(Order.oppositeSide(side)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"LONG, SELL", "SHORT, BUY", "FLAT,"})
    void closingSide(PositionSide side, OrderSide expected) {
        assertThat(Order.closingSide(side)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"BUY, 10000", "SELL, -10000"})
    void signedDecimalQty(OrderSide side, String expected) {
        Order order = market().side(side).quantity("10000").build();
        assertThat(order.signedDecimalQty()).isEqualTo(Decimal.parse(expected));
    }

    @ParameterizedTest
    @CsvSource({
        "BUY, 100, LONG, 50, false",
        "BUY, 50, SHORT, 50, true",
        "BUY, 50, SHORT, 100, true",
        "BUY, 50, FLAT, 0, false",
        "SELL, 50, FLAT, 0, false",
        "SELL, 50, LONG, 50, true",
        "SELL, 50, LONG, 100, true",
        "SELL, 100, SHORT, 50, false",
    })
    void wouldReduceOnly(OrderSide side, String orderQty, PositionSide positionSide,
            String positionQty, boolean expected) {
        Order order = market().side(side).quantity(orderQty).build();
        assertThat(order.wouldReduceOnly(positionSide, qty(positionQty))).isEqualTo(expected);
    }

    @Test
    void stateTransitionDenied() {
        MutableOrder order = market().build();
        OrderDenied denied = event(order).denied();

        order.apply(denied);

        assertThat(order.status()).isEqualTo(OrderStatus.DENIED);
        assertThat(order.isClosed()).isTrue();
        assertThat(order.isOpen()).isFalse();
        assertThat(order.eventCount()).isEqualTo(2);
        assertThat(order.lastEvent()).isEqualTo(denied);
    }

    @Test
    void lifeCycleToFilled() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).build());

        assertThat(order.clientOrderId()).isEqualTo(OrderTestKit.CLIENT_ORDER_ID);
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("100000"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.0"));
        assertThat(order.isOpen()).isFalse();
        assertThat(order.isClosed()).isTrue();
        assertThat(order.commission(Currency.USD)).isNull();
        assertThat(order.commissions()).isEmpty();
    }

    @Test
    void lifeCycleFillsWithNegativePrices() {
        // Options and spreads can trade at negative prices
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("50000").lastPx("-5.00000").tradeId("TRADE-1")
                .build());
        order.apply(specFill(order).lastQty("50000").lastPx("-7.00000").tradeId("TRADE-2")
                .build());

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("100000"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("-6.0"));
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments>
            saturationCases() {
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(
                        Decimal.MAX, Decimal.ONE, Decimal.MAX),
                org.junit.jupiter.params.provider.Arguments.of(
                        Decimal.MIN, Decimal.NEGATIVE_ONE, Decimal.MIN));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("saturationCases")
    void fillTotalsPreserveSaturationOrder(Decimal price, Decimal increment, Decimal saturated) {
        OrderCore.FillTotals totals = new OrderCore.FillTotals();
        totals.add(Decimal.of(2), price);
        totals.add(Decimal.ONE, increment);
        totals.add(Decimal.ONE, increment.negate());

        assertThat(totals.notional()).isEqualTo(saturated.checkedSubtract(increment));
        assertThat(totals.quantity()).isEqualTo(Decimal.of(4));
        assertThat(totals.average())
                .isEqualTo(saturated.checkedSubtract(increment).checkedDivide(Decimal.of(4)));
    }

    @Test
    void fillTotalsPreserveQuantitySaturation() {
        OrderCore.FillTotals totals = new OrderCore.FillTotals();
        totals.add(Decimal.MAX, Decimal.ZERO);
        totals.add(Decimal.ONE, Decimal.ONE);

        assertThat(totals.notional()).isEqualTo(Decimal.ONE);
        assertThat(totals.quantity()).isEqualTo(Decimal.MAX);
        assertThat(totals.average()).isEqualTo(Decimal.ONE.checkedDivide(Decimal.MAX));
    }

    @ParameterizedTest
    @CsvSource({"BUY", "SELL"})
    void avgPxWeightedAverageIsExact(OrderSide side) {
        // (1 * 0.07) + (2 * 0.13) + (3 * 0.29) = 1.20 over 6: exactly 0.20, where a double
        // notional gives 0.19999999999999998
        MarketOrder order = marketWithFills(side, "6", List.of(
                f("TRADE-1", "1", "0.07"), f("TRADE-2", "2", "0.13"), f("TRADE-3", "3", "0.29")));

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("6"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.voidedQty()).isEqualTo(qty("0"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("0.2"));
    }

    @Test
    void avgPxKeepsAQuotientNoDoubleCanHold() {
        MarketOrder order = marketWithFills(OrderSide.BUY, "3",
                List.of(f("TRADE-1", "1", "1.00"), f("TRADE-2", "2", "2.00")));

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("3"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.6666666666666666666666666667"));
        assertThat(order.avgPx()).isNotEqualTo(Decimal.parse("1.6666666666666667"));
    }

    @ParameterizedTest
    @CsvSource({
        "BUY, 1.07, 1.00, 0.07",
        "SELL, 0.93, 1.00, 0.07",
        "BUY, 0.93, 1.00,",
        "SELL, 1.07, 1.00,",
    })
    void setSlippageBySide(OrderSide side, String fillPx, String referencePx, String expected) {
        // Slippage accrues only against the order; price improvement leaves it null
        MarketOrder order = marketWithFills(side, "1", List.of(f("T-1", "1", fillPx)));

        order.core.setSlippage(px(referencePx));

        assertThat(order.avgPx()).isEqualTo(Decimal.parse(fillPx));
        assertThat(order.slippage()).isEqualTo(expected == null ? null : Decimal.parse(expected));
    }

    @Test
    void avgPxInvariantToFillArrivalOrder() {
        List<Fill> fills = new ArrayList<>(List.of(f("TRADE-1", "50000", "1.00001"),
                f("TRADE-2", "30000", "1.00002"), f("TRADE-3", "20000", "1.00003")));

        MarketOrder ascending = marketWithFills(OrderSide.BUY, "100000", fills);
        Collections.reverse(fills);
        MarketOrder descending = marketWithFills(OrderSide.BUY, "100000", fills);

        assertThat(ascending.avgPx()).isEqualTo(Decimal.parse("1.000017"));
        assertThat(descending.avgPx()).isEqualTo(ascending.avgPx());
        assertThat(descending.filledQty()).isEqualTo(ascending.filledQty());
    }

    @ParameterizedTest
    @CsvSource({"1, false", "1, true", "1.000, false", "1.000, true"})
    void fractionalOverfillPreservesQuantityPrecision(String quantity, boolean partialFirst) {
        List<Fill> fills = partialFirst
                ? List.of(f("TRADE-1", "0.750", "1.00"), f("TRADE-2", "0.500", "1.00"))
                : List.of(f("TRADE-1", "1.250", "1.00"));

        MarketOrder order = marketWithFills(OrderSide.BUY, quantity, fills);

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty().asDecimal()).isEqualTo(Decimal.parse("1.250"));
        assertThat(order.overfillQty().asDecimal()).isEqualTo(Decimal.parse("0.250"));
        assertThat(order.leavesQty().asDecimal()).isEqualTo(Decimal.ZERO);
        assertThat(order.filledQty().precision()).isEqualTo((byte) 3);
        assertThat(order.overfillQty().precision()).isEqualTo((byte) 3);
    }

    @Test
    void avgPxExactOverNineDecimalQuantities() {
        // Upstream runs this at 12 decimals, which needs its high-precision raw backing;
        // PumaTrader keeps the 9-decimal standard precision (CLAUDE.md).
        MarketOrder order = marketWithFills(OrderSide.BUY, "0.000000010", List.of(
                f("TRADE-1", "0.000000005", "1.00001"),
                f("TRADE-2", "0.000000003", "1.00002"),
                f("TRADE-3", "0.000000002", "1.00003")));

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("0.000000010"));
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.000017"));
    }

    @Test
    void lifeCycleAccumulatesFillCommissions() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("50000").tradeId("TRADE-1").commission("1.25 USD")
                .build());
        order.apply(specFill(order).lastQty("50000").tradeId("TRADE-2").commission("1.35 USD")
                .build());

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.commission(Currency.USD)).isEqualTo(Money.parse("2.60 USD"));
        assertThat(order.commissions()).containsExactly(
                Map.entry(Currency.USD, Money.parse("2.60 USD")));
    }

    @Test
    void commissionsKeepFirstAppearanceOrderAcrossCurrencies() {
        MutableOrder order = market().build();
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("30000").tradeId("T-1").commission("1 USDT")
                .build());
        order.apply(specFill(order).lastQty("30000").tradeId("T-2").commission("2 USD")
                .build());
        order.apply(specFill(order).lastQty("40000").tradeId("T-3").commission("3 USDT")
                .build());

        assertThat(order.commissions().keySet()).containsExactly(Currency.USDT, Currency.USD);
        assertThat(order.commission(Currency.USDT)).isEqualTo(Money.parse("4 USDT"));
    }

    @Test
    void appliedFillIsRecorded() {
        MutableOrder order = market().build();
        order.apply(event(order).accepted());
        OrderFilled fill = specFill(order).lastQty("40000").build();
        order.apply(fill);

        assertThat(order.lastEvent()).isEqualTo(fill);
        assertThat(order.tradeIds()).containsExactly(fill.tradeId());
        assertThat(order.lastTradeId()).isEqualTo(fill.tradeId());
        assertThat(order.liquiditySide()).isEqualTo(LiquiditySide.TAKER);
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.leavesQty()).isEqualTo(qty("60000"));
        assertThat(order.isDuplicateFill(fill)).isTrue();
        assertThatThrownBy(() -> order.apply(fill))
                .isInstanceOf(OrderException.class)
                .hasMessage("Duplicate fill: trade_id 1 already applied to order");
    }

    static Quantity q(String value) {
        return qty(value);
    }
}
