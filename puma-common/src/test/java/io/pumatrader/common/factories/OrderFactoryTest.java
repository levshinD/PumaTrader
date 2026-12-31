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

import io.pumatrader.common.cache.Cache;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.orders.LimitOrder;
import io.pumatrader.model.orders.MarketOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.orders.StopLimitOrder;
import io.pumatrader.model.orders.StopMarketOrder;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's {@code OrderFactory} tests for IDs, counts, single orders and lists, and those marked
 * as added. The skipped tests are in {@code docs/specs/kernel.md}, step 7b.
 */
class OrderFactoryTest {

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

    private static OrderListId listId(String value) {
        return new OrderListId(value);
    }

    // --- IDs and counts -------------------------------------------------------------------------

    @Test
    void identity() {
        assertThat(factory.traderId()).isEqualTo(new TraderId("TRADER-001"));
        assertThat(factory.strategyId()).isEqualTo(new StrategyId("EMACross-001"));
    }

    @Test
    void generateClientOrderId() {
        assertThat(factory.generateClientOrderId())
                .isEqualTo(id("O-19700101-000000-001-001-1"));
    }

    @Test
    void generateOrderListId() {
        assertThat(factory.generateOrderListId())
                .isEqualTo(listId("OL-19700101-000000-001-001-1"));
    }

    @Test
    void setClientOrderIdCount() {
        factory.setClientOrderIdCount(10);

        assertThat(factory.generateClientOrderId())
                .isEqualTo(id("O-19700101-000000-001-001-11"));
    }

    @Test
    void setOrderListIdCount() {
        factory.setOrderListIdCount(10);

        assertThat(factory.generateOrderListId())
                .isEqualTo(listId("OL-19700101-000000-001-001-11"));
    }

    @Test
    void reset() {
        factory.generateOrderListId();
        factory.generateClientOrderId();
        factory.reset();

        assertThat(factory.generateClientOrderId())
                .isEqualTo(id("O-19700101-000000-001-001-1"));
        assertThat(factory.generateOrderListId())
                .isEqualTo(listId("OL-19700101-000000-001-001-1"));
    }

    @ParameterizedTest
    @CsvSource({
        "EMACross-001, 001-001-1 001-001-2, 2",
        "EMACross-001, 001-001-3 001-001-10 001-001-9, 10",
        "EXTERNAL, 001-001-4, 4",
        "EMACross-002, 001-002-5 002-001-6 001-0011-7, 0"
    })
    void restoreIdCountsContinuesFromHighestCachedSequence(
            StrategyId strategyId, String suffixes, long expected) {
        Cache cache = new Cache();
        for (String suffix : suffixes.split(" ", -1)) {
            ClientOrderId orderId = id("O-19700101-000000-" + suffix);
            OrderListId orderListId = listId("OL-19700101-000000-" + suffix);
            cache.addOrder(OrderTestKit.market().strategyId(strategyId).clientOrderId(orderId)
                    .orderListId(orderListId).quantity("1").build(), null, null, false);
            cache.addOrderList(new OrderList(orderListId, OrderTestKit.AUDUSD_SIM, strategyId,
                    List.of(orderId), 0));
        }

        factory.restoreIdCounts(cache);

        assertThat(factory.clientOrderIdCount()).isEqualTo(expected);
        assertThat(factory.orderListIdCount()).isEqualTo(expected);
        assertThat(factory.generateClientOrderId())
                .isEqualTo(id("O-19700101-000000-001-001-" + (expected + 1)));
        assertThat(factory.generateOrderListId())
                .isEqualTo(listId("OL-19700101-000000-001-001-" + (expected + 1)));
    }

    @Test
    void restoreIdCountsNeverLowersCounts() {
        factory.setClientOrderIdCount(7);
        factory.setOrderListIdCount(9);

        factory.restoreIdCounts(new Cache());

        assertThat(factory.clientOrderIdCount()).isEqualTo(7);
        assertThat(factory.orderListIdCount()).isEqualTo(9);
    }

    @Test
    void generateClientOrderIdWithUuids() {
        assertThat(factory(true, true).generateClientOrderId().value()).hasSize(36).contains("-");
    }

    @Test
    void generateClientOrderIdWithHyphensRemoved() {
        assertThat(factory(false, false).generateClientOrderId())
                .isEqualTo(id("O197001010000000010011"));
    }

    @Test
    void generateClientOrderIdWithUuidsAndHyphensRemoved() {
        assertThat(factory(true, false).generateClientOrderId().value())
                .hasSize(32)
                .doesNotContain("-");
    }

