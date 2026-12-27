// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/trade.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TradeTickTest {

    static TradeTick trade() {
        return new TradeTick(InstrumentId.parse("EURUSD.SIM"), Price.parse("1.0500"),
                Quantity.parse("100000"), AggressorSide.BUY, new TradeId("T-001"),
                1_000_000_000L, 2_000_000_000L);
    }

    private static TradeTick withPrice(TradeTick t, Price price) {
        return new TradeTick(t.instrumentId(), price, t.size(), t.aggressorSide(), t.tradeId(),
                t.tsEvent(), t.tsInit());
    }

    @Test
    void tradeTickNew() {
        TradeTick trade = trade();

        assertThat(trade.instrumentId()).isEqualTo(InstrumentId.parse("EURUSD.SIM"));
        assertThat(trade.price()).isEqualTo(Price.parse("1.0500"));
        assertThat(trade.size()).isEqualTo(Quantity.parse("100000"));
        assertThat(trade.aggressorSide()).isEqualTo(AggressorSide.BUY);
        assertThat(trade.tradeId()).isEqualTo(new TradeId("T-001"));
        assertThat(trade.tsEvent()).isEqualTo(1_000_000_000L);
        assertThat(trade.tsInit()).isEqualTo(2_000_000_000L);
    }

    @Test
    void newCheckedValid() {
        TradeTick trade = new TradeTick(InstrumentId.parse("GBPUSD.SIM"), Price.parse("1.2500"),
                Quantity.parse("50000"), AggressorSide.SELL, new TradeId("T-002"), 500_000_000L,
                1_500_000_000L);

        assertThat(trade.instrumentId()).isEqualTo(InstrumentId.parse("GBPUSD.SIM"));
        assertThat(trade.price()).isEqualTo(Price.parse("1.2500"));
        assertThat(trade.aggressorSide()).isEqualTo(AggressorSide.SELL);
    }

    @Test
    void zeroSizeThrows() {
        assertThatThrownBy(() -> new TradeTick(InstrumentId.parse("ETH-USDT-SWAP.OKX"),
                Price.parse("10000.00"), Quantity.of(0), AggressorSide.BUY,
                new TradeId("123456789"), 0, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Quantity` for 'size' not positive, was 0");
    }

    @ParameterizedTest
    @EnumSource(AggressorSide.class)
    void differentAggressorSides(AggressorSide side) {
        TradeTick trade = new TradeTick(InstrumentId.parse("TEST.SIM"), Price.parse("100.00"),
                Quantity.parse("1000"), side, new TradeId("T-TEST"), 1_000_000_000L,
                2_000_000_000L);

        assertThat(trade.aggressorSide()).isEqualTo(side);
    }

    @Test
    void equalityAndHash() {
        TradeTick trade1 = trade();
        TradeTick trade2 = trade();
        TradeTick trade3 = new TradeTick(trade1.instrumentId(), trade1.price(),
                Quantity.parse("80000"), trade1.aggressorSide(), trade1.tradeId(),
                trade1.tsEvent(), trade1.tsInit());

        assertThat(trade1).isEqualTo(trade2).hasSameHashCodeAs(trade2);
        assertThat(trade1).isNotEqualTo(trade3);
        assertThat(trade1.hashCode()).isNotEqualTo(withPrice(trade1, Price.parse("1.0501")).hashCode());
    }

    @Test
    void hasTsInit() {
        Data data = trade();

        assertThat(data.tsInit()).isEqualTo(2_000_000_000L);
    }

    @Test
    void display() {
        assertThat(trade()).hasToString("EURUSD.SIM,1.0500,100000,BUY,T-001,1000000000");
    }

    @Test
    void zeroPrice() {
        TradeTick trade = new TradeTick(InstrumentId.parse("TEST.SIM"), Price.parse("0.0000"),
                Quantity.parse("1000.0000"), AggressorSide.BUY, new TradeId("T-ZERO"), 0, 0);

        assertThat(trade.price().isZero()).isTrue();
    }

    @Test
    void maxValues() {
        TradeTick trade = new TradeTick(InstrumentId.parse("TEST.SIM"), Price.parse("999999.9999"),
                Quantity.parse("999999999.9999"), AggressorSide.BUY, new TradeId("T-MAX"),
                Long.MAX_VALUE, Long.MAX_VALUE);

        assertThat(trade.toString()).endsWith(",9223372036854775807");
    }

    @Test
    void differentTradeIds() {
        TradeTick trade1 = new TradeTick(InstrumentId.parse("TEST.SIM"), Price.parse("100.00"),
                Quantity.parse("1000"), AggressorSide.BUY, new TradeId("TRADE-123"),
                1_000_000_000L, 2_000_000_000L);
        TradeTick trade2 = new TradeTick(InstrumentId.parse("TEST.SIM"), Price.parse("100.00"),
                Quantity.parse("1000"), AggressorSide.BUY, new TradeId("TRADE-456"),
                1_000_000_000L, 2_000_000_000L);

        assertThat(trade1.tradeId()).isNotEqualTo(trade2.tradeId());
        assertThat(trade1).isNotEqualTo(trade2);
    }

    @Test
    void toStringOfStub() {
        TradeTick trade = new TradeTick(InstrumentId.parse("ETHUSDT-PERP.BINANCE"),
                Price.parse("10000.0000"), Quantity.parse("1.00000000"), AggressorSide.BUY,
                new TradeId("123456789"), 0, 1);

        assertThat(trade).hasToString("ETHUSDT-PERP.BINANCE,10000.0000,1.00000000,BUY,123456789,0");
    }

    /** strum's serializations: {@code BUYER} and {@code SELLER} parse, and display as BUY and SELL. */
    @Test
    void aggressorSideParsesStrumAliases() {
        assertThat(AggressorSide.parse("BUYER")).isEqualTo(AggressorSide.BUY);
        assertThat(AggressorSide.parse("seller")).isEqualTo(AggressorSide.SELL);
        assertThat(AggressorSide.parse("buy")).isEqualTo(AggressorSide.BUY);
        assertThat(AggressorSide.parse("NO_AGGRESSOR")).isEqualTo(AggressorSide.NO_AGGRESSOR);
        assertThat(AggressorSide.BUY).hasToString("BUY");
        assertThatThrownBy(() -> AggressorSide.parse("BUYERS"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
