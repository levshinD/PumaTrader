// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/factories/order.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.factories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Upstream's bracket tests for the order types ported so far, and those marked as added. The
 * skipped tests are in {@code docs/specs/kernel.md}, step 7b.
 */
class OrderFactoryBracketTest {

    private static final InstrumentId BTCUSDT = InstrumentId.parse("BTCUSDT.BINANCE");
    private static final Quantity QTY = Quantity.parse("100");

    private final TestClock clock = new TestClock(1);
    private final OrderFactory factory = factory(false, true);

    private OrderFactory factory(boolean useUuids, boolean useHyphens) {
        return new OrderFactory(new TraderId("TRADER-001"), new StrategyId("EMACross-001"), clock,
                UuidSource.seeded(7), useUuids, useHyphens);
    }

    private static Price px(String value) {
        return Price.parse(value);
    }

    private static ClientOrderId id(String value) {
        return new ClientOrderId(value);
    }

    /** A buy bracket with its take-profit at 55000 and its stop-loss at 45000. */
    private BracketBuilder bracket() {
        return factory.bracket(BTCUSDT, OrderSide.BUY, QTY)
                .tpPrice(px("55000.00"))
                .slTriggerPrice(px("45000.00"));
    }

    private BracketBuilder limitBracket() {
        return bracket().entryOrderType(OrderType.LIMIT).entryPrice(px("50000.00"));
    }

