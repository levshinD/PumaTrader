// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.common.cache.CacheOrderStubs.audusdSim;
import static io.pumatrader.common.cache.CacheOrderStubs.filled;
import static io.pumatrader.common.cache.CacheOrderStubs.market;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarSpecification;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.instruments.CryptoFuture;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.position.PositionTestKit;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's {@code calculate_unrealized_pnl} tests (the list is in {@code docs/specs/cache.md}).
 *
 * <p>Stand-ins: {@code audusd_sim} is {@link CacheOrderStubs#audusdSim()};
 * {@code futures_contract_es}, a future that allows negative prices, is
 * {@link InstrumentStubs#cryptoFutureBtcusdt()}, so its PnL is in USDT. {@code commodity_gold}
 * (negative prices allowed) and {@code equity_aapl} (not allowed) become a USD future and a USD
 * perpetual with the same terms. Upstream flattens a position by setting its side; these tests
 * close it with an opposite fill.
 */
class CacheUnrealizedPnlTest {

    private final Cache cache = new Cache();
    private final CryptoPerpetual audusd = audusdSim();
    private final InstrumentId id = audusd.id();

    private static MutablePosition open(Instrument instrument, OrderSide side, String quantity,
            String price) {
        Order order = market(instrument, side, quantity);
        return new MutablePosition(instrument, filled(order, instrument).tradeId("T-PNL")
                .positionId("P-PNL").lastPx(price).build());
    }

    private MutablePosition longAudusd() {
        return open(audusd, OrderSide.BUY, "100000", "1.00000");
    }

    private static QuoteTick quote(InstrumentId id, String bid, String ask, long bidSize,
            long askSize, long ts) {
        return new QuoteTick(id, Price.parse(bid), Price.parse(ask), Quantity.of(bidSize),
                Quantity.of(askSize), ts, ts + 1);
    }

    private static QuoteTick quote(InstrumentId id, Price bid, Price ask, long ts) {
        return new QuoteTick(id, bid, ask, Quantity.of(100_000), Quantity.of(100_000), ts,
                ts + 1);
    }

    private static MarkPriceUpdate mark(InstrumentId id, Price price, long ts) {
        return new MarkPriceUpdate(id, price, ts, ts + 1);
    }

    private static TradeTick trade(InstrumentId id, Price price, String tradeId, long ts) {
        return new TradeTick(id, price, Quantity.of(100_000), AggressorSide.BUY,
                new TradeId(tradeId), ts, ts + 1);
    }

    private static BarType barType(InstrumentId id, BarAggregation aggregation,
            PriceType priceType, AggregationSource source) {
        return BarType.of(id, new BarSpecification(1, aggregation, priceType), source);
    }

    private static Bar bar(BarType barType, String open, String high, String low, String close,
            long tsEvent, long tsInit) {
        return new Bar(barType, Price.parse(open), Price.parse(high), Price.parse(low),
                Price.parse(close), Quantity.of(100_000), tsEvent, tsInit);
    }

    private static Money money(String value) {
        return Money.parse(value);
    }

    @Test
    void barSelectionByTsInit() {
        Position position = longAudusd();
        cache.addBar(CacheStubs.bar(barType(id, BarAggregation.MINUTE, PriceType.INDEX,
                AggregationSource.EXTERNAL), 3_660_000_000_000L, "1.20000"));
        assertThat(cache.calculateUnrealizedPnl(position)).isNull();

        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.LAST,
                AggregationSource.INTERNAL), "1.00000", "1.00020", "0.99980", "1.00010",
                3_480_000_000_000L, 3_540_000_000_000L));
        cache.addBar(bar(barType(id, BarAggregation.HOUR, PriceType.LAST,
                AggregationSource.INTERNAL), "1.00000", "1.00060", "0.99950", "1.00050", 0,
                3_600_000_000_000L));

        // The minute bar has the later ts_event, the hour bar the later ts_init, which decides.
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("50.00 USD"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"BUY, 10.00 USD", "SELL, -50.00 USD"})
    void barSelectionEqualCloseTieBreak(OrderSide side, String expected) {
        Position position = open(audusd, side, "100000", "1.00000");
        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.BID,
                AggregationSource.INTERNAL), "1.00010", "1.00020", "1.00000", "1.00010", 60, 60));
        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.ASK,
                AggregationSource.INTERNAL), "1.00050", "1.00060", "1.00040", "1.00050", 60, 60));

        // A long exits on the bid bar, a short on the ask bar.
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money(expected));
    }

    @Test
    void fallsBackToBar() {
        Position position = longAudusd();
        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.LAST,
                AggregationSource.INTERNAL), "1.00000", "1.00040", "0.99990", "1.00025", 1, 2));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));
    }

    @Test
    void fallsBackToMarkPrice() {
        Position position = longAudusd();
        cache.addMarkPrice(mark(id, Price.parse("1.00050"), 1));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("50.00 USD"));
    }

    @Test
    void fallsBackToTrade() {
        Position position = longAudusd();
        cache.addTrade(trade(id, Price.parse("1.00030"), "TR-1", 1));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("30.00 USD"));
    }

    private Position flatAudusd() {
        MutablePosition position = longAudusd();
        Order close = market(audusd, OrderSide.SELL, "100000");
        position.apply(filled(close, audusd).tradeId("T-PNL-FLAT").positionId("P-PNL")
                .lastPx("1.00000").build());
        assertThat(position.isClosed()).isTrue();
        return position;
    }

    @Test
    void forFlatPositionReturnsZero() {
        Position position = flatAudusd();
        cache.addQuote(quote(id, "1.00010", "1.00020", 100_000, 100_000, 1));

        assertThat(cache.calculateUnrealizedPnl(position))
                .isEqualTo(Money.zero(position.settlementCurrency()));
    }

    @Test
    void forFlatPositionWithoutQuotesReturnsZero() {
        Position position = flatAudusd();

        assertThat(cache.calculateUnrealizedPnl(position))
                .isEqualTo(Money.zero(position.settlementCurrency()));
    }

    static Stream<Arguments> nonPositiveSpotQuotes() {
        CryptoFuture commodity = InstrumentStubs.cryptoFutureBtcusdt().toBuilder()
                .instrumentId(InstrumentId.parse("GOLD.SIM"))
                .quoteCurrency(Currency.USD).settlementCurrency(Currency.USD).build();
        CryptoPerpetual equity = PositionTestKit.cryptoPerpetualEthusdt().toBuilder()
                .instrumentId(InstrumentId.parse("AAPL.SIM"))
                .quoteCurrency(Currency.USD).settlementCurrency(Currency.USD).build();
        return Stream.of(false, true).flatMap(cached -> Stream.of(
                Arguments.of("commodity zero", commodity, "0.00", "-10.00 USD", cached),
                Arguments.of("commodity negative", commodity, "-5.00", "-15.00 USD", cached),
                Arguments.of("equity zero", equity, "0.00", "2.00 USD", cached),
                Arguments.of("equity negative", equity, "-5.00", "2.00 USD", cached)));
    }

    @ParameterizedTest(name = "{0}, cached {4}")
    @MethodSource
    void nonPositiveSpotQuotes(String name, Instrument instrument, String bid, String expected,
            boolean cacheInstrument) {
        if (cacheInstrument) {
            cache.addInstrument(instrument);
        }
        MutablePosition position = new MutablePosition(instrument, PositionTestKit.spec(instrument)
                .positionId("P-SPOT").lastQty(Quantity.of(1)).lastPx("10.00")
                .currency(Currency.USD).build());
        cache.addQuote(quote(instrument.id(), bid, "1.00", 10, 20, 1));
        cache.addMarkPrice(mark(instrument.id(), Price.parse("12.00"), 3));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money(expected));
    }

    @Test
    void rejectsNegativeQuoteWhenInstrumentForbidsNegativePrices() {
        cache.addInstrument(audusd);
        Position position = longAudusd();
        cache.addQuote(quote(id, "-1.00000", "-0.99990", 100_000, 100_000, 1));

        assertThat(cache.calculateUnrealizedPnl(position)).isNull();
    }

    @Test
    void skipsEmptyQuoteSideAndFallsBack() {
        Position position = longAudusd();
        cache.addQuote(quote(id, "0.00000", "1.00050", 0, 100_000, 10));
        cache.addMarkPrice(mark(id, Price.parse("1.00025"), 30));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));
    }

    @ParameterizedTest(name = "mark {1}, cached {0}")
    @CsvSource({"false, 0.00000", "false, -1.00000", "true, 0.00000", "true, -1.00000"})
    void skipsNonPositiveMarkForCurrencyPair(boolean cacheInstrument, String markPrice) {
        if (cacheInstrument) {
            cache.addInstrument(audusd);
        }
        Position position = longAudusd();
        cache.addMarkPrice(mark(id, Price.parse(markPrice), 10));
        cache.addTrade(trade(id, Price.parse("1.00030"), "TR-AUDUSD-VAL", 30));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("30.00 USD"));
    }

    @ParameterizedTest(name = "bid {0}")
    @ValueSource(strings = {"0.00000", "-1.00000"})
    void skipsNonPositiveQuoteWithoutCachedInstrument(String bid) {
        Position position = longAudusd();
        cache.addQuote(quote(id, bid, "1.00050", 100_000, 100_000, 10));
        cache.addTrade(trade(id, Price.parse("1.00030"), "TR-AUDUSD-Q-VAL", 30));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("30.00 USD"));
    }

    @Test
    void skipsSentinelPrices() {
        Position position = longAudusd();
        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.LAST,
                AggregationSource.INTERNAL), "1.00000", "1.00040", "0.99990", "1.00025", 10, 20));
        Price undef = Price.UNDEF;
        cache.addBar(new Bar(barType(id, BarAggregation.SECOND, PriceType.LAST,
                AggregationSource.INTERNAL), undef, undef, undef, undef, Quantity.of(100_000), 30,
                40));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));

        cache.addTrade(trade(id, Price.fromRaw(Price.RAW_ERROR, 0), "TR-ERR", 50));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));

        cache.addMarkPrice(mark(id, undef, 70));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));

        cache.addQuote(quote(id, undef, undef, 90));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));

        Price error = Price.fromRaw(Price.RAW_ERROR, 0);
        cache.addQuote(quote(id, error, error, 110));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));
    }

    @Test
    void skipsZeroMarkForInversePositionWithoutCachedInstrument() {
        CryptoPerpetual inverse = InstrumentStubs.btcusdInversePerp();
        Position position = open(inverse, OrderSide.BUY, "100", "50000.0");
        assertThat(position.isInverse()).isTrue();
        cache.addMarkPrice(mark(inverse.id(), Price.parse("0.0"), 10));
        cache.addTrade(trade(inverse.id(), Price.parse("50000.0"), "TR-INV-VAL", 30));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("0.00000000 BTC"));
    }

    @Test
    void sourcePrecedence() {
        Position position = longAudusd();
        cache.addBar(bar(barType(id, BarAggregation.MINUTE, PriceType.LAST,
                AggregationSource.INTERNAL), "1.00000", "1.00040", "0.99990", "1.00025", 1, 2));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("25.00 USD"));

        cache.addTrade(trade(id, Price.parse("1.00030"), "TR-PREC", 1));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("30.00 USD"));

        cache.addMarkPrice(mark(id, Price.parse("1.00050"), 1));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("50.00 USD"));

        cache.addQuote(quote(id, "1.00010", "1.00020", 100_000, 100_000, 1));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("10.00 USD"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"BUY, 10.00 USD", "SELL, -20.00 USD"})
    void usesExitSide(OrderSide side, String expected) {
        Position position = open(audusd, side, "100000", "1.00000");
        cache.addQuote(quote(id, "1.00010", "1.00020", 100_000, 100_000, 1));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money(expected));
    }

    @ParameterizedTest(name = "cached {0}")
    @ValueSource(booleans = {true, false})
    void validZeroAndNegativeQuotesForFuture(boolean cacheInstrument) {
        CryptoFuture future = InstrumentStubs.cryptoFutureBtcusdt();
        if (cacheInstrument) {
            cache.addInstrument(future);
        }
        Position position = open(future, OrderSide.BUY, "1", "10.00");

        cache.addQuote(quote(future.id(), "0.00", "0.01", 10, 10, 1));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("-10.00 USDT"));

        cache.addQuote(quote(future.id(), "-5.00", "-4.99", 10, 10, 3));
        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("-15.00 USDT"));
    }

    @ParameterizedTest(name = "cached {0}")
    @ValueSource(booleans = {true, false})
    void validZeroQuoteForInverseOption(boolean cacheInstrument) {
        Instrument option = PositionTestKit.inverseCryptoOptionBtcDeribit();
        if (cacheInstrument) {
            cache.addInstrument(option);
        }
        Position position = open(option, OrderSide.BUY, "10.0", "0.020");
        assertThat(position.isInverse()).isTrue();

        cache.addQuote(quote(option.id(), "0.000", "0.005", 10, 10, 1));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money("-0.002 BTC"));
    }

    @ParameterizedTest(name = "bid size {0}")
    @CsvSource({"0, 2.00 USDT", "10, -10.00 USDT"})
    void zeroFuturesQuoteRequiresSize(long size, String expected) {
        CryptoFuture future = InstrumentStubs.cryptoFutureBtcusdt();
        MutablePosition position = new MutablePosition(future, PositionTestKit.spec(future)
                .positionId("P-ZERO-SIZE").lastQty(Quantity.of(1)).lastPx("10.00")
                .currency(Currency.USDT).build());
        cache.addQuote(quote(future.id(), "0.00", "1.00", size, 20, 1));
        cache.addMarkPrice(mark(future.id(), Price.parse("12.00"), 3));

        assertThat(cache.calculateUnrealizedPnl(position)).isEqualTo(money(expected));
    }
}
