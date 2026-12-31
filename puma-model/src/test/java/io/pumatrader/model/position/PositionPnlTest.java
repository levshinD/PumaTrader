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

import static io.pumatrader.model.position.PositionTestKit.btcusdBybit;
import static io.pumatrader.model.position.PositionTestKit.btcusdt;
import static io.pumatrader.model.position.PositionTestKit.calculateCommission;
import static io.pumatrader.model.position.PositionTestKit.dec;
import static io.pumatrader.model.position.PositionTestKit.ethusdBybit;
import static io.pumatrader.model.position.PositionTestKit.inverseCryptoOptionBtcDeribit;
import static io.pumatrader.model.position.PositionTestKit.inverseFill;
import static io.pumatrader.model.position.PositionTestKit.money;
import static io.pumatrader.model.position.PositionTestKit.nativeMoney;
import static io.pumatrader.model.position.PositionTestKit.px;
import static io.pumatrader.model.position.PositionTestKit.qty;
import static io.pumatrader.model.position.PositionTestKit.stub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.instruments.CryptoOption;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's position PnL tests: linear and inverse valuation, and the notional value. */
class PositionPnlTest {

    private static MutablePosition open(Instrument instrument, OrderSide side, String quantity,
            String price, String feeRate) {
        Money commission = calculateCommission(instrument, qty(quantity), px(price), feeRate);
        return new MutablePosition(instrument, stub(instrument, side, qty(quantity))
                .positionId("P-123456").lastPx(price).commission(commission).build());
    }

    // ---------------------------------------------------------------------------------------------
    // Linear
    // ---------------------------------------------------------------------------------------------

