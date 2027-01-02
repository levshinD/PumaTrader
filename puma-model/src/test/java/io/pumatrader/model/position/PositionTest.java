// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/position.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static io.pumatrader.model.position.PositionTestKit.audusdSim;
import static io.pumatrader.model.position.PositionTestKit.btcusdt;
import static io.pumatrader.model.position.PositionTestKit.calculateCommission;
import static io.pumatrader.model.position.PositionTestKit.dec;
import static io.pumatrader.model.position.PositionTestKit.ethusdt;
import static io.pumatrader.model.position.PositionTestKit.refill;
import static io.pumatrader.model.position.PositionTestKit.money;
import static io.pumatrader.model.position.PositionTestKit.nativeMoney;
import static io.pumatrader.model.position.PositionTestKit.px;
import static io.pumatrader.model.position.PositionTestKit.qty;
import static io.pumatrader.model.position.PositionTestKit.spec;
import static io.pumatrader.model.position.PositionTestKit.state;
import static io.pumatrader.model.position.PositionTestKit.stub;
import static io.pumatrader.model.position.PositionTestKit.stubPositionLong;
import static io.pumatrader.model.position.PositionTestKit.stubPositionShort;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's position tests for opening, adding, reducing, closing and reopening, on linear
 * instruments. PnL valuation tests are in {@link PositionPnlTest}.
 */
class PositionTest {

    private static final Price LAST_1_0005 = px("1.0005");

    // ---------------------------------------------------------------------------------------------
    // Construction and identity
    // ---------------------------------------------------------------------------------------------

    /**
     * {@code test_negative_price_allowance_survives_snapshot_and_serialization}, without the
     * serialization half (phase 6): a position records its instrument's allowance and keeps it as
     * fills apply. A future allows negative prices; a linear perpetual does not.
     */
    @ParameterizedTest
    @CsvSource({"future, true", "perpetual, false", "inverse option, true"})
    void negativePriceAllowanceComesFromTheInstrument(String kind, boolean expected) {
        Instrument instrument = switch (kind) {
            case "future" -> InstrumentStubs.cryptoFutureBtcusdt();
            case "perpetual" -> audusdSim();
            default -> PositionTestKit.inverseCryptoOptionBtcDeribit();
        };
        MutablePosition position = new MutablePosition(instrument,
                stub(instrument, OrderSide.BUY, qty(1)).lastPx("1.0").build());

        assertThat(position.allowsNegativePrice()).isEqualTo(expected);
        assertThat(position.allowsNegativePrice()).isEqualTo(instrument.allowsNegativePrice());

        position.apply(stub(instrument, OrderSide.SELL, qty(1)).lastPx("1.1").tradeId("T-2")
                .build());
        assertThat(position.allowsNegativePrice()).isEqualTo(expected);
    }

    @Test
    void newPositionRejectsMissingPositionId() {
        OrderFilled fill = spec(audusdSim()).build();

        assertThatThrownBy(() -> new MutablePosition(audusdSim(), fill))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`fill.position_id` was None");
    }

