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
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's fill, overfill and query tests from {@code orders/mod.rs}. */
class OrderFillTest {

    /** What an apply must leave untouched when it fails. */
    record Snapshot(OrderStatus status, Quantity filled, Quantity leaves, Quantity overfill,
            Decimal avgPx, Map<Currency, Money> commissions, int events, long tsLast,
            int tradeIds) {

        static Snapshot of(Order order) {
            return new Snapshot(order.status(), order.filledQty(), order.leavesQty(),
                    order.overfillQty(), order.avgPx(), Map.copyOf(order.commissions()),
                    order.eventCount(), order.tsLast(), order.tradeIds().size());
        }
    }

    @Test
    void stateTransitionToCanceled() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).canceled());

        assertThat(order.status()).isEqualTo(OrderStatus.CANCELED);
        assertThat(order.isClosed()).isTrue();
        assertThat(order.isOpen()).isFalse();
    }

    @Test
    void lifeCycleToPartiallyFilled() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("50000").build());

        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("50000"));
        assertThat(order.leavesQty()).isEqualTo(qty("50000"));
        assertThat(order.isOpen()).isTrue();
        assertThat(order.isClosed()).isFalse();
    }

    @Test
    void isPrimary() {
        Order order = market().execAlgorithmId(new ExecAlgorithmId("ALGO-001"))
                .execSpawnId(new ClientOrderId("O-001")).clientOrderId("O-001").build();

        assertThat(order.isPrimary()).isTrue();
        assertThat(order.isSpawned()).isFalse();
    }

    @Test
    void isSpawned() {
        Order order = market().execAlgorithmId(new ExecAlgorithmId("ALGO-001"))
                .execSpawnId(new ClientOrderId("O-002")).clientOrderId("O-001").build();

        assertThat(order.isPrimary()).isFalse();
        assertThat(order.isSpawned()).isTrue();
    }

    @Test
    void isContingency() {
        Order order = market().contingencyType(ContingencyType.OTO)
                .linkedOrderIds(List.of(new ClientOrderId("O-LINKED"))).build();

        assertThat(order.isContingency()).isTrue();
        assertThat(order.isParentOrder()).isTrue();
        assertThat(order.isChildOrder()).isFalse();
    }

    @Test
    void isChildOrder() {
        Order order = market().parentOrderId(new ClientOrderId("PARENT-001")).build();

        assertThat(order.isChildOrder()).isTrue();
        assertThat(order.isParentOrder()).isFalse();
    }

    @Test
    void acceptedWithoutSubmittedSetsAccountId() {
        // External orders go straight from INITIALIZED to ACCEPTED
        MutableOrder order = market().build();
        assertThat(order.accountId()).isNull();

        order.apply(event(order).account("EXTERNAL-001").accepted());

        assertThat(order.accountId()).isEqualTo(new AccountId("EXTERNAL-001"));
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void acceptedAfterSubmittedTakesTheAcceptedAccount() {
        MutableOrder order = market().build();
        order.apply(event(order).account("SUBMITTED-001").submitted());
        assertThat(order.accountId()).isEqualTo(new AccountId("SUBMITTED-001"));

        order.apply(event(order).account("ACCEPTED-001").accepted());

        assertThat(order.accountId()).isEqualTo(new AccountId("ACCEPTED-001"));
        assertThat(order.status()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void overfillTracksOverfillQty() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("110000").build());

        assertThat(order.overfillQty()).isEqualTo(qty("10000"));
        assertThat(order.filledQty()).isEqualTo(qty("110000"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void partialFillThenOverfill() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("80000").tradeId("TRADE-1").build());

        assertThat(order.overfillQty()).isEqualTo(qty("0"));
        assertThat(order.filledQty()).isEqualTo(qty("80000"));
        assertThat(order.leavesQty()).isEqualTo(qty("20000"));

        order.apply(specFill(order).lastQty("30000").tradeId("TRADE-2").build());

        assertThat(order.overfillQty()).isEqualTo(qty("10000"));
        assertThat(order.filledQty()).isEqualTo(qty("110000"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void exactFillNoOverfill() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("100000").build());

        assertThat(order.overfillQty()).isEqualTo(qty("0"));
        assertThat(order.filledQty()).isEqualTo(qty("100000"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
    }

    @Test
    void partialFillThenOverfillWithFractionalQuantities() {
        MutableOrder order = market().quantity("2450.5").build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("1202.5").tradeId("TRADE-1").build());

        assertThat(order.overfillQty()).isEqualTo(qty("0"));
        assertThat(order.filledQty()).isEqualTo(qty("1202.5"));
        assertThat(order.leavesQty()).isEqualTo(qty("1248.0"));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        order.apply(specFill(order).lastQty("1285.5").tradeId("TRADE-2").build());

        assertThat(order.overfillQty()).isEqualTo(qty("37.5"));
        assertThat(order.filledQty()).isEqualTo(qty("2488.0"));
        assertThat(order.leavesQty()).isEqualTo(qty("0"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void calculateOverfill() {
        Order order = market().build();
        assertThat(order.calculateOverfill(qty("50000"))).isEqualTo(qty("0"));
        assertThat(order.calculateOverfill(qty("100000"))).isEqualTo(qty("0"));
        assertThat(order.calculateOverfill(qty("110000"))).isEqualTo(qty("10000"));
    }

    @Test
    void calculateOverfillAccountsForExistingFills() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("60000").build());

        assertThat(order.calculateOverfill(qty("50000"))).isEqualTo(qty("10000"));
        assertThat(order.calculateOverfill(qty("40000"))).isEqualTo(qty("0"));
    }

    @Test
    void calculateOverfillWithFractionalQuantities() {
        Order order = market().quantity("2450.5").build();
        assertThat(order.calculateOverfill(qty("2488.0"))).isEqualTo(qty("37.5"));
    }

    @Test
    void calculateOverfillZeroAfterFractionalPartialFill() {
        MutableOrder order = market().quantity("1.000").build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("0.072").build());

        Quantity overfill = order.calculateOverfill(qty("0.072"));
        assertThat(overfill).isEqualTo(qty("0.000"));
        assertThat(overfill.precision()).isEqualTo((byte) 3);
    }

    @Test
    void duplicateFillRejected() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("50000").tradeId("TRADE-001").build());
        assertThat(order.filledQty()).isEqualTo(qty("50000"));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        assertThatThrownBy(() -> order.apply(
                specFill(order).lastQty("50000").tradeId("TRADE-001").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.DUPLICATE_FILL))
                .hasMessage("Duplicate fill: trade_id TRADE-001 already applied to order");

        assertThat(order.filledQty()).isEqualTo(qty("50000"));
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
    }

    @Test
    void sameTradeIdNewPriceRestatesAverage() {
        // A fill with a known trade ID and a new price restates that fill's price: the event is
        // recorded and the average rebuilt, but the quantity counts once. The replay and void
        // parts of upstream's test are in OrderFillVoidTest.
        MarketOrder order = marketWithFills(OrderSide.BUY, "2", List.of(f("TRADE-1", "2", "12")));
        var restatement = specFill(order).tradeId("TRADE-1").lastQty("2").lastPx("9.47")
                .eventId(OrderTestKit.uuid(1)).build();

        order.apply(restatement);
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("9.47"));
        assertThatThrownBy(() -> order.apply(restatement))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.DUPLICATE_FILL));

        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.filledQty()).isEqualTo(qty("2"));
        assertThat(order.leavesQty().isZero()).isTrue();
        assertThat(order.eventCount()).isEqualTo(4);

        order.apply(specFill(order).tradeId("TRADE-1").lastQty("2").lastPx("12")
                .eventId(OrderTestKit.uuid(2)).build());
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("12"));
        assertThat(order.filledQty()).isEqualTo(qty("2"));
        assertThat(order.tradeIds()).hasSize(1);
    }

    @Test
    void fillRawOverflowRejectedWithoutMutation() {
        Quantity unit = qty("1");
        Quantity almostMax = Quantity.fromRaw(Quantity.RAW_MAX - unit.raw(), 0);
        Quantity max = Quantity.fromRaw(Quantity.RAW_MAX, 0);
        MutableOrder order = market().quantity(max).build();
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty(almostMax).tradeId("TRADE-001").build());
        assertThat(order.filledQty()).isEqualTo(almostMax);
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);

        assertThatThrownBy(() -> order.apply(
                specFill(order).lastQty("2").tradeId("TRADE-002").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVARIANT))
                .hasMessage("filled quantity overflowed Quantity raw bounds: " + almostMax
                        + " + 2");

        assertThat(order.filledQty()).isEqualTo(almostMax);
        assertThat(order.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(order.eventCount()).isEqualTo(3);
    }

    @ParameterizedTest
    @CsvSource({
        "1, false, false", "1, false, true", "1, true, false", "1, true, true",
        "1000000000, false, false", "1000000000, false, true",
        "1000000000, true, false", "1000000000, true, true",
    })
    void fillCommissionOverflowRejectedWithoutMutation(long increment, boolean negative,
            boolean fillReportOrder) {
        // 1 raw passes the Money domain bound; 1 USD passes it by a whole unit
        Money commission = Money.fromRaw(negative ? Money.RAW_MIN : Money.RAW_MAX, Currency.USD);
        Money additional = Money.fromRaw(negative ? -increment : increment, Currency.USD);
        OrderBase target = market().quantity(fillReportOrder ? "1" : "2")
                .tags(fillReportOrder ? List.of(OrderCore.FILL_REPORT_ORDER_TAG) : null)
                .reconciliation(fillReportOrder).build();
        assertThat(target.isFillReportOrder()).isEqualTo(fillReportOrder);
        target.apply(event(target).accepted());
        target.apply(specFill(target).tradeId("TRADE-1").lastQty("1").commission(commission)
                .ts(11).build());
        Snapshot before = Snapshot.of(target);

        assertThatThrownBy(() -> target.apply(specFill(target).tradeId("TRADE-2").lastQty("1")
                .commission(additional).positionId("POSITION-2").ts(29).build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVARIANT))
                .hasMessage("cumulative commission overflowed Money bounds: " + commission
                        + " + " + additional);

        assertThat(Snapshot.of(target)).isEqualTo(before);
        assertThat(target.positionId()).isNull();
    }

    @Test
    void lateFillOnFilledOrderIsInvalidTransitionNotOverflow() {
        Quantity max = Quantity.fromRaw(Quantity.RAW_MAX, 0);
        MutableOrder order = market().quantity(max).build();
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty(max).tradeId("TRADE-001").build());

        assertThatThrownBy(() -> order.apply(
                specFill(order).lastQty("1").tradeId("TRADE-002").build()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION));
        assertThat(order.filledQty()).isEqualTo(max);
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
    }

    @Test
    void checkDisplayQty() {
        assertThatThrownBy(() -> OrderBase.checkDisplayQty(qty("2"), qty("1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`display_qty` may not exceed `quantity`");
    }

    @Test
    void checkTimeInForce() {
        assertThatThrownBy(() -> OrderBase.checkTimeInForce(TimeInForce.GTD, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`expire_time` is required for `GTD` order");
        assertThatThrownBy(() -> OrderBase.checkTimeInForce(TimeInForce.GTD, 0L))
                .hasMessage("`expire_time` is required for `GTD` order");
        OrderBase.checkTimeInForce(TimeInForce.GTD, 1L);
        OrderBase.checkTimeInForce(TimeInForce.GTC, null);
    }

    @Test
    void differentTradeIdsAllowed() {
        MutableOrder order = market().build();
        order.apply(event(order).submitted());
        order.apply(event(order).accepted());
        order.apply(specFill(order).lastQty("50000").tradeId("TRADE-001").build());
        order.apply(specFill(order).lastQty("50000").tradeId("TRADE-002").build());

        assertThat(order.filledQty()).isEqualTo(qty("100000"));
        assertThat(order.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.tradeIds()).hasSize(2);
    }
}
