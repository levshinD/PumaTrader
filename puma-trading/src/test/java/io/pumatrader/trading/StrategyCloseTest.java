// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.trading.StrategyFixture.BTCUSDT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.SubmitOrder;
import io.pumatrader.core.Params;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.PositionTestKit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's {@code test_close_positions_retains_fee_dust}, and added tests. */
class StrategyCloseTest {

    private static final CryptoPerpetual INSTRUMENT =
            InstrumentStubs.testInstrument(px("0.01"), qty("0.50"));

    private final StrategyFixture fx = new StrategyFixture();
    private final TestStrategy strategy = fx.strategy();

    private MutablePosition open(String id, OrderSide side, String quantity) {
        var position = new MutablePosition(INSTRUMENT, PositionTestKit.spec(INSTRUMENT)
                .strategyId("TEST-001").clientOrderId("O-" + id).positionId(id).tradeId("T-" + id)
                .side(side).lastQty(quantity).lastPx("10000.00").build());
        fx.cache.addPositionWithoutOrder(position, OmsType.HEDGING);
        return position;
    }

    private Order closingOrder(int index) {
        return fx.cache.tryOrder(((SubmitOrder) fx.risk.get(index)).clientOrderId());
    }

    /** The single and all cases, with a quantity off the increment in place of a spot fee. */
    @ParameterizedTest
    @CsvSource({"true, 0.75, 0.50", "false, 0.75, 0.50", "true, 0.49, ", "false, 0.49, ",
        "true, 1.00, 1.00"})
    void theQuantityIsRoundedDown(boolean single, String quantity, String expected) {
        fx.cache.addInstrument(INSTRUMENT);
        MutablePosition position = open("P-1", OrderSide.BUY, quantity);

        if (single) {
            strategy.closePosition(position);
        } else {
            strategy.closeAllPositions(INSTRUMENT.id(), null, CloseOptions.DEFAULT);
        }

        if (expected == null) {
            assertThat(fx.risk).isEmpty();
            assertThat(fx.logged(LogLevel.WARN)).containsExactly("Cannot close TEST.VENUE "
                    + "position: quantity 0.49 is below the size increment");
        } else {
            assertThat(fx.risk).singleElement().isInstanceOfSatisfying(SubmitOrder.class,
                    sent -> assertThat(sent.positionId()).isEqualTo(position.id()));
            Order order = closingOrder(0);
            assertThat(order.orderType()).isEqualTo(OrderType.MARKET);
            assertThat(order.quantity()).isEqualTo(qty(expected));
            assertThat(order.orderSide()).isEqualTo(OrderSide.SELL);
            assertThat(order.isReduceOnly()).isTrue();
            assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTC);
        }
        assertThat(position.quantity()).isEqualTo(qty(quantity));
    }

    /** Added: each option reaches the order or the command. */
    @Test
    void theOptionsAreUsed() {
        fx.cache.addInstrument(INSTRUMENT);
        MutablePosition position = open("P-1", OrderSide.SELL, "1.00");
        ClientId client = new ClientId("CLIENT");
        Params params = Params.builder().put("key", 1).build();

        strategy.closePosition(position, CloseOptions.DEFAULT.withClientId(client)
                .withTags(List.of("EXIT")).withTimeInForce(TimeInForce.IOC).withReduceOnly(false)
                .withQuoteQuantity(true).withParams(params));

        Order order = closingOrder(0);
        assertThat(order.orderSide()).isEqualTo(OrderSide.BUY);
        assertThat(order.tags()).containsExactly("EXIT");
        assertThat(order.timeInForce()).isEqualTo(TimeInForce.IOC);
        assertThat(order.isReduceOnly()).isFalse();
        assertThat(order.isQuoteQuantity()).isTrue();
        assertThat(fx.risk.getFirst().clientId()).isEqualTo(client);
        assertThat(fx.risk.getFirst().params()).isEqualTo(params);
    }

    /** Added. */
    @Test
    void closeAllTakesOneSide() {
        fx.cache.addInstrument(INSTRUMENT);
        open("P-1", OrderSide.BUY, "1.00");
        open("P-2", OrderSide.SELL, "1.50");

        strategy.closeAllPositions(INSTRUMENT.id(), PositionSide.SHORT, CloseOptions.DEFAULT);
        assertThat(fx.risk).hasSize(1);
        assertThat(closingOrder(0).orderSide()).isEqualTo(OrderSide.BUY);
        assertThat(closingOrder(0).quantity()).isEqualTo(qty("1.50"));

        strategy.closeAllPositions(INSTRUMENT.id(), null, CloseOptions.DEFAULT);
        assertThat(fx.risk).hasSize(3);

        strategy.closeAllPositions(BTCUSDT, PositionSide.LONG, CloseOptions.DEFAULT);
        assertThat(fx.risk).hasSize(3);
        assertThat(fx.logged(LogLevel.INFO))
                .contains("No BTCUSDT.BINANCE open LONG positions to close");
    }

    /** Added. */
    @Test
    void theInstrumentMustBeCached() {
        MutablePosition position = open("P-1", OrderSide.BUY, "1.00");

        assertThatThrownBy(() -> strategy.closePosition(position))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot close position: instrument TEST.VENUE is not cached");
    }

    /** Added. */
    @Test
    void aClosedPositionIsLeftAlone() {
        fx.cache.addInstrument(INSTRUMENT);
        MutablePosition position = open("P-1", OrderSide.BUY, "1.00");
        position.apply(PositionTestKit.spec(INSTRUMENT).strategyId("TEST-001")
                .clientOrderId("O-2").positionId("P-1").tradeId("T-2").side(OrderSide.SELL)
                .lastQty("1.00").lastPx("10000.00").build());

        strategy.closePosition(position);

        assertThat(fx.risk).isEmpty();
        assertThat(fx.logged(LogLevel.WARN))
                .containsExactly("Cannot close position (already closed): P-1");
    }
}