    @Test
    void newPositionRejectsInstrumentMismatch() {
        OrderFilled fill = spec().instrumentId("GBP/USD.SIM").positionId("P-1").build();

        assertThatThrownBy(() -> new MutablePosition(audusdSim(), fill))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'instrument.id()' value of AUD/USD.SIM was not equal to"
                        + " 'fill.instrument_id' value of GBP/USD.SIM");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', nullValues = "null", value = {
        "instrument_mismatch|GBP/USD.SIM|P-1|'self.instrument_id' value of AUD/USD.SIM was not"
                + " equal to 'fill.instrument_id' value of GBP/USD.SIM",
        "missing_position_id|AUD/USD.SIM|null|`fill.position_id` was None",
        "position_mismatch|AUD/USD.SIM|P-2|'self.id' value of P-1 was not equal to"
                + " 'fill.position_id' value of P-2",
    })
    void applyRejectsInvalidFillIdentityWithoutMutation(String name, String instrumentId,
            String positionId, String expected) {
        MutablePosition position = new MutablePosition(audusdSim(),
                spec(audusdSim()).tradeId("T-1").positionId("P-1").build());
        List<Object> before = state(position);
        OrderFilled invalid = spec().instrumentId(instrumentId).tradeId("T-2")
                .positionId(positionId).build();

        assertThatThrownBy(() -> position.apply(invalid))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expected);
        assertThat(state(position)).isEqualTo(before);
    }

    @Test
    void applyRejectsDuplicateTradeWithoutMutation() {
        MutablePosition position = new MutablePosition(audusdSim(),
                spec(audusdSim()).tradeId("T-1").positionId("P-1").build());
        List<Object> before = state(position);
        OrderFilled duplicate = spec(audusdSim()).clientOrderId("O-2").tradeId("T-1")
                .positionId("P-1").build();

        assertThatThrownBy(() -> position.apply(duplicate))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`fill.trade_id` already contained in `trade_ids`");
        assertThat(state(position)).isEqualTo(before);
    }

    @Test
    void twoTradesWithSameTradeIdError() {
        OrderFilled fill1 = stub(audusdSim(), OrderSide.BUY, qty(100_000)).clientOrderId("O-1")
                .tradeId("1").lastPx("1.00001").build();
        OrderFilled fill2 = stub(audusdSim(), OrderSide.BUY, qty(100_000)).clientOrderId("O-2")
                .tradeId("1").lastPx("1.00002").build();
        MutablePosition position = new MutablePosition(audusdSim(), fill1);

        assertThatThrownBy(() -> position.apply(fill2))
                .hasMessage("`fill.trade_id` already contained in `trade_ids`");
    }

    @Test
    void commissionOverflowPreservesAllState() {
        OrderFilled opening = spec(audusdSim()).positionId("P-OVERFLOW").lastQty(1).lastPx("1")
                .commission(Money.fromRaw(Money.RAW_MAX, Currency.USD)).build();
        MutablePosition position = new MutablePosition(audusdSim(), opening);
        List<Object> before = state(position);
        OrderFilled next = refill(opening).tradeId("T-OVERFLOW").lastQty(2).lastPx("3")
                .commission(Money.fromDecimalExact(dec("0.000001"), Currency.USD)).build();

        assertThatThrownBy(() -> position.apply(next))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("position commission overflow");
        assertThat(state(position)).isEqualTo(before);
    }

    /**
     * Applying the same event again does nothing. Upstream's {@code try_apply} documents this;
     * its tests reach it only through replay.
     */
    @Test
    void reapplyingTheSameEventIsIgnored() {
        OrderFilled opening = stub(audusdSim(), OrderSide.BUY, qty(100_000)).build();
        MutablePosition position = new MutablePosition(audusdSim(), opening);
        List<Object> before = state(position);

        assertThat(position.apply(opening)).isEqualTo(MutablePosition.FillOutcome.IGNORED);
        assertThat(state(position)).isEqualTo(before);
    }

    /** A trade from an earlier cycle, delivered again after a reopen, is ignored. */
    @Test
    void tradeFromEarlierCycleIsIgnored() {
        OrderFilled open = stub(audusdSim(), OrderSide.BUY, qty(100_000)).tradeId("T-1").build();
        OrderFilled close = stub(audusdSim(), OrderSide.SELL, qty(100_000)).tradeId("T-2").build();
        OrderFilled reopen = stub(audusdSim(), OrderSide.BUY, qty(50_000)).tradeId("T-3").build();
        MutablePosition position = new MutablePosition(audusdSim(), open);
        position.apply(close);
        position.apply(reopen);
        List<Object> before = state(position);

        assertThat(position.apply(refill(open).build()))
                .isEqualTo(MutablePosition.FillOutcome.IGNORED);
        assertThat(state(position)).isEqualTo(before);
    }

    /**
     * Upstream restates the open average for a second fill of the same order and trade at a new
     * price. Restatements are not ported, so the fill is refused and the position is unchanged.
     */
    @Test
    void priceRestatementIsRefusedWithoutMutation() {
        OrderFilled opening = spec(audusdSim()).positionId("P-1").lastPx("1.00001").build();
        MutablePosition position = new MutablePosition(audusdSim(), opening);
        List<Object> before = state(position);

        assertThatThrownBy(() -> position.apply(refill(opening).lastPx("1.00002").build()))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("trade_id 1");
        assertThat(state(position)).isEqualTo(before);
    }

    @Test
    void positionEqualityIsById() {
        Position a = stubPositionLong();
        Position b = stubPositionShort();

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a).isNotEqualTo(new MutablePosition(audusdSim(),
                stub(audusdSim(), OrderSide.BUY, qty(1)).positionId("2").build()));
    }

    @Test
    void longDisplay() {
        assertThat(stubPositionLong()).hasToString("Position(LONG 1 AUD/USD.SIM, id=1)");
    }

    @Test
    void shortDisplay() {
        assertThat(stubPositionShort()).hasToString("Position(SHORT 1 AUD/USD.SIM, id=1)");
    }

    @Test
    void idAccessorsDeduplicateAndSort() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled fill1 = spec(instrument).clientOrderId("O-2").venueOrderId("V-2")
                .tradeId("T-3").lastQty(10).positionId("P-IDS").ts(1).build();
        OrderFilled fill2 = spec(instrument).clientOrderId("O-1").venueOrderId("V-1")
                .tradeId("T-1").lastQty(10).positionId("P-IDS").ts(2).build();
        OrderFilled fill3 = spec(instrument).clientOrderId("O-1").venueOrderId("V-1")
                .tradeId("T-2").lastQty(10).positionId("P-IDS").ts(3).build();
        MutablePosition position = new MutablePosition(instrument, fill1);
        position.apply(fill2);
        position.apply(fill3);

        assertThat(position.clientOrderIds())
                .containsExactly(new ClientOrderId("O-1"), new ClientOrderId("O-2"));
        assertThat(position.venueOrderIds())
                .containsExactly(new VenueOrderId("V-1"), new VenueOrderId("V-2"));
        assertThat(position.tradeIds()).containsExactly(new TradeId("T-1"), new TradeId("T-2"),
                new TradeId("T-3"));
        assertThat(position.lastTradeId()).isEqualTo(new TradeId("T-2"));
        assertThat(position.lastEvent()).isEqualTo(fill3);
    }

    // ---------------------------------------------------------------------------------------------
    // Opening
    // ---------------------------------------------------------------------------------------------

    @Test
    void filledWithBuyOrder() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument,
                stub(instrument, OrderSide.BUY, qty(100_000)).lastPx("1.00001").build());

        assertThat(position.symbol()).isEqualTo(instrument.id().symbol());
        assertThat(position.venue()).isEqualTo(instrument.id().venue());
        assertThat(position.closingOrderSide()).isEqualTo(OrderSide.SELL);
        assertThat(position.isOppositeSide(OrderSide.BUY)).isFalse();
        assertThat(position.closingOrderId()).isNull();
        assertThat(position.quantity()).isEqualTo(qty(100_000));
        assertThat(position.peakQty()).isEqualTo(qty(100_000));
        assertThat(position.sizePrecision()).isZero();
        assertThat(position.signedQty()).isEqualTo(dec("100000.0"));
        assertThat(position.entry()).isEqualTo(OrderSide.BUY);
        assertThat(position.side()).isEqualTo(PositionSide.LONG);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.durationNs()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.00001"));
        assertThat(position.eventCount()).isEqualTo(1);
        assertThat(position.id()).isEqualTo(new PositionId("1"));
        assertThat(position.events()).hasSize(1);
        assertThat(position.isLong()).isTrue();
        assertThat(position.isShort()).isFalse();
        assertThat(position.isOpen()).isTrue();
        assertThat(position.isClosed()).isFalse();
        assertThat(position.realizedReturn()).isZero();
        assertThat(position.realizedPnl()).isEqualTo(money("-2.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("49.0 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("47.0 USD"));
        assertThat(position.commissions()).containsExactly(money("2.0 USD"));
        assertThat(position).hasToString("Position(LONG 100_000 AUD/USD.SIM, id=1)");
    }

    @Test
    void filledWithSellOrder() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument,
                stub(instrument, OrderSide.SELL, qty(100_000)).lastPx("1.00001").build());
        Price last = px("1.00050");

        assertThat(position.closingOrderSide()).isEqualTo(OrderSide.BUY);
        assertThat(position.isOppositeSide(OrderSide.SELL)).isFalse();
        assertThat(position.closingOrderId()).isNull();
        assertThat(position.quantity()).isEqualTo(qty(100_000));
        assertThat(position.peakQty()).isEqualTo(qty(100_000));
        assertThat(position.signedQty()).isEqualTo(dec("-100000.0"));
        assertThat(position.entry()).isEqualTo(OrderSide.SELL);
        assertThat(position.side()).isEqualTo(PositionSide.SHORT);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.00001"));
        assertThat(position.eventCount()).isEqualTo(1);
        assertThat(position.isLong()).isFalse();
        assertThat(position.isShort()).isTrue();
        assertThat(position.isOpen()).isTrue();
        assertThat(position.isClosed()).isFalse();
        assertThat(position.realizedReturn()).isZero();
        assertThat(position.realizedPnl()).isEqualTo(money("-2.0 USD"));
        assertThat(position.unrealizedPnl(last)).isEqualTo(money("-49.0 USD"));
        assertThat(position.totalPnl(last)).isEqualTo(money("-51.0 USD"));
        assertThat(position.commissions()).containsExactly(money("2.0 USD"));
        assertThat(position).hasToString("Position(SHORT 100_000 AUD/USD.SIM, id=1)");
    }

    @Test
    void partialFillsWithBuyOrder() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).lastPx("1.00001").lastQty(50_000).build());
        Price last = px("1.00048");

        assertThat(position.quantity()).isEqualTo(qty(50_000));
        assertThat(position.peakQty()).isEqualTo(qty(50_000));
        assertThat(position.side()).isEqualTo(PositionSide.LONG);
        assertThat(position.signedQty()).isEqualTo(dec("50000.0"));
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.00001"));
        assertThat(position.eventCount()).isEqualTo(1);
        assertThat(position.isOpen()).isTrue();
        assertThat(position.realizedReturn()).isZero();
        assertThat(position.realizedPnl()).isEqualTo(money("-2.0 USD"));
        assertThat(position.unrealizedPnl(last)).isEqualTo(money("23.5 USD"));
        assertThat(position.totalPnl(last)).isEqualTo(money("21.5 USD"));
        assertThat(position.commissions()).containsExactly(money("2.0 USD"));
        assertThat(position).hasToString("Position(LONG 50_000 AUD/USD.SIM, id=1)");
    }

    @Test
    void partialFillsWithTwoSellOrders() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled fill1 = stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("1")
                .lastPx("1.00001").lastQty(50_000).build();
        OrderFilled fill2 = stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("2")
                .lastPx("1.00002").lastQty(50_000).build();
        MutablePosition position = new MutablePosition(instrument, fill1);
        position.apply(fill2);

        assertThat(position.quantity()).isEqualTo(qty(100_000));
        assertThat(position.peakQty()).isEqualTo(qty(100_000));
        assertThat(position.side()).isEqualTo(PositionSide.SHORT);
        assertThat(position.signedQty()).isEqualTo(dec("-100000.0"));
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.000015"));
        assertThat(position.eventCount()).isEqualTo(2);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.isShort()).isTrue();
        assertThat(position.isOpen()).isTrue();
        assertThat(position.realizedReturn()).isZero();
        assertThat(position.realizedPnl()).isEqualTo(money("-4.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("-48.5 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("-52.5 USD"));
        assertThat(position.commissions()).containsExactly(money("4.0 USD"));
    }

    @Test
    void appliesFillsWithNegativePrices() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled fill1 = stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("1")
                .lastPx("-5.00000").lastQty(50_000).build();
        OrderFilled fill2 = stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("2")
                .lastPx("-7.00000").lastQty(50_000).build();
        MutablePosition position = new MutablePosition(instrument, fill1);
        position.apply(fill2);

        assertThat(position.quantity()).isEqualTo(qty(100_000));
        assertThat(position.signedQty()).isEqualTo(dec("100000.0"));
        assertThat(position.side()).isEqualTo(PositionSide.LONG);
        // (50_000 × −5 + 50_000 × −7) / 100_000 = −6.0
        assertThat(position.avgPxOpen()).isEqualTo(dec("-6.0"));
    }

    @ParameterizedTest
    @CsvSource({"BUY, 25", "SELL, -25"})
    void signedQtyForEquity(OrderSide side, String expected) {
        CryptoPerpetual instrument = audusdSim();
        Money commission = calculateCommission(instrument, qty(25), px("1.0"), "0.00002");
        MutablePosition position = new MutablePosition(instrument, stub(instrument, side, qty(25))
                .positionId("P-123456").commission(commission).build());

        assertThat(position.signedQty()).isEqualTo(dec(expected));
    }

    @Test
    void commissionNone() {
        MutablePosition position = new MutablePosition(audusdSim(), spec().positionId("1").build());

        assertThat(position.realizedPnl()).isEqualTo(money("0 USD"));
    }

    @Test
    void commissionZero() {
        MutablePosition position = new MutablePosition(audusdSim(),
                spec().positionId("1").commission("0 USD").build());

        assertThat(position.realizedPnl()).isEqualTo(money("0 USD"));
    }

    @Test
    void commissionsKeepFirstSeenCurrencyOrder() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(100_000))
                .tradeId("t1").lastPx("1.00001").commission("1.0 USD").build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("t2")
                .lastPx("1.00001").commission("2.0 USDT").build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("t3")
                .lastPx("1.00001").commission("0.5 USD").build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("t4")
                .lastPx("1.00001").commission("0.0001 BTC").build());

        // USD first and accumulated in place, then USDT, then BTC.
        assertThat(position.commissions()).containsExactly(money("1.5 USD"), money("2.0 USDT"),
                money("0.0001 BTC"));
    }

    @Test
    void highPrecisionInstrumentKeepsFillPrecision() {
        CryptoPerpetual instrument = PositionTestKit.cryptoPerpetualEthusdt();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty("1.123456789")).lastPx("2345.123456789").commission("0.1 USDT").build());

        assertThat(position.avgPxOpen()).isEqualTo(dec("2345.123456789"));
        assertThat(position.sizePrecision()).isEqualTo(instrument.sizePrecision());
        assertThat(position.quantity().precision()).isEqualTo((byte) 9);
        assertThat(position.quantity().asDecimal()).isEqualTo(dec("1.123456789"));
        assertThat(position.signedQty()).isEqualTo(dec("1.123456789"));
    }

    @Test
    void smallCommissionIsKept() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(100))
                .lastPx("1.00001").commission(Money.of(0.01, Currency.USD)).build());

        assertThat(position.commissions()).hasSize(1);
        assertThat(position.commissions().getFirst().isPositive()).isTrue();
        assertThat(position.realizedPnl().isNegative()).isTrue();
    }

    @Test
    void extremePricesArePreserved() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition small =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(100_000))
                .lastPx("0.00001").commission((Money) null).build());
        MutablePosition large =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(100))
                .lastPx("99999.99999").commission((Money) null).build());

        assertThat(small.avgPxOpen()).isEqualTo(dec("0.00001"));
        assertThat(small.unrealizedPnl(px("0.00002")).isPositive()).isTrue();
        assertThat(large.avgPxOpen()).isEqualTo(dec("99999.99999"));
    }

    @Test
    void manyFillsAccumulateExactly() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(1000))
                .tradeId("1").lastPx("1.00000").lastQty(10).commission("0.01 USD").build());
        for (int i = 2; i <= 100; i++) {
            String price = String.format("%.5f", 1.0 + i * 0.00001);
            position.apply(stub(instrument, OrderSide.BUY, qty(1000)).tradeId(String.valueOf(i))
                    .lastPx(price).lastQty(10).commission("0.01 USD").build());
        }

        assertThat(position.events()).hasSize(100);
        assertThat(position.quantity()).isEqualTo(qty(1000));
        assertThat(position.commissions()).containsExactly(money("1.00 USD"));
        assertThat(position.avgPxOpen()).isGreaterThan(dec("1.0")).isLessThan(dec("1.001"));
    }

    // ---------------------------------------------------------------------------------------------
    // Closing and reopening
    // ---------------------------------------------------------------------------------------------

    /**
     * Upstream's closing fill carries position ID {@code T1}, which its {@code apply} (unlike
     * {@code try_apply}) does not check. This port checks identity on every fill, so the closing
     * fill carries the position's ID.
     */
    @Test
    void filledWithBuyOrderThenSellOrder() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(150_000)).tradeId("1").positionId("P-1").lastPx("1.00001")
                .ts(1_000_000_000).build());
        OrderFilled fill2 = spec(instrument).venueOrderId("2").tradeId("2").side(OrderSide.SELL)
                .lastQty(150_000).lastPx("1.00011").ts(2_000_000_000).positionId("P-1")
                .commission("0.0 USD").build();
        position.apply(fill2);

        assertThat(position.isOppositeSide(fill2.orderSide())).isTrue();
        assertThat(position.quantity()).isEqualTo(Quantity.zero(instrument.pricePrecision()));
        assertThat(position.signedQty()).isEqualTo(Decimal.ZERO);
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.tsOpened()).isEqualTo(1_000_000_000L);
        assertThat(position.tsClosed()).isEqualTo(2_000_000_000L);
        assertThat(position.durationNs()).isEqualTo(1_000_000_000L);
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.00001"));
        assertThat(position.avgPxClose()).isEqualTo(dec("1.00011"));
        assertThat(position.isLong()).isFalse();
        assertThat(position.isShort()).isFalse();
        assertThat(position.isOpen()).isFalse();
        assertThat(position.isClosed()).isTrue();
        assertThat(position.closingOrderSide()).isNull();
        assertThat(position.realizedReturn()).isEqualTo((1.00011 - 1.00001) / 1.00001);
        assertThat(position.realizedPnl()).isEqualTo(money("13.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("0 USD"));
        assertThat(position.commissions()).containsExactly(money("2 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("13 USD"));
        assertThat(position).hasToString("Position(FLAT AUD/USD.SIM, id=P-1)");
    }

    @Test
    void filledWithSellOrderThenBuyOrder() {
        CryptoPerpetual instrument = audusdSim();
        String positionId = "P-19700101-000000-001-001-1";
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.SELL,
                qty(100_000)).positionId(positionId).lastPx("1.0").build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("1")
                .positionId(positionId).lastPx("1.00001").lastQty(50_000).build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("2")
                .positionId(positionId).lastPx("1.00003").lastQty(50_000).build());

        assertThat(position.quantity()).isEqualTo(Quantity.zero(instrument.pricePrecision()));
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.0"));
        assertThat(position.events()).hasSize(3);
        assertThat(position.tsClosed()).isZero();
        assertThat(position.avgPxClose()).isEqualTo(dec("1.00002"));
        assertThat(position.isClosed()).isTrue();
        assertThat(position.commissions()).containsExactly(money("6.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("0 USD"));
        assertThat(position.realizedPnl()).isEqualTo(money("-8.0 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("-8.0 USD"));
        assertThat(position)
                .hasToString("Position(FLAT AUD/USD.SIM, id=P-19700101-000000-001-001-1)");
    }

    @Test
    void filledWithNoChange() {
        CryptoPerpetual instrument = audusdSim();
        String positionId = "P-19700101-000000-001-001-1";
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).tradeId("1").positionId(positionId).lastPx("1.0").build());
        position.apply(stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("2")
                .positionId(positionId).lastPx("1.0").build());

        assertThat(position.quantity()).isEqualTo(Quantity.zero(instrument.pricePrecision()));
        assertThat(position.closingOrderSide()).isNull();
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.0"));
        assertThat(position.events()).hasSize(2);
        assertThat(position.tradeIds()).containsExactly(new TradeId("1"), new TradeId("2"));
        assertThat(position.tsClosed()).isZero();
        assertThat(position.avgPxClose()).isEqualTo(dec("1.0"));
        assertThat(position.isClosed()).isTrue();
        assertThat(position.commissions()).containsExactly(money("4.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("0 USD"));
        assertThat(position.realizedPnl()).isEqualTo(money("-4.0 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("-4.0 USD"));
        assertThat(position)
                .hasToString("Position(FLAT AUD/USD.SIM, id=P-19700101-000000-001-001-1)");
    }

    @Test
    void longWithMultipleFilledOrders() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).tradeId("1").positionId("P-123456").lastPx("1.0").build());
        position.apply(stub(instrument, OrderSide.BUY, qty(100_000)).tradeId("2")
                .positionId("P-123456").lastPx("1.00001").build());
        position.apply(stub(instrument, OrderSide.SELL, qty(200_000)).tradeId("3")
                .positionId("P-123456").lastPx("1.0001").build());

        assertThat(position.quantity()).isEqualTo(Quantity.zero(instrument.pricePrecision()));
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.tsOpened()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.000005"));
        assertThat(position.events()).hasSize(3);
        assertThat(position.tsClosed()).isZero();
        assertThat(position.avgPxClose()).isEqualTo(dec("1.0001"));
        assertThat(position.isClosed()).isTrue();
        assertThat(position.commissions()).containsExactly(money("6.0 USD"));
        assertThat(position.realizedPnl()).isEqualTo(money("13.0 USD"));
        assertThat(position.unrealizedPnl(LAST_1_0005)).isEqualTo(money("0 USD"));
        assertThat(position.totalPnl(LAST_1_0005)).isEqualTo(money("13 USD"));
        assertThat(position).hasToString("Position(FLAT AUD/USD.SIM, id=P-123456)");
    }

    @Test
    void pnlCalculationFromTradingTechnologiesExample() {
        CryptoPerpetual instrument = ethusdt();
        String rate = "0.0001";
        MutablePosition position =
                new MutablePosition(instrument, ttFill(instrument, "1", OrderSide.BUY, 12,
                "100.0", rate));

        position.apply(ttFill(instrument, "2", OrderSide.BUY, 17, "99.0", rate));
        assertThat(position.quantity()).isEqualTo(qty(29));
        assertThat(position.realizedPnl()).isEqualTo(money("-0.28830000 USDT"));
        assertThat(position.avgPxOpen()).isEqualTo(dec("2883").divide(dec("29")));

        position.apply(ttFill(instrument, "3", OrderSide.SELL, 9, "101.0", rate));
        assertThat(position.quantity()).isEqualTo(qty(20));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("251877").divide(dec("18125")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("2883").divide(dec("29")));

        position.apply(ttFill(instrument, "4", OrderSide.SELL, 4, "105.0", rate));
        assertThat(position.quantity()).isEqualTo(qty(16));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("2624463").divide(dec("72500")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("2883").divide(dec("29")));

        position.apply(ttFill(instrument, "5", OrderSide.BUY, 3, "103.0", rate));
        assertThat(position.quantity()).isEqualTo(qty(19));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("10488891").divide(dec("290000")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("99.98003629764065335753176043"));
        assertThat(position).hasToString("Position(LONG 19.00000 ETHUSDT.BINANCE, id=P-123456)");
    }

    private static OrderFilled ttFill(CryptoPerpetual instrument, String tradeId, OrderSide side,
            long quantity, String price, String rate) {
        Money commission = calculateCommission(instrument, qty(quantity), px(price), rate);
        return stub(instrument, side, qty(quantity)).tradeId(tradeId).positionId("P-123456")
                .lastPx(price).commission(commission).build();
    }

    @Test
    void realizedPnlWithInterleavedOrderSides() {
        CryptoPerpetual instrument = btcusdt();
        String rate = "0.001";
        String positionId = "P-19700101-000000-001-001-1";
        MutablePosition position = new MutablePosition(instrument,
                interleavedFill(instrument, positionId, "1", OrderSide.BUY, 12, "10000.0", rate));

        position.apply(interleavedFill(instrument, positionId, "2", OrderSide.BUY, 17, "9999.0",
                rate));
        assertThat(position.quantity()).isEqualTo(qty(29));
        assertThat(position.realizedPnl()).isEqualTo(money("-289.98300000 USDT"));
        assertThat(position.avgPxOpen()).isEqualTo(dec("289983").divide(dec("29")));

        position.apply(interleavedFill(instrument, positionId, "3", OrderSide.SELL, 9, "10001.0",
                rate));
        assertThat(position.quantity()).isEqualTo(qty(20));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("-1325721").divide(dec("3625")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("289983").divide(dec("29")));

        position.apply(interleavedFill(instrument, positionId, "4", OrderSide.BUY, 3, "10003.0",
                rate));
        assertThat(position.quantity()).isEqualTo(qty(23));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("-11476029").divide(dec("29000")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("6669921").divide(dec("667")));

        position.apply(interleavedFill(instrument, positionId, "5", OrderSide.SELL, 4, "10005.0",
                rate));
        assertThat(position.quantity()).isEqualTo(qty(19));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(dec("-276986007").divide(dec("667000")), Currency.USDT));
        assertThat(position.avgPxOpen()).isEqualTo(dec("6669921").divide(dec("667")));
        assertThat(position).hasToString(
                "Position(LONG 19.000000 BTCUSDT.BINANCE, id=P-19700101-000000-001-001-1)");
    }

    private static OrderFilled interleavedFill(CryptoPerpetual instrument, String positionId,
            String tradeId, OrderSide side, long quantity, String price, String rate) {
        Money commission = calculateCommission(instrument, qty(quantity), px(price), rate);
        return stub(instrument, side, qty(quantity)).tradeId(tradeId).positionId(positionId)
                .lastPx(price).commission(commission).build();
    }

    @Test
    void closedAndReopened() {
        CryptoPerpetual instrument = audusdSim();
        Money commission1 = calculateCommission(instrument, qty(150_000), px("1.00001"),
                "0.00002");
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(150_000)).tradeId("5").positionId("P-123456").lastPx("1.00001")
                .commission(commission1).ts(1_000_000_000).build());
        OrderFilled fill2 = spec(instrument).venueOrderId("2").tradeId("2").side(OrderSide.SELL)
                .lastQty(150_000).lastPx("1.00011").ts(2_000_000_000).positionId("P-123456")
                .commission("0 USD").build();
        position.apply(fill2);
        OrderFilled fill3 = spec(instrument).venueOrderId("2").tradeId("3").lastQty(150_000)
                .lastPx("1.00012").ts(3_000_000_000L).positionId("P-123456").commission("0 USD")
                .build();
        position.apply(fill3);
        Price last = px("1.0003");

        assertThat(position.isOppositeSide(fill2.orderSide())).isTrue();
        assertThat(position.quantity()).isEqualTo(qty(150_000));
        assertThat(position.peakQty()).isEqualTo(qty(150_000));
        assertThat(position.side()).isEqualTo(PositionSide.LONG);
        assertThat(position.openingOrderId()).isEqualTo(fill3.clientOrderId());
        assertThat(position.closingOrderId()).isNull();
        assertThat(position.tsOpened()).isEqualTo(3_000_000_000L);
        assertThat(position.durationNs()).isZero();
        assertThat(position.avgPxOpen()).isEqualTo(dec("1.00012"));
        assertThat(position.eventCount()).isEqualTo(1);
        assertThat(position.tsClosed()).isNull();
        assertThat(position.avgPxClose()).isNull();
        assertThat(position.isLong()).isTrue();
        assertThat(position.isOpen()).isTrue();
        assertThat(position.isClosed()).isFalse();
        assertThat(position.realizedReturn()).isZero();
        assertThat(position.realizedPnl()).isEqualTo(money("0 USD"));
        assertThat(position.unrealizedPnl(last)).isEqualTo(money("27 USD"));
        assertThat(position.totalPnl(last)).isEqualTo(money("27 USD"));
        assertThat(position.commissions()).containsExactly(money("0 USD"));
        assertThat(position).hasToString("Position(LONG 150_000 AUD/USD.SIM, id=P-123456)");
    }

    @Test
    void signedQtyIsZeroWhenFlat() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).tradeId("1").lastPx("1.00001").build());
        position.apply(stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("2")
                .lastPx("1.00002").build());

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.signedQty()).isEqualTo(Decimal.ZERO);
    }

    @Test
    void signedQtyHasPositionSign() {
        assertThat(stubPositionLong().signedQty().signum()).isPositive();
        assertThat(stubPositionShort().signedQty().signum()).isNegative();
    }

    @Test
    void flatAfterCloseAtFinerPrecisionThanInstrument() {
        CryptoPerpetual instrument = btcusdt();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty("0.123456789")).tradeId("1").lastPx("50000.00").build());
        assertThat(position.side()).isEqualTo(PositionSide.LONG);
        assertThat(position.quantity().isPositive()).isTrue();

        position.apply(stub(instrument, OrderSide.SELL, qty("0.123456789")).tradeId("2")
                .lastPx("50000.00").build());

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.quantity().isZero()).isTrue();
        assertThat(position.signedQty()).isEqualTo(dec("0.0"));
        assertThat(position.isClosed()).isTrue();
    }

    @Test
    void roundTripAtSamePriceRealizesOnlyCommissions() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).tradeId("1").lastPx("1.123456").commission("0.50 USD").build());
        position.apply(stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("2")
                .lastPx("1.123456").commission("0.50 USD").build());

        assertThat(position.isClosed()).isTrue();
        assertThat(position.realizedPnl()).isEqualTo(money("-1.00 USD"));
    }

    @ParameterizedTest
    @CsvSource({"BUY, SELL, 162.50, 176.50, 171.5", "SELL, BUY, 140.00, 126.00, 131.0"})
    void exactCloseAfterPartialFillsPreservesOpenAverage(OrderSide entry, OrderSide exit,
            String firstClosePx, String finalClosePx, String expectedAvgClose) {
        CryptoPerpetual instrument = btcusdt();
        String positionId = "P-PARTIAL-CLOSE";
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, entry, qty("0.7"))
                .clientOrderId("O-OPEN").tradeId("T-OPEN").positionId(positionId)
                .lastPx("151.25").commission("0 USDT").ts(1_000).build());
        position.apply(stub(instrument, exit, qty("0.25")).clientOrderId("O-CLOSE-1")
                .tradeId("T-CLOSE-1").positionId(positionId).lastPx(firstClosePx)
                .commission("0 USDT").ts(1_100).build());
        position.apply(stub(instrument, exit, qty("0.45")).clientOrderId("O-CLOSE-2")
                .tradeId("T-CLOSE-2").positionId(positionId).lastPx(finalClosePx)
                .commission("0 USDT").ts(1_250).build());

        assertThat(position.entry()).isEqualTo(entry);
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.signedQty()).isEqualTo(dec("0.0"));
        assertThat(position.quantity()).isEqualTo(Quantity.zero(6));
        assertThat(position.peakQty()).isEqualTo(qty("0.7"));
        assertThat(position.buyQty()).isEqualTo(qty("0.7"));
        assertThat(position.sellQty()).isEqualTo(qty("0.7"));
        assertThat(position.avgPxOpen()).isEqualTo(dec("151.25"));
        assertThat(position.avgPxClose()).isEqualTo(dec(expectedAvgClose));
        assertThat(position.realizedReturn()).isEqualTo(0.133_884_297_520_661_17);
        assertThat(position.realizedPnl()).isEqualTo(money("14.17500000 USDT"));
        assertThat(position.commissions()).containsExactly(money("0 USDT"));
        assertThat(position.openingOrderId()).isEqualTo(new ClientOrderId("O-OPEN"));
        assertThat(position.closingOrderId()).isEqualTo(new ClientOrderId("O-CLOSE-2"));
        assertThat(position.tsOpened()).isEqualTo(1_000L);
        assertThat(position.tsLast()).isEqualTo(1_250L);
        assertThat(position.tsClosed()).isEqualTo(1_250L);
        assertThat(position.durationNs()).isEqualTo(250L);
        assertThat(position.eventCount()).isEqualTo(3);
        assertThat(position.isClosed()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "BUY, SELL, 140.00, 126.00, SHORT, -0.000001",
        "SELL, BUY, 162.50, 176.50, LONG, 0.000001",
    })
    void trueReversalUsesFillPrice(OrderSide entry, OrderSide exit, String firstClosePx,
            String reversalPx, PositionSide expectedSide, String expectedSignedQty) {
        CryptoPerpetual instrument = btcusdt();
        String positionId = "P-REVERSAL";
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, entry, qty("0.7"))
                .clientOrderId("O-REVERSAL-OPEN").tradeId("T-REVERSAL-OPEN")
                .positionId(positionId).lastPx("151.25").commission("0 USDT").ts(2_000).build());
        position.apply(stub(instrument, exit, qty("0.25")).clientOrderId("O-REVERSAL-CLOSE")
                .tradeId("T-REVERSAL-CLOSE").positionId(positionId).lastPx(firstClosePx)
                .commission("0 USDT").ts(2_050).build());
        position.apply(stub(instrument, exit, qty("0.450001")).clientOrderId("O-REVERSAL")
                .tradeId("T-REVERSAL").positionId(positionId).lastPx(reversalPx)
                .commission("0 USDT").ts(2_100).build());

        assertThat(position.entry()).isEqualTo(exit);
        assertThat(position.side()).isEqualTo(expectedSide);
        assertThat(position.signedQty()).isEqualTo(dec(expectedSignedQty));
        assertThat(position.quantity()).isEqualTo(qty("0.000001"));
        assertThat(position.peakQty()).isEqualTo(qty("0.7"));
        assertThat(position.avgPxOpen()).isEqualTo(px(reversalPx).asDecimal());
        assertThat(position.realizedPnl()).isEqualTo(money("-14.17500000 USDT"));
        assertThat(position.commissions()).containsExactly(money("0 USDT"));
        assertThat(position.openingOrderId()).isEqualTo(new ClientOrderId("O-REVERSAL-OPEN"));
        assertThat(position.closingOrderId()).isNull();
        assertThat(position.tsOpened()).isEqualTo(2_000L);
        assertThat(position.tsLast()).isEqualTo(2_100L);
        assertThat(position.tsClosed()).isNull();
        assertThat(position.durationNs()).isZero();
        assertThat(position.eventCount()).isEqualTo(3);
        assertThat(position.isOpen()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "BUY, SELL, 100.00, 110.00, 120.00, SHORT, 110.00, 90.00, 95.0, 0.20833333333333334",
        "SELL, BUY, 120.00, 110.00, 100.00, LONG, 110.00, 130.00, 125.0, 0.25",
    })
    void reversalStartsNewCloseEpisode(OrderSide entry, OrderSide exit, String openPx,
            String firstClosePx, String reversalPx, PositionSide expectedSide,
            String newFirstClosePx, String newFinalClosePx, String expectedAvgClose,
            double expectedReturn) {
        CryptoPerpetual instrument = btcusdt();
        String positionId = "P-REVERSAL-EPISODE";
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, entry, qty("10"))
                .clientOrderId("O-OPEN").tradeId("T-OPEN").positionId(positionId).lastPx(openPx)
                .commission("1 USDT").ts(3_000).build());
        position.apply(stub(instrument, exit, qty("4")).clientOrderId("O-CLOSE")
                .tradeId("T-CLOSE").positionId(positionId).lastPx(firstClosePx)
                .commission("1 USDT").ts(3_100).build());
        position.apply(stub(instrument, exit, qty("8")).clientOrderId("O-REVERSE")
                .tradeId("T-REVERSE").positionId(positionId).lastPx(reversalPx)
                .commission("1 USDT").ts(3_200).build());

        assertThat(position.side()).isEqualTo(expectedSide);
        assertThat(position.quantity()).isEqualTo(qty("2"));
        assertThat(position.avgPxOpen()).isEqualTo(px(reversalPx).asDecimal());
        assertThat(position.avgPxClose()).isNull();
        assertThat(position.realizedReturn()).isZero();
        if (expectedSide == PositionSide.LONG) {
            assertThat(position.buyQty()).isEqualTo(qty("2"));
            assertThat(position.sellQty()).isEqualTo(qty("0"));
        } else {
            assertThat(position.buyQty()).isEqualTo(qty("0"));
            assertThat(position.sellQty()).isEqualTo(qty("2"));
        }
        assertThat(position.realizedPnl()).isEqualTo(money("157 USDT"));

        position.apply(stub(instrument, entry, qty("0.5")).clientOrderId("O-NEW-CLOSE-1")
                .tradeId("T-NEW-CLOSE-1").positionId(positionId).lastPx(newFirstClosePx)
                .commission("1 USDT").ts(3_300).build());
        position.apply(stub(instrument, entry, qty("1.5")).clientOrderId("O-NEW-CLOSE-2")
                .tradeId("T-NEW-CLOSE-2").positionId(positionId).lastPx(newFinalClosePx)
                .commission("1 USDT").ts(3_400).build());

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.quantity()).isEqualTo(Quantity.zero(6));
        assertThat(position.buyQty()).isEqualTo(qty("2"));
        assertThat(position.sellQty()).isEqualTo(qty("2"));
        assertThat(position.avgPxClose()).isEqualTo(dec(expectedAvgClose));
        assertThat(position.realizedReturn()).isEqualTo(expectedReturn);
        assertThat(position.realizedPnl()).isEqualTo(money("205 USDT"));
        assertThat(position.commissions()).containsExactly(money("5 USDT"));
    }

    @Test
    void closeBeforeOpenClampsDuration() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled closing = stub(instrument, OrderSide.SELL, qty(100_000)).tradeId("CLOSE")
                .lastPx("1.00002").commission((Money) null).ts(1_000).build();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty(100_000)).tradeId("OPEN").lastPx("1.00001").commission((Money) null)
                .ts(2_000).build());

        position.apply(closing);

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.tsOpened()).isEqualTo(2_000L);
        assertThat(position.tsClosed()).isEqualTo(1_000L);
        assertThat(position.durationNs()).isZero();
        assertThat(position.closingOrderId()).isEqualTo(closing.clientOrderId());
    }

    /**
     * Upstream calls the private {@code handle_order_fill} on an edited position. Through the
     * public API: a zero-quantity fill is refused, and a first fill sets the open average and
     * cost.
     */
    @Test
    void zeroQuantityFillIsRefusedAndFirstFillSetsBasis() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled zero = stub(instrument, OrderSide.BUY, Quantity.zero(0)).build();

        assertThatThrownBy(() -> new MutablePosition(instrument, zero))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("fill quantity must be positive");

        MutablePosition position = new MutablePosition(instrument,
                stub(instrument, OrderSide.BUY, qty(5)).lastPx("2").build());
        assertThat(position.avgPxOpen()).isEqualTo(dec("2"));
        assertThat(position.costOpen()).isEqualTo(dec("10"));
    }

    @Test
    void calculateReturnWithZeroOpenPrice() {
        MutablePosition position = stubPositionLong();

        assertThat(position.calculateReturn(Decimal.ZERO, dec("1.5"))).isZero();
        assertThat(position.calculateReturn(dec("2"), dec("3"))).isEqualTo(0.5);
    }

    // ---------------------------------------------------------------------------------------------
    // Decimal accounting
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"0 USD, 10.60 USD", "0.01 USD, 10.59 USD"})
    void acceptsResidualPnlOnClose(String commission, String expected) {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled opening = spec(instrument).positionId("P-RESIDUAL-CLOSE").lastQty(5)
                .lastPx("1.00000").commission("0 USD").build();
        MutablePosition position = new MutablePosition(instrument, opening);
        position.apply(refill(opening).tradeId("T-ADD").side(OrderSide.BUY).lastQty(10)
                .lastPx("0.60000").build());
        position.apply(refill(opening).tradeId("T-REDUCE-1").side(OrderSide.SELL).lastQty(1)
                .lastPx("10.00000").build());
        position.apply(refill(opening).tradeId("T-REDUCE-2").side(OrderSide.SELL).lastQty(5)
                .lastPx("1.00000").build());
        position.apply(refill(opening).tradeId("T-ADD-2").side(OrderSide.BUY).lastQty(1)
                .lastPx("0.60000").build());
        OrderFilled closing = refill(opening).tradeId("T-CLOSE").side(OrderSide.SELL).lastQty(10)
                .lastPx("0.72000").commission(commission).build();

        Money realized = position.realizedPnl(closing.lastPx(), closing.lastQty());
        Money total = position.totalPnl(closing.lastPx());
        position.apply(closing);

        assertThat(realized).isEqualTo(Money.zero(Currency.USD));
        assertThat(total).isEqualTo(money("10.60 USD"));
        assertThat(position.realizedPnl()).isEqualTo(money(expected));
        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(position.quantity()).isEqualTo(qty(0));
        assertThat(position.costOpen()).isEqualTo(Decimal.ZERO);
        assertThat(position.realizedPnlRemainder()).isEqualTo(Decimal.ZERO);
    }

    @Test
    void decimalIntermediatePnlAcceptsRepeatingAverage() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled opening = spec(instrument).positionId("P-REPEATING-PNL").lastQty(100_000)
                .lastPx("1.00001").commission("0 USD").build();
        MutablePosition position = new MutablePosition(instrument, opening);
        position.apply(refill(opening).tradeId("T-ADD").lastQty(23_457).lastPx("1.00004").build());

        Money pnl = position.calculatePnl(position.avgPxOpen(), dec("1.00005"),
                position.quantity());
        Money unchanged = position.calculatePnl(position.avgPxOpen(), position.avgPxOpen(),
                position.quantity());

        assertThat(position.avgPxOpen()).isEqualTo(dec("1.0000157000413099297731193857"));
        assertThat(pnl).isEqualTo(Money.fromDecimalExact(dec("4.23457"), Currency.USD));
        assertThat(unchanged).isEqualTo(Money.zero(Currency.USD));
    }

    @ParameterizedTest
    @CsvSource({"BUY, 0.1234, 0.1235", "SELL, 0.1235, 0.1234"})
    void preservesMicroFeesAndProfit(OrderSide side, String openingPx, String closingPx) {
        CryptoPerpetual instrument = audusdSim();
        Money microFee = Money.fromDecimalExact(dec("0.000001"), Currency.USD);
        OrderFilled opening = spec(instrument).positionId("P-MICRO").side(side).lastQty("0.01")
                .lastPx(openingPx).commission(microFee).build();
        MutablePosition position = new MutablePosition(instrument, opening);
        assertThat(position.realizedPnl().asDecimal()).isEqualTo(dec("-0.000001"));
        OrderFilled closing = spec(instrument).positionId(position.id())
                .clientOrderId("O-CLOSE-MICRO").tradeId("T-CLOSE-MICRO")
                .side(side == OrderSide.BUY ? OrderSide.SELL : OrderSide.BUY).lastQty("0.01")
                .lastPx(closingPx).commission("0 USD").build();
        MutablePosition withoutFee = new MutablePosition(instrument,
                refill(opening).eventId(opening.eventId()).commission("0 USD").build());

        withoutFee.apply(closing);
        position.apply(closing);

        assertThat(withoutFee.realizedPnl().asDecimal()).isEqualTo(dec("0.000001"));
        assertThat(position.realizedPnl().asDecimal()).isEqualTo(Decimal.ZERO);
        assertThat(position.signedQty()).isEqualTo(Decimal.ZERO);
        assertThat(position.commissions()).containsExactly(microFee);
    }
}