    @Test
    void marketEntry() {
        List<Order> orders = bracket().build();

        assertThat(orders).extracting(Order::orderType)
                .containsExactly(OrderType.MARKET, OrderType.STOP_MARKET, OrderType.LIMIT);
        assertThat(orders).extracting(Order::orderSide)
                .containsExactly(OrderSide.BUY, OrderSide.SELL, OrderSide.SELL);
        assertThat(orders).allSatisfy(order -> {
            assertThat(order.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(order.quantity()).isEqualTo(QTY);
        });
        assertThat(orders.get(1).triggerPrice()).isEqualTo(px("45000.00"));
        assertThat(orders.get(2).price()).isEqualTo(px("55000.00"));
    }

    @Test
    void limitEntry() {
        List<Order> orders =
                bracket().entryOrderType(OrderType.LIMIT).entryPrice(px("49000.00")).build();

        assertThat(orders).hasSize(3);
        assertThat(orders.getFirst().price()).isEqualTo(px("49000.00"));
    }

    @Test
    void stopLimitEntry() {
        List<Order> orders = bracket().entryOrderType(OrderType.STOP_LIMIT)
                .entryPrice(px("51500.00")).entryTriggerPrice(px("51000.00")).build();

        assertThat(orders).hasSize(3);
        assertThat(orders.getFirst().triggerPrice()).isEqualTo(px("51000.00"));
        assertThat(orders.getFirst().price()).isEqualTo(px("51500.00"));
        assertThat(orders.getFirst().triggerType()).isEqualTo(TriggerType.DEFAULT);
    }

    @Test
    void sellSide() {
        List<Order> orders = factory.bracket(BTCUSDT, OrderSide.SELL, QTY)
                .entryOrderType(OrderType.LIMIT)
                .entryPrice(px("51000.00"))
                .tpPrice(px("45000.00"))
                .slTriggerPrice(px("55000.00"))
                .build();

        assertThat(orders).extracting(Order::orderSide)
                .containsExactly(OrderSide.SELL, OrderSide.BUY, OrderSide.BUY);
    }

    /** Upstream's {@code ..._sets_contingencies}; also the order in which the IDs are drawn. */
    @Test
    void contingencies() {
        List<Order> orders = limitBracket().build();
        Order entry = orders.get(0);
        Order stop = orders.get(1);
        Order take = orders.get(2);

        assertThat(orders).extracting(Order::clientOrderId).containsExactly(
                id("O-19700101-000000-001-001-1"),
                id("O-19700101-000000-001-001-2"),
                id("O-19700101-000000-001-001-3"));
        assertThat(orders).extracting(order -> String.valueOf(order.orderListId()))
                .containsOnly("OL-19700101-000000-001-001-1");
        assertThat(entry.contingencyType()).isEqualTo(ContingencyType.OTO);
        assertThat(entry.linkedOrderIds())
                .containsExactly(stop.clientOrderId(), take.clientOrderId());
        assertThat(entry.parentOrderId()).isNull();
        assertThat(stop.contingencyType()).isEqualTo(ContingencyType.OUO);
        assertThat(stop.parentOrderId()).isEqualTo(entry.clientOrderId());
        assertThat(stop.linkedOrderIds()).containsExactly(take.clientOrderId());
        assertThat(take.contingencyType()).isEqualTo(ContingencyType.OUO);
        assertThat(take.parentOrderId()).isEqualTo(entry.clientOrderId());
        assertThat(take.linkedOrderIds()).containsExactly(stop.clientOrderId());
    }

    @Test
    void defaultTags() {
        assertThat(bracket().build()).extracting(Order::tags).containsExactly(
                List.of("ENTRY"), List.of("STOP_LOSS"), List.of("TAKE_PROFIT"));
    }

    @Test
    void customTags() {
        List<Order> orders = bracket()
                .entryTags(List.of("ALPHA", "ENTRY-V2"))
                .tpTags(List.of("TP-V2"))
                .slTags(List.of("SL-V2"))
                .build();

        assertThat(orders).extracting(Order::tags).containsExactly(
                List.of("ALPHA", "ENTRY-V2"), List.of("SL-V2"), List.of("TP-V2"));
    }

    @Test
    void customContingencyType() {
        assertThat(bracket().contingencyType(ContingencyType.OCO).build())
                .extracting(Order::contingencyType)
                .containsExactly(ContingencyType.OTO, ContingencyType.OCO, ContingencyType.OCO);
    }

    @Test
    void customClientOrderIds() {
        List<Order> orders = bracket()
                .entryClientOrderId(id("CUSTOM-ENTRY"))
                .tpClientOrderId(id("CUSTOM-TP"))
                .slClientOrderId(id("CUSTOM-SL"))
                .build();

        assertThat(orders).extracting(Order::clientOrderId)
                .containsExactly(id("CUSTOM-ENTRY"), id("CUSTOM-SL"), id("CUSTOM-TP"));
        assertThat(factory.clientOrderIdCount()).isZero();
    }

    @Test
    void reduceOnlyFlags() {
        assertThat(limitBracket().build()).extracting(Order::isReduceOnly)
                .containsExactly(false, true, true);
    }

    @ParameterizedTest
    @CsvSource({"false, true", "true, false", "false, false", "true, true"})
    void reduceOnlyOverrides(boolean tpReduceOnly, boolean slReduceOnly) {
        assertThat(limitBracket().tpReduceOnly(tpReduceOnly).slReduceOnly(slReduceOnly).build())
                .extracting(Order::isReduceOnly)
                .containsExactly(false, slReduceOnly, tpReduceOnly);
    }

    /** Upstream's {@code ..._for_each_tp_order_type}, for the type ported so far. */
    @Test
    void takeProfitReduceOnlyDisabled() {
        assertThat(bracket().tpOrderType(OrderType.LIMIT).tpReduceOnly(false).build())
                .extracting(Order::isReduceOnly)
                .containsExactly(false, true, false);
    }

    /** Upstream's {@code ..._for_each_sl_order_type}, for the type ported so far. */
    @Test
    void stopLossReduceOnlyDisabled() {
        assertThat(bracket().slOrderType(OrderType.STOP_MARKET).slReduceOnly(false).build())
                .extracting(Order::isReduceOnly)
                .containsExactly(false, false, true);
    }

    @Test
    void defaultPostOnly() {
        List<Order> orders = limitBracket().build();

        assertThat(orders.get(0).isPostOnly()).isFalse();
        assertThat(orders.get(2).isPostOnly()).isTrue();
    }

    @Test
    void expireTimeEntryOnly() {
        long expiry = 1_700_000_000_000_000_000L;

        assertThat(limitBracket().timeInForce(TimeInForce.GTD).expireTime(expiry).build())
                .extracting(Order::expireTime)
                .containsExactly(expiry, null, null);
    }

    private static void refused(BracketBuilder builder, String message) {
        assertThatThrownBy(builder::build)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }

    @Test
    void refusesMissingTakeProfitPrice() {
        refused(factory.bracket(BTCUSDT, OrderSide.BUY, QTY).slTriggerPrice(px("45000.00")),
                "`tp_price` is required for a LIMIT take-profit");
    }

    @Test
    void refusesMissingStopLossTriggerPrice() {
        refused(factory.bracket(BTCUSDT, OrderSide.BUY, QTY).tpPrice(px("55000.00")),
                "`sl_trigger_price` is required for a STOP_MARKET stop-loss");
    }

    @Test
    void refusesInvalidEntryOrderType() {
        refused(bracket().entryOrderType(OrderType.MARKET_TO_LIMIT),
                "invalid `entry_order_type`, was MARKET_TO_LIMIT");
    }

    @Test
    void refusesInvalidTakeProfitOrderType() {
        refused(bracket().tpOrderType(OrderType.STOP_MARKET), "invalid `tp_order_type`");
    }

    @Test
    void refusesInvalidStopLossOrderType() {
        refused(bracket().slOrderType(OrderType.LIMIT), "invalid `sl_order_type`");
    }

    // --- Added ----------------------------------------------------------------------------------

    /** Entry types upstream takes but Java has not ported. */
    @ParameterizedTest
    @EnumSource(names = {"MARKET_IF_TOUCHED", "LIMIT_IF_TOUCHED"})
    void entryTypesNotSupportedYet(OrderType type) {
        refused(bracket().entryOrderType(type),
                "`entry_order_type` " + type + " is not supported yet");
    }

    @ParameterizedTest
    @EnumSource(names = {
        "LIMIT_IF_TOUCHED", "MARKET_IF_TOUCHED", "TRAILING_STOP_MARKET", "TRAILING_STOP_LIMIT"
    })
    void takeProfitTypesNotSupportedYet(OrderType type) {
        refused(bracket().tpOrderType(type), "`tp_order_type` " + type + " is not supported yet");
    }

    @Test
    void stopLossTypeNotSupportedYet() {
        refused(bracket().slOrderType(OrderType.TRAILING_STOP_MARKET),
                "`sl_order_type` TRAILING_STOP_MARKET is not supported yet");
    }

    @Test
    void refusesMissingEntryPrices() {
        refused(bracket().entryOrderType(OrderType.LIMIT),
                "`entry_price` is required for a LIMIT entry");
        refused(bracket().entryOrderType(OrderType.STOP_LIMIT),
                "`entry_price` is required for a STOP_LIMIT entry");
        refused(bracket().entryOrderType(OrderType.STOP_LIMIT).entryPrice(px("1.00")),
                "`entry_trigger_price` is required for a STOP_LIMIT entry");
    }

    @Test
    void refusedBracketUsesUpItsIds() {
        refused(bracket().tpOrderType(OrderType.MARKET), "invalid `tp_order_type`");

        assertThat(factory.clientOrderIdCount()).isEqualTo(3);
        assertThat(factory.orderListIdCount()).isEqualTo(1);
    }

    @Test
    void optionsReachTheirOrders() {
        InstrumentId index = InstrumentId.parse("BTC-INDEX.BINANCE");
        List<Order> orders = limitBracket()
                .quoteQuantity(true)
                .emulationTrigger(TriggerType.BID_ASK)
                .triggerInstrumentId(index)
                .timeInForce(TimeInForce.DAY)
                .entryPostOnly(true)
                .entryExecAlgorithmId(new ExecAlgorithmId("E"))
                .entryExecAlgorithmParams(Map.of("k", "e"))
                .tpTimeInForce(TimeInForce.IOC)
                .tpPostOnly(false)
                .tpExecAlgorithmId(new ExecAlgorithmId("T"))
                .tpExecAlgorithmParams(Map.of("k", "t"))
                .slTimeInForce(TimeInForce.FOK)
                .slTriggerType(TriggerType.MARK_PRICE)
                .slExecAlgorithmId(new ExecAlgorithmId("S"))
                .slExecAlgorithmParams(Map.of("k", "s"))
                .build();

        assertThat(orders).allSatisfy(order -> {
            assertThat(order.isQuoteQuantity()).isTrue();
            assertThat(order.emulationTrigger()).isEqualTo(TriggerType.BID_ASK);
            assertThat(order.triggerInstrumentId()).isEqualTo(index);
            assertThat(order.execSpawnId()).isEqualTo(order.clientOrderId());
        });
        assertThat(orders).extracting(Order::timeInForce)
                .containsExactly(TimeInForce.DAY, TimeInForce.FOK, TimeInForce.IOC);
        assertThat(orders).extracting(Order::isPostOnly).containsExactly(true, false, false);
        assertThat(orders).extracting(order -> String.valueOf(order.execAlgorithmId()))
                .containsExactly("E", "S", "T");
        assertThat(orders).extracting(Order::execAlgorithmParams)
                .containsExactly(Map.of("k", "e"), Map.of("k", "s"), Map.of("k", "t"));
        assertThat(orders.get(1).triggerType()).isEqualTo(TriggerType.MARK_PRICE);
    }
}