    // --- Orders ---------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"true, false", "false, true"})
    void marketOrder(boolean reduceOnly, boolean quoteQuantity) {
        Order order = factory.market(BTCUSDT, OrderSide.BUY, QTY)
                .timeInForce(TimeInForce.IOC)
                .reduceOnly(reduceOnly)
                .quoteQuantity(quoteQuantity)
                .tags(List.of("entry"))
                .build();

        assertThat(order).isInstanceOf(MarketOrder.class);
        assertThat(order.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(order.orderSide()).isEqualTo(OrderSide.BUY);
        assertThat(order.quantity()).isEqualTo(QTY);
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.IOC);
        assertThat(order.isReduceOnly()).isEqualTo(reduceOnly);
        assertThat(order.isQuoteQuantity()).isEqualTo(quoteQuantity);
        assertThat(order.execAlgorithmId()).isNull();
        assertThat(order.execAlgorithmParams()).isNull();
        assertThat(order.execSpawnId()).isNull();
        assertThat(order.tags()).containsExactly("entry");
        assertThat(order.clientOrderId()).isEqualTo(id("O-19700101-000000-001-001-1"));
        assertThat(order.orderListId()).isNull();
    }

    @Test
    void marketOrderPreservesPrimaryExecAlgorithmMetadata() {
        Order order = factory.market(BTCUSDT, OrderSide.BUY, QTY)
                .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execAlgorithmParams(Map.of("interval_secs", "10"))
                .clientOrderId(id("O-PRIMARY"))
                .build();

        assertThat(order.clientOrderId()).isEqualTo(id("O-PRIMARY"));
        assertThat(order.execAlgorithmId()).isEqualTo(new ExecAlgorithmId("TWAP"));
        assertThat(order.execAlgorithmParams()).isEqualTo(Map.of("interval_secs", "10"));
        assertThat(order.execSpawnId()).isEqualTo(id("O-PRIMARY"));
        assertThat(order.isPrimary()).isTrue();
        assertThat(order.isSpawned()).isFalse();
        assertThat(factory.clientOrderIdCount()).isZero();
    }

    @Test
    void limitOrder() {
        Order order = factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("50000.00")).build();

        assertThat(order).isInstanceOf(LimitOrder.class);
        assertThat(order.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(order.orderSide()).isEqualTo(OrderSide.BUY);
        assertThat(order.quantity()).isEqualTo(QTY);
        assertThat(order.price()).isEqualTo(px("50000.00"));
        assertThat(order.clientOrderId()).isEqualTo(id("O-19700101-000000-001-001-1"));
    }

