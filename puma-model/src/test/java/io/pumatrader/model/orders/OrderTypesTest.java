// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/limit.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static io.pumatrader.model.orders.OrderTestKit.accepted;
import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.market;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Upstream's tests from {@code market.rs}, {@code limit.rs}, {@code stop_market.rs} and
 * {@code stop_limit.rs}.
 */
class OrderTypesTest {

    static final InstrumentId BTC_USDT = InstrumentId.parse("BTC-USDT.BINANCE");

    static void expectInvalidUpdate(OrderBase order, OrderTestKit.EventBuilder update) {
        OrderStatus status = order.status();
        OrderStatus previous = order.previousStatus();
        long tsLast = order.tsLast();
        int events = order.eventCount();

        assertThatThrownBy(() -> order.apply(update.updated()))
                .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                        .isEqualTo(OrderException.Kind.INVALID_ORDER_EVENT))
                .hasMessage("Invalid event for order type");
        assertThat(order.status()).isEqualTo(status);
        assertThat(order.previousStatus()).isEqualTo(previous);
        assertThat(order.tsLast()).isEqualTo(tsLast);
        assertThat(order.eventCount()).isEqualTo(events);
    }

    // --- Construction checks -----------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = OrderType.class,
            names = {"MARKET", "LIMIT", "STOP_MARKET", "STOP_LIMIT"})
    void positiveQuantityCondition(OrderType type) {
        assertThatThrownBy(() -> order(type).quantity("0").price("0.8").triggerPrice("0.68000")
                .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Quantity` for 'quantity' not positive, was 0");
    }

    @ParameterizedTest
    @EnumSource(value = OrderType.class, names = {"LIMIT", "STOP_MARKET", "STOP_LIMIT"})
    void gtdRequiresExpireTime(OrderType type) {
        assertThatThrownBy(() -> order(type).quantity("1").price("0.8").triggerPrice("0.68000")
                .timeInForce(TimeInForce.GTD).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`expire_time` is required for `GTD` order");
    }

    @ParameterizedTest
    @EnumSource(value = OrderType.class, names = {"LIMIT", "STOP_MARKET", "STOP_LIMIT"})
    void displayQtyMayNotExceedQuantity(OrderType type) {
        assertThatThrownBy(() -> order(type).quantity("1").price("0.8").triggerPrice("0.68000")
                .displayQty(qty("2")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`display_qty` may not exceed `quantity`");
    }

    @Test
    void marketGtdCondition() {
        assertThatThrownBy(() -> market().quantity("100").timeInForce(TimeInForce.GTD).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("GTD not supported for Market orders");
    }

    @Test
    void contingencyRequiresLinkedOrders() {
        assertThatThrownBy(() -> market().contingencyType(ContingencyType.OCO).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`linked_order_ids` is required for contingent orders");
    }

    @Test
    void execAlgorithmRequiresSpawnId() {
        assertThatThrownBy(() -> market().execAlgorithmId(new ExecAlgorithmId("TWAP")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`exec_spawn_id` is required when `exec_algorithm_id` is set");
    }

    @Test
    void fromInitRequiresTheTypesPrices() {
        OrderInitialized marketInit = market().build().initEvent();
        assertThatThrownBy(() -> LimitOrder.fromInit(marketInit))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`price` is required for `LimitOrder` initialization");
        assertThatThrownBy(() -> StopMarketOrder.fromInit(marketInit))
                .hasMessage("`trigger_price` is required for `StopMarketOrder` initialization");
        assertThatThrownBy(() -> StopLimitOrder.fromInit(marketInit))
                .hasMessage("`price` is required for `StopLimitOrder` initialization");
    }

    @Test
    void fromEventsRejectsEmptyAndWrongFirstEvent() {
        Order order = market().build();
        assertThatThrownBy(() -> MutableOrder.fromEvents(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No order events provided to create OrderAny");
        assertThatThrownBy(() -> MutableOrder.fromEvents(List.of(event(order).submitted())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("First event must be `OrderInitialized`");
    }

    // --- Market ------------------------------------------------------------------------------

    @Test
    void marketOrderCreation() {
        Order order = market().quantity("10").timeInForce(TimeInForce.IOC).build();

        assertThat(order.timeInForce()).isEqualTo(TimeInForce.IOC);
        assertThat(order.orderType()).isEqualTo(OrderType.MARKET);
        assertThat(order.price()).isNull();
        assertThat(order.isTriggered()).isNull();
        assertThat(order.isAggressive()).isTrue();
        assertThat(order.isPassive()).isFalse();
    }

    @Test
    void marketOrderUpdate() {
        MutableOrder order = accepted(market().quantity("10").build());
        order.apply(event(order).quantity("5").updated());
        assertThat(order.quantity()).isEqualTo(qty("5"));
    }

    @Test
    void marketOrderRejectsInvalidUpdateAtomically() {
        expectInvalidUpdate(accepted(market().quantity("10").build()),
                new OrderTestKit.EventBuilder(market().build()).quantity("10").price("95.00"));
        expectInvalidUpdate(accepted(market().quantity("10").build()),
                new OrderTestKit.EventBuilder(market().build()).quantity("10")
                        .triggerPrice("95.00"));
    }

    @Test
    void marketOrderFromOrderInitialized() {
        OrderInitialized init = market().quantity("10").build().initEvent();
        MarketOrder order = MarketOrder.fromInit(init);

        assertThat(order.traderId()).isEqualTo(init.traderId());
        assertThat(order.strategyId()).isEqualTo(init.strategyId());
        assertThat(order.instrumentId()).isEqualTo(init.instrumentId());
        assertThat(order.clientOrderId()).isEqualTo(init.clientOrderId());
        assertThat(order.orderSide()).isEqualTo(init.orderSide());
        assertThat(order.quantity()).isEqualTo(init.quantity());
        assertThat(order.events()).containsExactly(init);
    }

    @Test
    void marketDisplay() {
        Order order = market().quantity("10").build();
        assertThat(order).hasToString("MarketOrder(BUY 10 AUD/USD.SIM @ MARKET GTC, "
                + "status=INITIALIZED, client_order_id=O-19700101-000000-001-001-1, "
                + "venue_order_id=None, position_id=None, exec_algorithm_id=None, "
                + "exec_spawn_id=None, tags=None)");
    }

    @Test
    void marketProtectionPriceUpdate() {
        MutableOrder order = accepted(market().quantity("10").build());
        assertThat(order.price()).isNull();
        assertThat(order.hasPrice()).isFalse();

        order.apply(event(order).quantity("10").protectionPrice(px("95.00")).updated());

        assertThat(order.price()).isEqualTo(px("95.00"));
        assertThat(order.hasPrice()).isTrue();
    }

    // --- Limit -------------------------------------------------------------------------------

    @Test
    void limitInitialize() {
        Order order = order(OrderType.LIMIT).price("0.68000").quantity("1").build();

        assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(order.filledQty()).isEqualTo(qty("0"));
        assertThat(order.leavesQty()).isEqualTo(qty("1"));
        assertThat(order.displayQty()).isNull();
        assertThat(order.triggerInstrumentId()).isNull();
        assertThat(order.orderListId()).isNull();
        assertThat(order.isTriggered()).isNull();
        assertThat(order.hasPrice()).isTrue();
    }

    @Test
    void limitDisplay() {
        Order order = order(OrderType.LIMIT).price("1.00000").quantity("100000").build();
        assertThat(order).hasToString("LimitOrder(BUY 100_000 AUD/USD.SIM LIMIT @ 1.00000 GTC, "
                + "status=INITIALIZED, client_order_id=O-19700101-000000-001-001-1, "
                + "venue_order_id=None, position_id=None, exec_algorithm_id=None, "
                + "exec_spawn_id=None, tags=None)");
    }

    @Test
    void limitOrderFields() {
        Order order = order(OrderType.LIMIT).instrumentId(BTC_USDT).quantity("10")
                .price("100.00").timeInForce(TimeInForce.GTD).expireTime(1_700_000_000_000_000L)
                .postOnly(true).displayQty(qty("5")).build();

        assertThat(order.price()).isEqualTo(px("100.00"));
        assertThat(order.quantity()).isEqualTo(qty("10"));
        assertThat(order.orderSide()).isEqualTo(OrderSide.BUY);
        assertThat(order.expireTime()).isEqualTo(1_700_000_000_000_000L);
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTD);
        assertThat(order.isPostOnly()).isTrue();
        assertThat(order.displayQty()).isEqualTo(qty("5"));
    }

    @Test
    void limitOrderUpdate() {
        MutableOrder order = accepted(order(OrderType.LIMIT).instrumentId(BTC_USDT).quantity("10")
                .price("100.00").build());
        order.apply(event(order).price("105.00").quantity("5").updated());

        assertThat(order.quantity()).isEqualTo(qty("5"));
        assertThat(order.price()).isEqualTo(px("105.00"));
    }

    @Test
    void unknownReconciliationPricePreservesFillsAndReplay() {
        OrderBase order = accepted(order(OrderType.LIMIT).quantity("10").price(px("0"))
                .tags(List.of(OrderCore.RECONCILIATION_PRICE_UNKNOWN_TAG, "EXTERNAL")).build());
        order.apply(fill(order).lastQty("4").lastPx("1.5").build());
        Decimal firstAvg = order.avgPx();
        Decimal firstSlippage = order.slippage();
        OrderBase partialReplay = replay(order);

        order.apply(event(order).price("1.3").quantity(order.quantity()).updated());
        order.apply(fill(order).lastQty("6").lastPx("1.5").tradeId("T-SECOND").build());
        OrderBase replayed = replay(order);

        assertThat(firstAvg).isEqualTo(Decimal.parse("1.5"));
        assertThat(firstSlippage).isNull();
        assertThat(partialReplay.price()).isEqualTo(px("0"));
        assertThat(partialReplay.slippage()).isNull();
        assertThat(partialReplay.tags())
                .containsExactly(OrderCore.RECONCILIATION_PRICE_UNKNOWN_TAG, "EXTERNAL");
        assertThat(order.avgPx()).isEqualTo(Decimal.parse("1.5"));
        assertThat(order.filledQty()).isEqualTo(qty("10"));
        assertThat(order.price()).isEqualTo(px("1.3"));
        assertThat(order.slippage()).isEqualTo(Decimal.parse("0.2"));
        assertThat(order.tags()).containsExactly("EXTERNAL");
        assertThat(OrderTestKit.state(replayed)).isEqualTo(OrderTestKit.state(order));
    }

    @Test
    void limitOrderRejectsInvalidUpdateAtomically() {
        OrderBase order = accepted(order(OrderType.LIMIT).instrumentId(BTC_USDT).quantity("10")
                .price("100.00").build());
        expectInvalidUpdate(order, event(order).quantity("10").triggerPrice("95.00"));
    }

    @Test
    void limitSlippageFollowsThePrice() {
        OrderBase order = accepted(order(OrderType.LIMIT).quantity("10").price("1.00").build());
        order.apply(fill(order).lastQty("10").lastPx("1.07").build());
        assertThat(order.slippage()).isEqualTo(Decimal.parse("0.07"));
    }

    // --- Stop-market -------------------------------------------------------------------------

    static OrderTestKit.OrderBuilder stopMarket() {
        return order(OrderType.STOP_MARKET).instrumentId(BTC_USDT).quantity("10")
                .triggerPrice("100.00");
    }

    @Test
    void stopMarketInitialize() {
        Order order = order(OrderType.STOP_MARKET).triggerPrice("0.68000")
                .triggerType(TriggerType.LAST_PRICE).quantity("1").build();

        assertThat(order.triggerPrice()).isEqualTo(px("0.68000"));
        assertThat(order.triggerType()).isEqualTo(TriggerType.LAST_PRICE);
        assertThat(order.price()).isNull();
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(order.isTriggered()).isFalse();
        assertThat(order.filledQty()).isEqualTo(qty("0"));
        assertThat(order.leavesQty()).isEqualTo(qty("1"));
        assertThat(order.displayQty()).isNull();
        assertThat(order.triggerInstrumentId()).isNull();
        assertThat(order.orderListId()).isNull();
    }

    @Test
    void stopMarketDisplay() {
        Order order = order(OrderType.STOP_MARKET).triggerPrice("0.68000")
                .triggerType(TriggerType.LAST_PRICE).quantity("1").build();
        assertThat(order).hasToString("StopMarketOrder(BUY 1 AUD/USD.SIM STOP_MARKET GTC, "
                + "status=INITIALIZED, client_order_id=O-19700101-000000-001-001-1, "
                + "venue_order_id=None, position_id=None, exec_algorithm_id=None, "
                + "exec_spawn_id=None, tags=None)");
    }

    @Test
    void stopMarketOrderUpdate() {
        MutableOrder order = accepted(stopMarket().build());
        order.apply(event(order).triggerPrice("95.00").quantity("5").updated());

        assertThat(order.quantity()).isEqualTo(qty("5"));
        assertThat(order.triggerPrice()).isEqualTo(px("95.00"));
    }

    @Test
    void stopMarketOrderRejectsInvalidUpdateAtomically() {
        OrderBase order = accepted(stopMarket().build());
        expectInvalidUpdate(order, event(order).quantity("10").price("95.00"));
    }

    @Test
    void stopMarketOrderFields() {
        InstrumentId trigger = InstrumentId.parse("ETH-USDT.BINANCE");
        Order order = stopMarket().expireTime(1_234_567_890L).triggerInstrumentId(trigger)
                .build();

        assertThat(order.expireTime()).isEqualTo(1_234_567_890L);
        assertThat(order.triggerInstrumentId()).isEqualTo(trigger);
        assertThat(order.isTriggered()).isFalse();
    }

    @Test
    void stopMarketOrderFromOrderInitialized() {
        OrderInitialized init = stopMarket().triggerType(TriggerType.DEFAULT).build().initEvent();
        StopMarketOrder order = StopMarketOrder.fromInit(init);

        assertThat(order.traderId()).isEqualTo(init.traderId());
        assertThat(order.strategyId()).isEqualTo(init.strategyId());
        assertThat(order.instrumentId()).isEqualTo(init.instrumentId());
        assertThat(order.clientOrderId()).isEqualTo(init.clientOrderId());
        assertThat(order.quantity()).isEqualTo(init.quantity());
        assertThat(order.triggerPrice()).isEqualTo(init.triggerPrice());
        assertThat(order.triggerType()).isEqualTo(init.triggerType());
        assertThat(order.events()).containsExactly(init);
    }

    @Test
    void stopMarketProtectionPriceUpdate() {
        MutableOrder order = accepted(stopMarket().build());
        assertThat(order.price()).isNull();
        assertThat(order.hasPrice()).isFalse();

        order.apply(event(order).quantity("10").protectionPrice(px("95.00")).updated());

        assertThat(order.price()).isEqualTo(px("95.00"));
        assertThat(order.hasPrice()).isTrue();
    }

    @Test
    void stopMarketUpdatePreservesProtectionPriceWhenOmitted() {
        MutableOrder order = accepted(stopMarket().build());
        order.apply(event(order).quantity("10").protectionPrice(px("95.00")).updated());

        order.apply(event(order).quantity("5").triggerPrice("105.00").updated());
        assertThat(order.quantity()).isEqualTo(qty("5"));
        assertThat(order.triggerPrice()).isEqualTo(px("105.00"));
        assertThat(order.price()).isEqualTo(px("95.00"));
        assertThat(order.hasPrice()).isTrue();

        order.apply(event(order).quantity("5").protectionPrice(px("90.00")).updated());
        assertThat(order.price()).isEqualTo(px("90.00"));
    }

    @Test
    void stopMarketSlippageFollowsTheTriggerPrice() {
        OrderBase order = accepted(stopMarket().build());
        order.apply(fill(order).lastQty("10").lastPx("100.50").build());
        assertThat(order.slippage()).isEqualTo(Decimal.parse("0.50"));
    }

    // --- Stop-limit --------------------------------------------------------------------------

    static OrderTestKit.OrderBuilder stopLimit() {
        return order(OrderType.STOP_LIMIT).instrumentId(BTC_USDT).quantity("10")
                .price("100.00").triggerPrice("95.00");
    }

    @Test
    void stopLimitInitialize() {
        Order order = order(OrderType.STOP_LIMIT).triggerPrice("0.68000").price("0.68100")
                .triggerType(TriggerType.LAST_PRICE).quantity("1").build();

        assertThat(order.triggerPrice()).isEqualTo(px("0.68000"));
        assertThat(order.price()).isEqualTo(px("0.68100"));
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTC);
        assertThat(order.isTriggered()).isFalse();
        assertThat(order.filledQty()).isEqualTo(qty("0"));
        assertThat(order.leavesQty()).isEqualTo(qty("1"));
        assertThat(order.displayQty()).isNull();
        assertThat(order.triggerInstrumentId()).isNull();
        assertThat(order.orderListId()).isNull();
        assertThat(order.hasPrice()).isTrue();
    }

    @Test
    void stopLimitOrderUpdate() {
        MutableOrder order = accepted(stopLimit().build());
        order.apply(event(order).price("105.00").triggerPrice("100.00").quantity("5")
                .updated());

        assertThat(order.quantity()).isEqualTo(qty("5"));
        assertThat(order.price()).isEqualTo(px("105.00"));
        assertThat(order.triggerPrice()).isEqualTo(px("100.00"));
    }

    @Test
    void stopLimitOrderFields() {
        InstrumentId trigger = InstrumentId.parse("ETH-USDT.BINANCE");
        Order order = stopLimit().expireTime(1_234_567_890L).postOnly(true).reduceOnly(true)
                .triggerInstrumentId(trigger).build();

        assertThat(order.expireTime()).isEqualTo(1_234_567_890L);
        assertThat(order.isPostOnly()).isTrue();
        assertThat(order.isReduceOnly()).isTrue();
        assertThat(order.triggerInstrumentId()).isEqualTo(trigger);
    }

    @Test
    void stopLimitWouldReduceOnly() {
        Order order = stopLimit().side(OrderSide.SELL).build();

        assertThat(order.wouldReduceOnly(PositionSide.LONG, qty("15"))).isTrue();
        assertThat(order.wouldReduceOnly(PositionSide.SHORT, qty("15"))).isFalse();
        assertThat(order.wouldReduceOnly(PositionSide.LONG, qty("5"))).isFalse();
    }

    @Test
    void stopLimitDisplay() {
        Order order = stopLimit().clientOrderId("ORDER-001").build();
        assertThat(order).hasToString("StopLimitOrder(BUY 10 BTC-USDT.BINANCE STOP_LIMIT @ "
                + "95.00-STOP[DEFAULT] 100.00-LIMIT GTC, status=INITIALIZED, "
                + "client_order_id=ORDER-001, venue_order_id=None, position_id=None, tags=None)");
    }

    @Test
    void stopLimitOrderFromOrderInitialized() {
        OrderInitialized init = stopLimit().postOnly(true).reduceOnly(true)
                .expireTime(1_234_567_890L).displayQty(qty("5")).build().initEvent();
        StopLimitOrder order = StopLimitOrder.fromInit(init);

        assertThat(order.orderSide()).isEqualTo(init.orderSide());
        assertThat(order.quantity()).isEqualTo(init.quantity());
        assertThat(order.price()).isEqualTo(init.price());
        assertThat(order.triggerPrice()).isEqualTo(init.triggerPrice());
        assertThat(order.triggerType()).isEqualTo(init.triggerType());
        assertThat(order.isPostOnly()).isTrue();
        assertThat(order.isReduceOnly()).isTrue();
        assertThat(order.expireTime()).isEqualTo(1_234_567_890L);
        assertThat(order.displayQty()).isEqualTo(qty("5"));
        assertThat(order.events()).containsExactly(init);
    }

    @Test
    void stopLimitSlippageFollowsTheLimitPrice() {
        OrderBase order = accepted(stopLimit().build());
        order.apply(fill(order).lastQty("10").lastPx("100.25").build());
        assertThat(order.slippage()).isEqualTo(Decimal.parse("0.25"));
    }

    // --- Equality ----------------------------------------------------------------------------

    @Test
    void ordersAreEqualByClientOrderId() {
        Order first = market().build();
        Order same = market().quantity("5").build();
        Order otherType = order(OrderType.LIMIT).quantity("5").price("1.0").build();
        Order other = market().clientOrderId(new ClientOrderId("O-OTHER")).build();

        assertThat(first).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(first).isEqualTo(otherType);
        assertThat(first).isNotEqualTo(other);
        assertThat(first).isNotEqualTo(first.clientOrderId());
    }
}