    @Test
    void calculatePnlIsZeroAtTheOpenPrice() {
        CryptoPerpetual instrument = btcusdt();
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty(12))
                .positionId("P-123456").lastPx("10500.0").build());

        assertThat(position.calculatePnl(dec("10500.0"), dec("10500.0"), qty("100000.0")))
                .isEqualTo(money("0 USDT"));
    }

    @Test
    void calculatePnlForLongPositionWin() {
        Position position = open(btcusdt(), OrderSide.BUY, "12", "10500.0", "0.001");

        assertThat(position.calculatePnl(dec("10500.0"), dec("10510.0"), qty("12.0")))
                .isEqualTo(money("120 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-126 USDT"));
        assertThat(position.unrealizedPnl(px("10510.0"))).isEqualTo(money("120.0 USDT"));
        assertThat(position.totalPnl(px("10510.0"))).isEqualTo(money("-6 USDT"));
        assertThat(position.commissions()).containsExactly(money("126.0 USDT"));
    }

    @Test
    void calculatePnlForLongPositionLoss() {
        Position position = open(btcusdt(), OrderSide.BUY, "12", "10500.0", "0.001");

        assertThat(position.calculatePnl(dec("10500.0"), dec("10480.5"), qty("10.0")))
                .isEqualTo(money("-195 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-126 USDT"));
        assertThat(position.unrealizedPnl(px("10480.50"))).isEqualTo(money("-234.0 USDT"));
        assertThat(position.totalPnl(px("10480.50"))).isEqualTo(money("-360 USDT"));
        assertThat(position.commissions()).containsExactly(money("126.0 USDT"));
    }

    @Test
    void calculatePnlForShortPositionWinning() {
        Position position = open(btcusdt(), OrderSide.SELL, "10.15", "10500.0", "0.001");

        assertThat(position.calculatePnl(dec("10500.0"), dec("10390.0"), qty("10.15")))
                .isEqualTo(money("1116.5 USDT"));
        assertThat(position.unrealizedPnl(px("10390.0"))).isEqualTo(money("1116.5 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-106.575 USDT"));
        assertThat(position.commissions()).containsExactly(money("106.575 USDT"));
        assertThat(position.notionalValue(px("10390.0"))).isEqualTo(money("105458.5 USDT"));
    }

    @Test
    void calculatePnlForShortPositionLoss() {
        Position position = open(btcusdt(), OrderSide.SELL, "10.0", "10500.0", "0.001");

        assertThat(position.calculatePnl(dec("10500.0"), dec("10670.5"), qty("10.0")))
                .isEqualTo(money("-1705 USDT"));
        assertThat(position.unrealizedPnl(px("10670.5"))).isEqualTo(money("-1705 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-105 USDT"));
        assertThat(position.commissions()).containsExactly(money("105 USDT"));
        assertThat(position.notionalValue(px("10670.5"))).isEqualTo(money("106705 USDT"));
    }

    @Test
    void calculateUnrealizedPnlForLong() {
        CryptoPerpetual instrument = btcusdt();
        Money commission = calculateCommission(instrument, qty("2.000000"), px("10500.0"),
                "0.001");
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.BUY,
                qty("2.000000")).tradeId("1").positionId("P-123456").lastPx("10500.00")
                .commission(commission).build());
        position.apply(stub(instrument, OrderSide.BUY, qty("2.000000")).tradeId("2")
                .positionId("P-123456").lastPx("10500.00").commission(commission).build());

        assertThat(position.unrealizedPnl(px("11505.60")))
                .isEqualTo(money("4022.40000000 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-42.00000000 USDT"));
        assertThat(position.commissions()).containsExactly(money("42.00000000 USDT"));
    }

    @Test
    void calculateUnrealizedPnlForShort() {
        Position position = open(btcusdt(), OrderSide.SELL, "5.912000", "10505.60", "0.001");

        assertThat(position.unrealizedPnl(px("10407.15"))).isEqualTo(money("582.03640000 USDT"));
        assertThat(position.realizedPnl()).isEqualTo(money("-62.10910720 USDT"));
        assertThat(position.commissions()).containsExactly(money("62.10910720 USDT"));
    }

    // ---------------------------------------------------------------------------------------------
    // Inverse
    // ---------------------------------------------------------------------------------------------

    @Test
    void calculatePnlForInverse1() {
        Position position = open(btcusdBybit(), OrderSide.SELL, "100000", "10000.0", "0.00075");

        assertThat(position.calculatePnl(dec("10000.0"), dec("11000.0"), qty("100000.0")))
                .isEqualTo(nativeMoney(dec("-10").divide(dec("11")), Currency.BTC));
        assertThat(position.unrealizedPnl(px("11000.0")))
                .isEqualTo(nativeMoney(dec("-10").divide(dec("11")), Currency.BTC));
        assertThat(position.realizedPnl()).isEqualTo(money("-0.00750000 BTC"));
        assertThat(position.notionalValue(px("11000.0")))
                .isEqualTo(nativeMoney(dec("100").divide(dec("11")), Currency.BTC));
    }

    @Test
    void calculatePnlForInverse2() {
        Position position = open(ethusdBybit(), OrderSide.SELL, "100000", "375.95", "0.00075");

        assertThat(position.unrealizedPnl(px("370.00")))
                .isEqualTo(nativeMoney(dec("1190000").divide(dec("278203")), Currency.ETH));
        assertThat(position.notionalValue(px("370.00")))
                .isEqualTo(nativeMoney(dec("10000").divide(dec("37")), Currency.ETH));
    }

    @Test
    void calculateUnrealizedPnlForLongInverse() {
        Position position = open(btcusdBybit(), OrderSide.BUY, "100000", "10500.00", "0.00075");

        assertThat(position.unrealizedPnl(px("11505.60")))
                .isEqualTo(nativeMoney(dec("41900").divide(dec("50337")), Currency.BTC));
        assertThat(position.realizedPnl()).isEqualTo(money("-0.00714286 BTC"));
        assertThat(position.commissions()).containsExactly(money("0.00714286 BTC"));
    }

    @Test
    void calculateUnrealizedPnlForShortInverse() {
        Position position = open(btcusdBybit(), OrderSide.SELL, "1250000", "15500.00", "0.00075");

        assertThat(position.unrealizedPnl(px("12506.65")))
                .isEqualTo(nativeMoney(dec("149667500").divide(dec("7754123")), Currency.BTC));
        assertThat(position.realizedPnl()).isEqualTo(money("-0.06048387 BTC"));
        assertThat(position.commissions()).containsExactly(money("0.06048387 BTC"));
    }

    @ParameterizedTest
    @CsvSource({"BUY, SELL, 1", "SELL, BUY, -1"})
    void inverseNettingPnlMatchesHedgingPositions(OrderSide side, OrderSide closingSide,
            String sign) {
        CryptoPerpetual instrument = btcusdBybit();
        MutablePosition netting = new MutablePosition(instrument,
                inverseFill(instrument, "P-1", "T-1", side, "50", "10000.0"));
        netting.apply(inverseFill(instrument, "P-1", "T-2", side, "50", "15000.0"));
        Money unrealized = netting.unrealizedPnl(px("11000.0"));
        netting.apply(inverseFill(instrument, "P-1", "T-3", closingSide, "100", "12000.0"));
        MutablePosition first = new MutablePosition(instrument,
                inverseFill(instrument, "P-2", "T-1", side, "50", "10000.0"));
        MutablePosition second = new MutablePosition(instrument,
                inverseFill(instrument, "P-3", "T-2", side, "50", "15000.0"));
        first.apply(inverseFill(instrument, "P-2", "T-3", closingSide, "50", "12000.0"));
        second.apply(inverseFill(instrument, "P-3", "T-4", closingSide, "50", "12000.0"));

        assertThat(netting.avgPxOpen()).isEqualTo(dec("12000"));
        assertThat(unrealized).isEqualTo(nativeMoney(
                dec(sign).multiply(Decimal.NEGATIVE_ONE).divide(dec("1320")), Currency.BTC));
        assertThat(netting.realizedPnl())
                .isEqualTo(first.realizedPnl().add(second.realizedPnl()));
        assertThat(netting.realizedPnl()).isEqualTo(Money.zero(Currency.BTC));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "10000.0 15000.0|12000",
        "10000.0 15000.0 30000.0|15000",
        "15000.5 15000.5 15000.5|15000.5",
    })
    void inverseAvgPxOpenIsHarmonicMean(String prices, String expected) {
        CryptoPerpetual instrument = btcusdBybit();
        List<String> fills = Arrays.asList(prices.split(" ", -1));
        MutablePosition position = new MutablePosition(instrument,
                inverseFill(instrument, "P-1", "T-0", OrderSide.BUY, "50", fills.getFirst()));
        for (int i = 1; i < fills.size(); i++) {
            position.apply(inverseFill(instrument, "P-1", "T-" + i, OrderSide.BUY, "50",
                    fills.get(i)));
        }

        assertThat(position.avgPxOpen()).isEqualTo(dec(expected));
        assertThat(position.costOpen()).isEqualTo(dec(expected).multiply(position.signedQty()));
    }

    @ParameterizedTest
    @CsvSource({"BUY, SELL, 1", "SELL, BUY, -1"})
    void inverseRealizedPnlAfterReduceThenAdd(OrderSide side, OrderSide closingSide,
            String sign) {
        CryptoPerpetual instrument = btcusdBybit();
        MutablePosition position = new MutablePosition(instrument,
                inverseFill(instrument, "P-1", "T-1", side, "50", "10000.0"));
        position.apply(inverseFill(instrument, "P-1", "T-2", closingSide, "20", "12000.0"));
        position.apply(inverseFill(instrument, "P-1", "T-3", side, "30", "15000.0"));
        Decimal avgPxOpen = position.avgPxOpen();
        position.apply(inverseFill(instrument, "P-1", "T-4", closingSide, "60", "11000.0"));

        // Base value opened (50/10000 + 30/15000) less base value closed (20/12000 + 60/11000).
        assertThat(avgPxOpen).isEqualTo(dec("12000"));
        assertThat(position.realizedPnl()).isEqualTo(nativeMoney(
                dec(sign).multiply(Decimal.NEGATIVE_ONE).divide(dec("8250")), Currency.BTC));
        double s = Double.parseDouble(sign);
        assertThat(Math.abs(position.realizedReturn() + s * 4.0 / 231.0)).isLessThan(1e-12);
    }

    @Test
    void inverseCloseRetainsHarmonicAverageWithNonterminatingBasis() {
        CryptoPerpetual instrument = btcusdBybit();
        MutablePosition position = new MutablePosition(instrument,
                inverseFill(instrument, "P-1", "T-1", OrderSide.BUY, "100", "10000.0"));
        position.apply(inverseFill(instrument, "P-1", "T-2", OrderSide.BUY, "60", "15000.0"));
        Decimal average = position.avgPxOpen();

        position.apply(inverseFill(instrument, "P-1", "T-3", OrderSide.SELL, "25", "12000.0"));

        assertThat(position.signedQty()).isEqualTo(dec("135"));
        assertThat(average).isEqualTo(dec("11428.571428571428571428571429"));
        assertThat(position.avgPxOpen()).isEqualTo(average);
        assertThat(position.costOpen()).isEqualTo(dec("1542857.1428571428571428571429"));
        assertThat(position.realizedPnl())
                .isEqualTo(nativeMoney(Decimal.ONE.divide(dec("9600")), Currency.BTC));
        assertThat(Math.abs(position.realizedReturn() - 1.0 / 21.0)).isLessThan(1e-12);
    }

    @ParameterizedTest
    @CsvSource({
        "0.030, 0.001 BTC, 0.003 BTC, 0.00098 BTC",
        "0.000, -0.002 BTC, 0 BTC, -0.00202 BTC",
    })
    void inverseOptionValuesPremiumInBase(String closePx, String expectedUnrealized,
            String expectedNotional, String expectedRealized) {
        CryptoOption option = inverseCryptoOptionBtcDeribit();
        MutablePosition position =
                new MutablePosition(option, stub(option, OrderSide.BUY, qty("10.0"))
                .tradeId("1").lastPx("0.020").commission("0.00001 BTC").build());
        Money unrealized = position.unrealizedPnl(px(closePx));
        Money notional = position.notionalValue(px(closePx));

        position.apply(stub(option, OrderSide.SELL, qty("10.0")).tradeId("2").lastPx(closePx)
                .commission("0.00001 BTC").build());

        assertThat(unrealized).isEqualTo(money(expectedUnrealized));
        assertThat(notional).isEqualTo(money(expectedNotional));
        assertThat(position.realizedPnl()).isEqualTo(money(expectedRealized));
    }

    @Test
    void inverseValuationRejectsNonPositivePrices() {
        CryptoPerpetual instrument = btcusdBybit();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.SELL,
                qty("100000")).positionId("P-ZERO-PRICE").lastPx("10000.0").build());
        Price zero = Price.of(0.0, 1);

        assertThatThrownBy(() -> position.notionalValue(zero))
                .hasMessage("price must be positive for inverse notional valuation");
        assertThatThrownBy(() -> position.calculatePnl(dec("10000.0"), dec("0.0"),
                position.quantity())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> position.unrealizedPnl(zero))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> position.totalPnl(zero))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> position.unrealizedPnl(Price.of(-1.0, 1)))
                .isInstanceOf(IllegalArgumentException.class);

        position.clearBaseCurrencyForTest();

        assertThatThrownBy(() -> position.notionalValue(px("10000.0")))
                .hasMessage("inverse position BTCUSD.BYBIT has no base currency");
        assertThatThrownBy(() -> position.unrealizedPnl(px("10000.0")))
                .hasMessage("inverse position requires base currency");
    }

    @ParameterizedTest
    @CsvSource({"-1, 10000", "10000, -1", "0, 10000", "10000, 0", "0.0000000000000001, 10000"})
    void inverseCalculatePnlRejectsNonPositivePrices(String open, String close) {
        CryptoPerpetual instrument = btcusdBybit();
        MutablePosition position = new MutablePosition(instrument, stub(instrument, OrderSide.SELL,
                qty("100000")).positionId("P-INVERSE-GUARD").lastPx("10000.0").build());

        assertThatThrownBy(() -> position.calculatePnl(dec(open), dec(close),
                position.quantity())).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------------------------------------
    // Realized PnL increments
    // ---------------------------------------------------------------------------------------------

    @Test
    void realizedPnlIncrementCapsAtTheOpenQuantity() {
        CryptoPerpetual instrument = btcusdt();
        MutablePosition position =
                new MutablePosition(instrument, stub(instrument, OrderSide.BUY, qty("2"))
                .lastPx("100.00").commission("0 USDT").build());

        assertThat(position.realizedPnl(px("110.00"), qty("1"))).isEqualTo(money("10 USDT"));
        assertThat(position.realizedPnl(px("110.00"), qty("5"))).isEqualTo(money("20 USDT"));
        assertThat(position.realizedPnl(px("110.00"), Quantity.zero(0)))
                .isEqualTo(Money.zero(Currency.USDT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUY", "SELL"})
    void flatPositionHasNoUnrealizedPnl(OrderSide side) {
        CryptoPerpetual instrument = btcusdt();
        OrderSide closing = side == OrderSide.BUY ? OrderSide.SELL : OrderSide.BUY;
        MutablePosition position = new MutablePosition(instrument, stub(instrument, side, qty("1"))
                .tradeId("1").lastPx("100.00").commission("0 USDT").build());
        position.apply(stub(instrument, closing, qty("1")).tradeId("2").lastPx("120.00")
                .commission("0 USDT").build());

        assertThat(position.unrealizedPnl(px("500.00"))).isEqualTo(Money.zero(Currency.USDT));
        assertThat(position.totalPnl(px("500.00"))).isEqualTo(position.realizedPnl());
    }
}