    @Test
    void limitOrderWithPostOnly() {
        assertThat(factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("50000.00"))
                .postOnly(true).build().isPostOnly()).isTrue();
    }

    @Test
    void limitOrderWithDisplayQty() {
        assertThat(factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("50000.00"))
                .displayQty(Quantity.parse("50")).build().displayQty())
                .isEqualTo(Quantity.parse("50"));
    }

    @Test
    void stopMarketOrder() {
        Order order = factory.stopMarket(BTCUSDT, OrderSide.SELL, QTY, px("45000.00"))
                .triggerType(TriggerType.LAST_PRICE)
                .build();

        assertThat(order).isInstanceOf(StopMarketOrder.class);
        assertThat(order.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(order.orderSide()).isEqualTo(OrderSide.SELL);
        assertThat(order.quantity()).isEqualTo(QTY);
        assertThat(order.triggerPrice()).isEqualTo(px("45000.00"));
        assertThat(order.triggerType()).isEqualTo(TriggerType.LAST_PRICE);
    }

    @Test
    void stopLimitOrder() {
        Order order = factory
                .stopLimit(BTCUSDT, OrderSide.SELL, QTY, px("45100.00"), px("45000.00"))
                .triggerType(TriggerType.LAST_PRICE)
                .build();

        assertThat(order).isInstanceOf(StopLimitOrder.class);
        assertThat(order.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(order.orderSide()).isEqualTo(OrderSide.SELL);
        assertThat(order.quantity()).isEqualTo(QTY);
        assertThat(order.price()).isEqualTo(px("45100.00"));
        assertThat(order.triggerPrice()).isEqualTo(px("45000.00"));
        assertThat(order.triggerType()).isEqualTo(TriggerType.LAST_PRICE);
    }

    // --- Lists ----------------------------------------------------------------------------------

    /** Upstream's {@code ..._panics_on_mixed_venues}; also, nothing changes. */
    @Test
    void createListRefusesMixedVenues() {
        Order binance = factory.market(BTCUSDT, OrderSide.BUY, QTY).build();
        Order bybit = factory
                .market(InstrumentId.parse("BTCUSDT.BYBIT"), OrderSide.BUY, QTY).build();

        assertThatThrownBy(() -> factory.createList(List.of(binance, bybit), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("share the same venue");
        assertThat(factory.orderListIdCount()).isZero();
        assertThat(binance.orderListId()).isNull();
    }

    @Test
    void createListFromPlainOrders() {
        Order entry = factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("50000.00")).build();
        Order stop = factory.stopMarket(BTCUSDT, OrderSide.SELL, QTY, px("45000.00")).build();

        OrderList list = factory.createList(List.of(entry, stop), 5);

        assertThat(list.id()).isEqualTo(listId("OL-19700101-000000-001-001-1"));
        assertThat(list.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(list.strategyId()).isEqualTo(factory.strategyId());
        assertThat(list.clientOrderIds())
                .containsExactly(entry.clientOrderId(), stop.clientOrderId());
        assertThat(list.tsInit()).isEqualTo(5);
        for (Order order : List.<Order>of(entry, stop)) {
            assertThat(order.orderListId()).isEqualTo(list.id());
            assertThat(order.initEvent().orderListId()).isEqualTo(list.id());
        }
    }

    // --- Added ----------------------------------------------------------------------------------

    @Test
    void createListRefusesNoOrders() {
        assertThatThrownBy(() -> factory.createList(List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("non-empty orders");
        assertThat(factory.orderListIdCount()).isZero();
    }

    @Test
    void defaults() {
        clock.setTime(1_000_000_005L);
        for (Order order : List.<Order>of(
                factory.market(BTCUSDT, OrderSide.BUY, QTY).build(),
                factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("1.00")).build(),
                factory.stopMarket(BTCUSDT, OrderSide.BUY, QTY, px("2.00")).build(),
                factory.stopLimit(BTCUSDT, OrderSide.BUY, QTY, px("1.00"), px("2.00")).build())) {
            assertThat(order.traderId()).isEqualTo(factory.traderId());
            assertThat(order.strategyId()).isEqualTo(factory.strategyId());
            assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTC);
            assertThat(order.isPostOnly()).isFalse();
            assertThat(order.isReduceOnly()).isFalse();
            assertThat(order.isQuoteQuantity()).isFalse();
            assertThat(order.expireTime()).isNull();
            assertThat(order.contingencyType()).isNull();
            assertThat(order.tags()).isNull();
            assertThat(order.tsInit()).isEqualTo(1_000_000_005L);
            assertThat(order.triggerType()).isEqualTo(
                    order.triggerPrice() == null ? null : TriggerType.DEFAULT);
        }
    }

    @Test
    void restingOptions() {
        long expiry = 1_700_000_000_000_000_000L;
        InstrumentId index = InstrumentId.parse("BTC-INDEX.BINANCE");
        Order order = factory
                .stopLimit(BTCUSDT, OrderSide.SELL, QTY, px("1.00"), px("2.00"))
                .timeInForce(TimeInForce.GTD)
                .expireTime(expiry)
                .postOnly(true)
                .reduceOnly(true)
                .displayQty(Quantity.parse("10"))
                .emulationTrigger(TriggerType.BID_ASK)
                .triggerInstrumentId(index)
                .tags(List.of("A", "B"))
                .build();

        assertThat(order.orderType()).isEqualTo(OrderType.STOP_LIMIT);
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTD);
        assertThat(order.expireTime()).isEqualTo(expiry);
        assertThat(order.isPostOnly()).isTrue();
        assertThat(order.isReduceOnly()).isTrue();
        assertThat(order.displayQty()).isEqualTo(Quantity.parse("10"));
        assertThat(order.emulationTrigger()).isEqualTo(TriggerType.BID_ASK);
        assertThat(order.triggerInstrumentId()).isEqualTo(index);
        assertThat(order.tags()).containsExactly("A", "B");
    }

    @Test
    void refusedOrdersUseUpTheirIds() {
        assertThatThrownBy(() -> factory.market(BTCUSDT, OrderSide.BUY, QTY)
                .timeInForce(TimeInForce.GTD).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("GTD not supported for Market orders");
        assertThatThrownBy(() -> factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("1.00"))
                .timeInForce(TimeInForce.GTD).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("`expire_time` is required for `GTD` order");
        assertThatThrownBy(() -> factory
                .stopMarket(BTCUSDT, OrderSide.BUY, Quantity.parse("0"), px("1.00")).build())
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(factory.market(BTCUSDT, OrderSide.BUY, QTY).build().clientOrderId())
                .isEqualTo(id("O-19700101-000000-001-001-4"));
    }

    @Test
    void sameSeedGivesTheSameOrders() {
        OrderFactory other = factory(false, true);

        for (int i = 0; i < 3; i++) {
            assertThat(factory.market(BTCUSDT, OrderSide.BUY, QTY).build().initEvent())
                    .isEqualTo(other.market(BTCUSDT, OrderSide.BUY, QTY).build().initEvent());
        }
    }

    @Test
    void aBuilderBuiltTwiceGivesTwoOrders() {
        LimitOrderBuilder builder = factory.limit(BTCUSDT, OrderSide.BUY, QTY, px("1.00"));

        Order first = builder.execAlgorithmId(new ExecAlgorithmId("TWAP")).build();
        Order second = builder.postOnly(true).build();

        assertThat(second.clientOrderId()).isNotEqualTo(first.clientOrderId());
        assertThat(second.initId()).isNotEqualTo(first.initId());
        assertThat(second.execSpawnId()).isEqualTo(second.clientOrderId());
        assertThat(first.isPostOnly()).isFalse();
    }
}
