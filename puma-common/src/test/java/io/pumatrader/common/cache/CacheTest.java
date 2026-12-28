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

import static io.pumatrader.common.cache.CacheStubs.AUDUSD;
import static io.pumatrader.common.cache.CacheStubs.AUDUSD_SIM;
import static io.pumatrader.common.cache.CacheStubs.bar;
import static io.pumatrader.common.cache.CacheStubs.barWithTs;
import static io.pumatrader.common.cache.CacheStubs.fundingRate;
import static io.pumatrader.common.cache.CacheStubs.fundingRateWithTs;
import static io.pumatrader.common.cache.CacheStubs.indexPriceWithTs;
import static io.pumatrader.common.cache.CacheStubs.markPriceWithTs;
import static io.pumatrader.common.cache.CacheStubs.quote;
import static io.pumatrader.common.cache.CacheStubs.trade;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.CryptoFuture;
import io.pumatrader.model.instruments.CryptoOption;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.LongStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Upstream's cache tests for instruments, currencies, the general store and market data (the
 * list is in {@code docs/specs/cache.md}), then tests of what Java adds: sorted lists, copied
 * bytes and the thread check.
 */
class CacheTest {

    private static final Currency AUD = Currency.fromCode("AUD");

    private final Cache cache = new Cache();

    private static final BarType MINUTE_BID = BarType.parse("AUDUSD.SIM-1-MINUTE-BID-EXTERNAL");
    private static final BarType RENKO = BarType.parse("AUDUSD.SIM-10-RENKO-MID-INTERNAL");

    private static List<Long> tsEvents(@Nullable List<Bar> bars) {
        assertThat(bars).isNotNull();
        return bars.stream().map(Bar::tsEvent).toList();
    }

    // -- General store ---------------------------------------------------------------------------

    @Test
    void addGeneralWhenValue() {
        cache.add("A", new byte[] {0});

        assertThat(cache.get("A")).containsExactly(0);
    }

    @Test
    void getGeneralWhenEmpty() {
        assertThat(cache.get("A")).isNull();
    }

    /** Snapshot keys embed the position ID, so general keys must accept UTF-8. */
    @Test
    void addAndGetGeneralWhenKeyIsNonAscii() {
        String key = "cache://position-snapshots/\u9f99\u867eUSDT-PERP.BINANCE-ALEX-000/0";
        cache.add(key, new byte[] {0});

        assertThat(cache.get(key)).containsExactly(0);
        assertThat(cache.generalKeys()).containsExactly(key);
    }

    // -- Currencies and instruments --------------------------------------------------------------

    @Test
    void currencyWhenEmpty() {
        assertThat(cache.currency("AUD")).isNull();
    }

    @Test
    void currencyWhenSome() {
        cache.addCurrency(AUD);

        assertThat(cache.currency("AUD")).isEqualTo(AUD);
        assertThat(cache.currencies()).containsExactly(AUD);
    }

    @Test
    void tryCurrencyWhenEmpty() {
        assertThatThrownBy(() -> cache.tryCurrency("AUD"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("currency not found in cache: AUD");
    }

    @Test
    void tryCurrencyWhenSome() {
        cache.addCurrency(AUD);

        assertThat(cache.tryCurrency("AUD")).isEqualTo(AUD);
    }

    @Test
    void instrumentWhenEmpty() {
        assertThat(cache.instrument(CacheStubs.btcPerpetual().id())).isNull();
    }

    @Test
    void instrumentWhenSome() {
        CryptoPerpetual perpetual = CacheStubs.btcPerpetual();
        cache.addInstrument(perpetual);

        assertThat(cache.instrument(perpetual.id())).isEqualTo(perpetual);
    }

    @Test
    void tryInstrumentWhenEmpty() {
        assertThatThrownBy(() -> cache.tryInstrument(CacheStubs.btcPerpetual().id()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("instrument not found in cache: BTC-PERPETUAL.DERIBIT");
    }

    @Test
    void tryInstrumentWhenSome() {
        CryptoPerpetual perpetual = CacheStubs.btcPerpetual();
        cache.addInstrument(perpetual);

        assertThat(cache.tryInstrument(perpetual.id())).isEqualTo(perpetual);
    }

    @Test
    void instrumentsWhenEmpty() {
        assertThat(cache.instruments(new Venue("DERIBIT"), null)).isEmpty();
    }

    @Test
    void instrumentsWhenSome() {
        CryptoFuture future = CacheStubs.btcFuture();
        cache.addInstrument(future);

        assertThat(cache.instruments(future.id().venue(), null)).containsExactly(future);
        assertThat(cache.instruments(future.id().venue(), "BTC")).containsExactly(future);
    }

    @Test
    void instrumentsByParentFiltersByClass() {
        CryptoFuture future = CacheStubs.btcFuture();
        CryptoOption put = CacheStubs.btcPut();
        cache.addInstrument(future);
        cache.addInstrument(put);

        assertThat(cache.instrumentsByParent(future.id().venue(), "BTC", InstrumentClass.FUTURE))
                .containsExactly(future);
        assertThat(cache.instrumentsByParent(future.id().venue(), "BTC", InstrumentClass.OPTION))
                .containsExactly(put);
    }

    @Test
    void instrumentsByParentFiltersByRoot() {
        CryptoFuture future = CacheStubs.btcFuture();
        cache.addInstrument(future);

        assertThat(cache.instrumentsByParent(future.id().venue(), "ETH", InstrumentClass.FUTURE))
                .isEmpty();
    }

    @Test
    void instrumentsByParentWhenEmpty() {
        assertThat(cache.instrumentsByParent(new Venue("DERIBIT"), "BTC",
                InstrumentClass.FUTURE)).isEmpty();
    }

    // -- Quotes and trades -----------------------------------------------------------------------

    @Test
    void quoteTickWhenEmpty() {
        assertThat(cache.quote(AUDUSD_SIM)).isNull();
    }

    @Test
    void quoteTickWhenSome() {
        QuoteTick quote = quote();
        cache.addQuote(quote);

        assertThat(cache.quote(quote.instrumentId())).isEqualTo(quote);
    }

    @Test
    void quotesWhenEmpty() {
        assertThat(cache.quotes(AUDUSD_SIM)).isNull();
    }

    @Test
    void quotesWhenSome() {
        List<QuoteTick> quotes = List.of(quote(), quote(), quote());
        cache.addQuotes(quotes);

        assertThat(cache.quotes(AUDUSD)).isEqualTo(quotes);
    }

    @Test
    void addQuotesEnforcesDataCapacity() {
        Cache small = CacheStubs.cache(3, 10);
        small.addQuotes(LongStream.range(0, 5).mapToObj(ts -> quote(AUDUSD, ts)).toList());

        assertThat(small.quoteCount(AUDUSD)).isEqualTo(3);
        assertThat(small.quotes(AUDUSD)).extracting(QuoteTick::tsEvent).containsExactly(4L, 3L,
                2L);
    }

    @Test
    void addQuotesIndexesEachInstrument() {
        Cache small = CacheStubs.cache(2, 10);
        InstrumentId a = InstrumentId.parse("AUDUSD.SIM");
        InstrumentId b = InstrumentId.parse("EURUSD.SIM");
        List<QuoteTick> quotes = List.of(quote(a, 1), quote(b, 2), quote(a, 3), quote(a, 4));

        small.addQuotes(quotes);

        assertThat(small.quotes(a)).containsExactly(quotes.get(3), quotes.get(2));
        assertThat(small.quotes(b)).containsExactly(quotes.get(1));
        assertThat(small.quote(a)).isEqualTo(quotes.get(3));
        assertThat(small.quote(b)).isEqualTo(quotes.get(1));
    }

    @Test
    void addQuotesSameTimestampAddsAll() {
        cache.addQuote(quote(AUDUSD, "1.00000", "1.00001", 1000));
        cache.addQuotes(List.of(quote(AUDUSD, "1.00002", "1.00003", 1000),
                quote(AUDUSD, "1.00004", "1.00005", 1000)));

        assertThat(cache.quotes(AUDUSD)).as("All quotes with same timestamp should be added")
                .hasSize(3);
    }

    @Test
    void tradeTickWhenEmpty() {
        assertThat(cache.trade(AUDUSD_SIM)).isNull();
    }

    @Test
    void tradeTickWhenSome() {
        TradeTick trade = trade();
        cache.addTrade(trade);

        assertThat(cache.trade(trade.instrumentId())).isEqualTo(trade);
    }

    @Test
    void tradesWhenEmpty() {
        assertThat(cache.trades(AUDUSD_SIM)).isNull();
    }

    @Test
    void tradesWhenSome() {
        List<TradeTick> trades = List.of(trade(), trade(), trade());
        cache.addTrades(trades);

        assertThat(cache.trades(AUDUSD)).isEqualTo(trades);
    }

    @Test
    void addTradesEnforcesDataCapacity() {
        Cache small = CacheStubs.cache(3, 10);
        small.addTrades(LongStream.range(0, 5).mapToObj(ts -> trade(AUDUSD, ts)).toList());

        assertThat(small.tradeCount(AUDUSD)).isEqualTo(3);
        assertThat(small.trades(AUDUSD)).extracting(TradeTick::tsEvent).containsExactly(4L, 3L,
                2L);
    }

    @Test
    void addTradesIndexesEachInstrument() {
        Cache small = CacheStubs.cache(2, 10);
        InstrumentId a = InstrumentId.parse("AUDUSD.SIM");
        InstrumentId b = InstrumentId.parse("EURUSD.SIM");
        List<TradeTick> trades = List.of(trade(a, 1), trade(b, 2), trade(a, 3), trade(a, 4));

        small.addTrades(trades);

        assertThat(small.trades(a)).containsExactly(trades.get(3), trades.get(2));
        assertThat(small.trades(b)).containsExactly(trades.get(1));
        assertThat(small.trade(a)).isEqualTo(trades.get(3));
        assertThat(small.trade(b)).isEqualTo(trades.get(1));
    }

    @Test
    void addTradesSameTimestampAddsAll() {
        cache.addTrade(trade(AUDUSD, "1.00000", "1", 1000));
        cache.addTrades(List.of(trade(AUDUSD, "1.00001", "2", 1000),
                trade(AUDUSD, "1.00002", "3", 1000)));

        assertThat(cache.trades(AUDUSD)).as("All trades with same timestamp should be added")
                .hasSize(3);
    }

    // -- Bars ------------------------------------------------------------------------------------

    @Test
    void barWhenEmpty() {
        assertThat(cache.bar(CacheStubs.bar().barType())).isNull();
    }

    @Test
    void barWhenSome() {
        Bar bar = CacheStubs.bar();
        cache.addBar(bar);

        assertThat(cache.bar(bar.barType())).isEqualTo(bar);
    }

    @Test
    void barsWhenEmpty() {
        assertThat(cache.bars(CacheStubs.bar().barType())).isNull();
    }

    @Test
    void barsWhenSome() {
        BarType barType = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        List<Bar> bars = List.of(bar(barType, 1, "1.00001"), bar(barType, 2, "1.00002"),
                bar(barType, 3, "1.00003"));
        cache.addBars(bars);

        assertThat(cache.bars(barType)).isEqualTo(bars.reversed());
    }

    @Test
    void addBarNewerTsEventPushes() {
        cache.addBar(bar(MINUTE_BID, 1_000, "1.00000"));
        cache.addBar(bar(MINUTE_BID, 61_000, "1.00001"));

        assertThat(tsEvents(cache.bars(MINUTE_BID))).containsExactly(61_000L, 1_000L);
    }

    @Test
    void addBarOlderTsEventSkipped() {
        cache.addBar(bar(MINUTE_BID, 61_000, "1.00001"));
        cache.addBar(bar(MINUTE_BID, 1_000, "1.00000"));

        List<Bar> result = cache.bars(MINUTE_BID);
        assertThat(tsEvents(result)).containsExactly(61_000L);
        assertThat(result.getFirst().close()).isEqualTo(Price.parse("1.00001"));
    }

    @Test
    void addBarsBatchContainingNewerBarsPushed() {
        cache.addBar(bar(MINUTE_BID, 150_000, "1.00001"));

        cache.addBars(List.of(bar(MINUTE_BID, 1_000, "0.99998"),
                bar(MINUTE_BID, 100_000, "0.99999"), bar(MINUTE_BID, 200_000, "1.00002"),
                bar(MINUTE_BID, 300_000, "1.00003")));

        assertThat(tsEvents(cache.bars(MINUTE_BID))).containsExactly(300_000L, 200_000L,
                150_000L);
    }

    @Test
    void addBarsOlderHistoryAfterNewerBarsSkipped() {
        cache.addBars(List.of(bar(MINUTE_BID, 121_000, "1.00002"),
                bar(MINUTE_BID, 181_000, "1.00003")));

        // only the bar matching the front ts_event replaces it; everything older is skipped
        cache.addBars(List.of(bar(MINUTE_BID, 1_000, "0.99998"),
                bar(MINUTE_BID, 61_000, "0.99999"), bar(MINUTE_BID, 121_000, "1.00005"),
                bar(MINUTE_BID, 181_000, "1.00006")));

        List<Bar> result = cache.bars(MINUTE_BID);
        assertThat(tsEvents(result)).containsExactly(181_000L, 121_000L);
        assertThat(result.get(0).close()).isEqualTo(Price.parse("1.00006"));
        assertThat(result.get(1).close()).isEqualTo(Price.parse("1.00002"));
    }

    @Test
    void addBarsEnforcesBarCapacity() {
        Cache small = CacheStubs.cache(10, 3);
        BarType barType = CacheStubs.bar().barType();
        small.addBars(LongStream.range(0, 5).mapToObj(ts -> barWithTs(barType, ts)).toList());

        assertThat(small.barCount(barType)).isEqualTo(3);
        assertThat(tsEvents(small.bars(barType))).containsExactly(4L, 3L, 2L);
    }

    @Test
    void addBarsIndexesEachBarType() {
        Cache small = CacheStubs.cache(10, 2);
        BarType a = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        BarType b = BarType.parse("EURUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        List<Bar> bars = List.of(barWithTs(a, 1), barWithTs(b, 5), barWithTs(a, 3),
                barWithTs(a, 4));

        small.addBars(bars);

        assertThat(small.bars(a)).containsExactly(bars.get(3), bars.get(2));
        assertThat(small.bars(b)).containsExactly(bars.get(1));
    }

    @Test
    void addTimeBarsSameTimestampReplacesFront() {
        cache.addBar(bar(MINUTE_BID, "1.00000", "1.00001", "0.99999", "1.00000", 100_000, 1000));
        cache.addBars(List.of(
                bar(MINUTE_BID, "1.00001", "1.00002", "1.00000", "1.00001", 100_000, 1000),
                bar(MINUTE_BID, "1.00002", "1.00003", "1.00001", "1.00002", 100_000, 1000)));

        List<Bar> result = cache.bars(MINUTE_BID);
        assertThat(result).as("Bars with same ts_event should not accumulate").hasSize(1);
        assertThat(result.getFirst().close()).isEqualTo(Price.parse("1.00002"));
    }

    @Test
    void addVolumeBarsSameTimestampAddsAll() {
        BarType volume = BarType.parse("AUDUSD.SIM-10-VOLUME-LAST-INTERNAL");
        Bar bar = bar(volume, "1.00001", "1.00001", "1.00001", "1.00001", 10, 1000);
        cache.addBars(List.of(bar, bar));

        List<Bar> result = cache.bars(volume);
        assertThat(result).as("Distinct volume bars with the same ts_event should be added")
                .hasSize(2);
        assertThat(result).extracting(Bar::volume).containsOnly(Quantity.of(10));
    }

    @Test
    void addRenkoBarsSameTimestampAddsAll() {
        cache.addBar(bar(RENKO, "1.00000", "1.00010", "1.00000", "1.00010", 1, 1000));
        cache.addBar(bar(RENKO, "1.00010", "1.00020", "1.00010", "1.00020", 1, 1000));
        cache.addBar(bar(RENKO, "1.00020", "1.00030", "1.00020", "1.00030", 1, 2000));

        List<Bar> result = cache.bars(RENKO);
        assertThat(tsEvents(result)).as("Distinct Renko bricks with the same ts_event")
                .containsExactly(2000L, 1000L, 1000L);
        assertThat(result.get(1).open()).isEqualTo(Price.parse("1.00010"));
        assertThat(result.get(2).open()).isEqualTo(Price.parse("1.00000"));
    }

    @Test
    void addBarHistoricalOlderThanFrontInsertedBehind() {
        cache.addBar(bar(MINUTE_BID, 2_000, "1.00002"));
        cache.addBarHistorical(bar(MINUTE_BID, 1_000, "1.00001"));

        assertThat(tsEvents(cache.bars(MINUTE_BID))).containsExactly(2_000L, 1_000L);
    }

    @Test
    void addBarHistoricalAtCapacityEvictsOldest() {
        Cache small = CacheStubs.cache(1_000, 2);
        small.addBars(List.of(bar(MINUTE_BID, 1_000, "1.00001"),
                bar(MINUTE_BID, 3_000, "1.00003")));
        small.addBarHistorical(bar(MINUTE_BID, 2_000, "1.00002"));

        assertThat(tsEvents(small.bars(MINUTE_BID))).containsExactly(3_000L, 2_000L);
    }

    @Test
    void addBarHistoricalEqualTsEventTimeBarReplacesAtPosition() {
        cache.addBars(List.of(bar(MINUTE_BID, 1_000, "1.00001"), bar(MINUTE_BID, 2_000, "1.00002"),
                bar(MINUTE_BID, 3_000, "1.00003")));

        cache.addBarHistorical(bar(MINUTE_BID, 2_000, "1.00009"));

        List<Bar> result = cache.bars(MINUTE_BID);
        assertThat(tsEvents(result)).containsExactly(3_000L, 2_000L, 1_000L);
        assertThat(result.get(1).close()).isEqualTo(Price.parse("1.00009"));
        assertThat(result.get(0).close()).isEqualTo(Price.parse("1.00003"));
        assertThat(result.get(2).close()).isEqualTo(Price.parse("1.00001"));
    }

    @Test
    void addBarHistoricalEqualTsEventNonTimeBarInserted() {
        cache.addBar(bar(RENKO, "1.00000", "1.00010", "1.00000", "1.00010", 1, 1000));
        cache.addBarHistorical(bar(RENKO, "1.00010", "1.00020", "1.00010", "1.00020", 1, 1000));

        assertThat(cache.bars(RENKO)).hasSize(2);
    }

    // -- Mark, index and funding -----------------------------------------------------------------

    @Test
    void markPriceWhenEmpty() {
        assertThat(cache.markPrice(AUDUSD_SIM)).isNull();
    }

    @Test
    void markPricesWhenEmpty() {
        assertThat(cache.markPrices(AUDUSD_SIM)).isNull();
    }

    @Test
    void addMarkPricesEnforcesDataCapacity() {
        Cache small = CacheStubs.cache(3, 10);
        for (long ts = 0; ts < 5; ts++) {
            small.addMarkPrice(markPriceWithTs(AUDUSD, ts));
        }

        assertThat(small.markPrices(AUDUSD)).extracting(MarkPriceUpdate::tsEvent)
                .containsExactly(4L, 3L, 2L);
        assertThat(small.markPriceCount(AUDUSD)).isEqualTo(3);
        assertThat(small.hasMarkPrices(AUDUSD)).isTrue();
    }

    @Test
    void indexPriceWhenEmpty() {
        assertThat(cache.indexPrice(AUDUSD_SIM)).isNull();
    }

    @Test
    void indexPricesWhenEmpty() {
        assertThat(cache.indexPrices(AUDUSD_SIM)).isNull();
    }

    @Test
    void addIndexPricesEnforcesDataCapacity() {
        Cache small = CacheStubs.cache(3, 10);
        for (long ts = 0; ts < 5; ts++) {
            small.addIndexPrice(indexPriceWithTs(AUDUSD, ts));
        }

        assertThat(small.indexPrices(AUDUSD)).extracting(IndexPriceUpdate::tsEvent)
                .containsExactly(4L, 3L, 2L);
        assertThat(small.indexPriceCount(AUDUSD)).isEqualTo(3);
        assertThat(small.hasIndexPrices(AUDUSD)).isTrue();
    }

    @Test
    void indexPriceLookupIsIndependentOfBarCloses() {
        BarType minute = BarType.parse("AUD/USD.SIM-1-MINUTE-INDEX-EXTERNAL");
        BarType hour = BarType.parse("AUD/USD.SIM-1-HOUR-INDEX-EXTERNAL");
        InstrumentId id = minute.instrumentId();
        Bar minuteBar = bar(minute, 4, "1.00010");
        Bar hourBar = bar(hour, 4, "1.00020");
        cache.addBars(List.of(minuteBar, hourBar));
        assertThat(cache.price(id, PriceType.INDEX)).isNull();

        IndexPriceUpdate update = new IndexPriceUpdate(id, Price.parse("1.00030"), 5, 6);
        cache.addIndexPrice(update);
        Bar late = bar(minute, 3, "1.00040");
        cache.addBarHistorical(late);

        assertThat(cache.bars(minute)).containsExactly(minuteBar, late);
        assertThat(cache.bars(hour)).containsExactly(hourBar);
        assertThat(cache.indexPrice(id)).isEqualTo(update);
        assertThat(cache.price(id, PriceType.INDEX)).isEqualTo(update.value());
    }

    @Test
    void fundingRateWhenEmpty() {
        assertThat(cache.fundingRate(AUDUSD_SIM)).isNull();
    }

    @Test
    void addFundingRate() {
        FundingRateUpdate rate = fundingRate(AUDUSD_SIM, "0.0001", 5, 10);
        cache.addFundingRate(rate);

        assertThat(cache.fundingRate(AUDUSD_SIM)).isEqualTo(rate);
    }

    @Test
    void addFundingRateUpdatesExisting() {
        cache.addFundingRate(fundingRate(AUDUSD_SIM, "0.0001", 5, 10));
        FundingRateUpdate rate2 = fundingRate(AUDUSD_SIM, "0.0002", 15, 20);
        cache.addFundingRate(rate2);

        assertThat(cache.fundingRate(AUDUSD_SIM)).isEqualTo(rate2);
    }

    @Test
    void addFundingRatesEnforcesDataCapacity() {
        Cache small = CacheStubs.cache(3, 10);
        small.addFundingRates(LongStream.range(0, 5).mapToObj(ts -> fundingRateWithTs(AUDUSD, ts))
                .toList());

        assertThat(small.fundingRates(AUDUSD)).extracting(FundingRateUpdate::tsEvent)
                .containsExactly(4L, 3L, 2L);
        assertThat(small.fundingRateCount(AUDUSD)).isEqualTo(3);
        assertThat(small.hasFundingRates(AUDUSD)).isTrue();
    }

    @Test
    void addFundingRatesIndexesEachInstrument() {
        Cache small = CacheStubs.cache(2, 10);
        InstrumentId a = InstrumentId.parse("AUDUSD.SIM");
        InstrumentId b = InstrumentId.parse("EURUSD.SIM");
        List<FundingRateUpdate> rates = List.of(fundingRateWithTs(a, 1), fundingRateWithTs(b, 2),
                fundingRateWithTs(a, 3), fundingRateWithTs(a, 4));

        small.addFundingRates(rates);

        assertThat(small.fundingRates(a)).containsExactly(rates.get(3), rates.get(2));
        assertThat(small.fundingRates(b)).containsExactly(rates.get(1));
        assertThat(small.fundingRates(a)).extracting(r -> List.of(r.tsEvent(), r.tsInit()))
                .containsExactly(List.of(4L, 4L), List.of(3L, 3L));
    }

    @Test
    void priceUpdatesAtIndexMostRecentFirst() {
        for (long ts = 0; ts < 2; ts++) {
            cache.addMarkPrice(markPriceWithTs(AUDUSD, ts));
            cache.addIndexPrice(indexPriceWithTs(AUDUSD, ts));
            cache.addFundingRate(fundingRateWithTs(AUDUSD, ts));
        }

        for (int index = 0; index < 2; index++) {
            long ts = 1L - index;
            assertThat(cache.markPriceAtIndex(AUDUSD, index)).extracting(MarkPriceUpdate::tsEvent)
                    .isEqualTo(ts);
            assertThat(cache.indexPriceAtIndex(AUDUSD, index))
                    .extracting(IndexPriceUpdate::tsEvent).isEqualTo(ts);
            assertThat(cache.fundingRateAtIndex(AUDUSD, index))
                    .extracting(FundingRateUpdate::tsEvent).isEqualTo(ts);
        }
        assertThat(cache.markPriceAtIndex(AUDUSD, 2)).isNull();
        assertThat(cache.indexPriceAtIndex(AUDUSD, 2)).isNull();
        assertThat(cache.fundingRateAtIndex(AUDUSD, 2)).isNull();
    }

    // -- Price -----------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"BID, 1.00001", "ASK, 1.00003", "LAST, 1.00002", "MARK, 1.00000"})
    void priceWhenSome(PriceType priceType, String expected) {
        cache.addQuote(new QuoteTick(AUDUSD_SIM, Price.parse("1.00001"), Price.parse("1.00003"),
                Quantity.of(100_000), Quantity.of(100_000), 5, 10));
        cache.addTrade(trade(AUDUSD_SIM, "1.00002", "TR-1", 5));
        cache.addMarkPrice(new MarkPriceUpdate(AUDUSD_SIM, Price.parse("1.00000"), 5, 10));

        assertThat(cache.price(AUDUSD_SIM, priceType)).isEqualTo(Price.parse(expected));
    }

    @ParameterizedTest
    @EnumSource(value = PriceType.class, names = {"BID", "ASK", "MID", "LAST", "MARK"})
    void priceWhenEmpty(PriceType priceType) {
        assertThat(cache.price(AUDUSD_SIM, priceType)).isNull();
    }

    @Test
    void priceMidUsesExactDecimalMidpoint() {
        cache.addQuote(new QuoteTick(AUDUSD_SIM, Price.parse("1.00000"), Price.parse("1.00003"),
                Quantity.of(100_000), Quantity.of(100_000), 5, 10));

        Price result = cache.price(AUDUSD_SIM, PriceType.MID);

        assertThat(result).isNotNull();
        assertThat(result).isEqualTo(Price.parse("1.000015"));
        assertThat((int) result.precision()).isEqualTo(6);
    }

    /** Adds a quote with the raws and precision, and checks the mid's raw and precision. */
    private void assertMidRaw(long bidRaw, long askRaw, int precision, long expectedRaw,
            int expectedPrecision) {
        cache.addQuote(new QuoteTick(AUDUSD_SIM, Price.fromRaw(bidRaw, precision),
                Price.fromRaw(askRaw, precision), Quantity.of(1), Quantity.of(1), 5, 10));

        Price result = cache.price(AUDUSD_SIM, PriceType.MID);
        assertThat(result).isNotNull();
        assertThat(List.of(result.raw(), (long) result.precision()))
                .as("mid of %d and %d at precision %d", bidRaw, askRaw, precision)
                .containsExactly(expectedRaw, (long) expectedPrecision);
    }

    @Test
    void priceMidAtPrecisionCeiling() {
        long[][] cases = {{0, 1, 0}, {1, 2, 2}, {-1, 0, 0}, {-2, -1, -2}, {-3, -2, -2}, {0, 2, 1}};
        for (long[] c : cases) {
            assertMidRaw(c[0], c[1], 9, c[2], 9);
        }
        long max = Price.max(9).raw();
        assertMidRaw(max - 2, max, 9, max - 1, 9);
    }

    /**
     * {@code test_price_mid_matches_decimal}. Upstream's precision-8 cases use raws with a digit
     * beyond precision 8, which a Java {@code Price} cannot hold; they run here with the raws
     * scaled by ten, the same midpoints on canonical raws.
     */
    @ParameterizedTest
    @CsvSource({"0, 1", "1, 2", "-1, 0", "-2, -1", "-3, -2", "0, 2"})
    void priceMidMatchesDecimal(long bidRaw, long askRaw) {
        for (int precision : new int[] {8, 9}) {
            long scale = precision == 8 ? 10 : 1;
            long bid = bidRaw * scale;
            long ask = askRaw * scale;
            int expectedPrecision = precision < 9 ? precision + 1 : precision;
            BigDecimal midpoint = BigDecimal.valueOf(bid).add(BigDecimal.valueOf(ask))
                    .divide(BigDecimal.TWO).movePointLeft(9)
                    .setScale(expectedPrecision, RoundingMode.HALF_EVEN);
            long expectedRaw = midpoint.movePointRight(9).longValueExact();

            assertMidRaw(bid, ask, precision, expectedRaw, expectedPrecision);
        }
    }

    /** Upstream's fifth case, {@code ERROR_PRICE} at precision 255, has no Java counterpart. */
    @Test
    void priceMidRejectsSentinel() {
        Price[][] cases = {
            {Price.fromRaw(Price.RAW_ERROR, 0), Price.fromRaw(0, 0)},
            {Price.fromRaw(Price.RAW_UNDEF, 0), Price.fromRaw(0, 0)},
            {Price.fromRaw(0, 0), Price.fromRaw(Price.RAW_ERROR, 0)},
            {Price.fromRaw(0, 0), Price.fromRaw(Price.RAW_UNDEF, 0)},
        };
        for (Price[] c : cases) {
            cache.addQuote(new QuoteTick(AUDUSD_SIM, c[0], c[1], Quantity.of(1), Quantity.of(1),
                    5, 10));
            assertThat(cache.price(AUDUSD_SIM, PriceType.MID)).isNull();
        }
    }

    // -- Lifecycle and config --------------------------------------------------------------------

    @Test
    void newRejectsZeroDataCapacity() {
        assertThatThrownBy(() -> new Cache(CacheConfig.defaults().withDataCapacity(0)))
                .hasMessageContaining("data_capacity");
    }

    @Test
    void newRejectsZeroBarCapacity() {
        assertThatThrownBy(() -> new Cache(CacheConfig.defaults().withBarCapacity(0)))
                .hasMessageContaining("bar_capacity");
    }

    @ParameterizedTest
    @CsvSource({"0, 1, data_capacity", "1, 0, bar_capacity"})
    void tryNewReturnsInvalidCapacity(int dataCapacity, int barCapacity, String field) {
        assertThatThrownBy(() -> new Cache(new CacheConfig(dataCapacity, barCapacity, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("invalid " + field);
    }

    @Test
    void resetWhenEmpty() {
        cache.reset();

        assertThat(cache.instrumentIds(null)).isEmpty();
    }

    @Test
    void disposeWhenEmpty() {
        cache.dispose();

        assertThat(cache.marketDataInstrumentIds()).isEmpty();
    }

    /** Its order and position count checks join with step 5b. */
    @ParameterizedTest
    @CsvSource({"true, false", "false, true"})
    void resetHonorsDropInstrumentsOnReset(boolean dropOnReset, boolean retained) {
        Cache configured = new Cache(CacheConfig.defaults().withDropInstrumentsOnReset(
                dropOnReset));
        CryptoPerpetual perpetual = CacheStubs.btcPerpetual();
        configured.addInstrument(perpetual);
        assertThat(configured.instrument(perpetual.id())).isNotNull();

        configured.reset();

        assertThat(configured.instrument(perpetual.id()) != null).isEqualTo(retained);
        assertThat(configured.currency("BTC") != null).isEqualTo(retained);
    }

    // -- Read surface ----------------------------------------------------------------------------

    /** The market data parts; the rest join with their phases. */
    @Test
    void cacheApiEmptyReadSurfaceReturnsEmpty() {
        CacheView view = cache;
        BarType barType = BarType.parse("AUD/USD.SIM-1-MINUTE-BID-EXTERNAL");

        assertThat(view.instrumentsByParent(new Venue("SIM"), "AUD", InstrumentClass.SPOT))
                .isEmpty();
        assertThat(view.barTypes(null, null, AggregationSource.EXTERNAL)).isEmpty();
        assertThat(view.get("missing")).isNull();
        assertThat(view.quoteAtIndex(AUDUSD_SIM, 0)).isNull();
        assertThat(view.tradeAtIndex(AUDUSD_SIM, 0)).isNull();
        assertThat(view.barAtIndex(barType, 0)).isNull();
        assertThat(view.markPriceAtIndex(AUDUSD_SIM, 0)).isNull();
        assertThat(view.indexPriceAtIndex(AUDUSD_SIM, 0)).isNull();
        assertThat(view.fundingRateAtIndex(AUDUSD_SIM, 0)).isNull();
        assertThat(view.markPriceCount(AUDUSD_SIM)).isZero();
        assertThat(view.indexPriceCount(AUDUSD_SIM)).isZero();
        assertThat(view.fundingRateCount(AUDUSD_SIM)).isZero();
        assertThat(view.hasMarkPrices(AUDUSD_SIM)).isFalse();
        assertThat(view.hasIndexPrices(AUDUSD_SIM)).isFalse();
        assertThat(view.hasFundingRates(AUDUSD_SIM)).isFalse();
    }

    /** Without the instrument status and close parts (phase 5). */
    @Test
    void cacheApiMarketDataHistoryIntrospection() {
        Cache small = CacheStubs.cache(3, 10);
        MarkPriceUpdate mark = markPriceWithTs(AUDUSD, 1);
        IndexPriceUpdate index = indexPriceWithTs(AUDUSD, 2);
        FundingRateUpdate funding = fundingRateWithTs(AUDUSD, 3);
        small.addMarkPrice(mark);
        small.addIndexPrice(index);
        small.addFundingRate(funding);

        CacheView view = small;

        assertThat(view.markPriceCount(AUDUSD)).isEqualTo(1);
        assertThat(view.indexPriceCount(AUDUSD)).isEqualTo(1);
        assertThat(view.fundingRateCount(AUDUSD)).isEqualTo(1);
        assertThat(view.hasMarkPrices(AUDUSD)).isTrue();
        assertThat(view.hasIndexPrices(AUDUSD)).isTrue();
        assertThat(view.hasFundingRates(AUDUSD)).isTrue();
        assertThat(view.fundingRates(AUDUSD)).containsExactly(funding);
    }

    /** Without the book, own book, status and close parts, which join with their phases. */
    @Test
    void marketDataInstrumentIdsIncludeUndefinedInstruments() {
        InstrumentId quoteId = InstrumentId.parse("QUOTE.SIM");
        InstrumentId tradeId = InstrumentId.parse("TRADE.SIM");
        InstrumentId markId = InstrumentId.parse("MARK.SIM");
        InstrumentId indexId = InstrumentId.parse("INDEX.SIM");
        InstrumentId fundingId = InstrumentId.parse("FUNDING.SIM");
        BarType barType = BarType.parse("BAR.SIM-1-MINUTE-LAST-EXTERNAL");

        cache.addInstrument(CacheStubs.btcPerpetual());
        cache.addBar(barWithTs(barType, 12));
        cache.addQuote(quote(quoteId, 13));
        cache.addTrade(trade(tradeId, 14));
        cache.addMarkPrice(markPriceWithTs(markId, 15));
        cache.addIndexPrice(indexPriceWithTs(indexId, 16));
        cache.addFundingRate(fundingRateWithTs(fundingId, 17));

        List<InstrumentId> populated = cache.marketDataInstrumentIds();
        cache.reset();

        assertThat(populated).containsExactly(barType.instrumentId(), fundingId, indexId, markId,
                quoteId, tradeId);
        assertThat(cache.marketDataInstrumentIds()).isEmpty();
    }

    // -- What Java adds ----------------------------------------------------------------------------

    @Test
    void addInstrumentAddsItsCurrencies() {
        cache.addInstrument(CacheStubs.btcPut());

        assertThat(cache.currencies()).extracting(Currency::code).containsExactly("BTC", "USD");
    }

    @Test
    void addCurrencyKeepsTheFirstDefinition() {
        Currency first = Currency.BTC;
        Currency other = new Currency("BTC", (byte) 2, 0, "Other", first.currencyType());
        cache.addCurrency(first);
        cache.addCurrency(other);

        assertThat(cache.currency("BTC")).isSameAs(first);
    }

    @Test
    void addInstrumentReplacesOneWithTheSameId() {
        cache.addInstrument(CacheStubs.btcPerpetual());
        CryptoPerpetual again = CacheStubs.btcPerpetual();
        cache.addInstrument(again);

        assertThat(cache.instrument(again.id())).isSameAs(again);
        assertThat(cache.instrumentIds(null)).hasSize(1);
    }

    @Test
    void listQueriesAreSortedWhateverTheOrderOfAdding() {
        Instrument put = CacheStubs.btcPut();
        Instrument future = CacheStubs.btcFuture();
        Instrument perpetual = CacheStubs.btcPerpetual();
        cache.addInstrument(put);
        cache.addInstrument(perpetual);
        cache.addInstrument(future);
        cache.add("b", new byte[] {1});
        cache.add("a", new byte[] {1});
        BarType second = BarType.parse("EURUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        BarType first = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        cache.addBar(barWithTs(second, 1));
        cache.addBar(barWithTs(first, 1));

        Venue deribit = new Venue("DERIBIT");
        assertThat(cache.instrumentIds(deribit)).containsExactly(future.id(), put.id(),
                perpetual.id());
        assertThat(cache.instrumentIds(new Venue("OTHER"))).isEmpty();
        assertThat(cache.instruments(deribit, null)).containsExactly(future, put, perpetual);
        assertThat(cache.instruments(deribit, "BTC")).containsExactly(future, put);
        assertThat(cache.generalKeys()).containsExactly("a", "b");
        assertThat(cache.barTypes(null, null, AggregationSource.EXTERNAL))
                .containsExactly(first, second);
    }

    @Test
    void barTypesFilterByInstrumentPriceTypeAndSource() {
        BarType last = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        BarType bid = BarType.parse("AUDUSD.SIM-1-MINUTE-BID-EXTERNAL");
        BarType internal = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-INTERNAL");
        BarType other = BarType.parse("EURUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        for (BarType barType : List.of(last, bid, internal, other)) {
            cache.addBar(barWithTs(barType, 1));
        }

        assertThat(cache.barTypes(AUDUSD, null, AggregationSource.EXTERNAL))
                .containsExactlyInAnyOrder(last, bid);
        assertThat(cache.barTypes(AUDUSD, PriceType.LAST, AggregationSource.EXTERNAL))
                .containsExactly(last);
        assertThat(cache.barTypes(null, PriceType.LAST, AggregationSource.INTERNAL))
                .containsExactly(internal);
    }

    @Test
    void generalStoreCopiesBytesInAndOut() {
        byte[] value = "abc".getBytes(StandardCharsets.UTF_8);
        cache.add("k", value);
        value[0] = 'z';
        byte[] read = cache.get("k");
        assertThat(read).isNotNull();
        read[1] = 'z';

        assertThat(cache.get("k")).isEqualTo("abc".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void generalStoreRejectsInvalidKeysAndEmptyValues() {
        assertThatThrownBy(() -> cache.add("", new byte[] {1}))
                .hasMessage("invalid string for 'key', was empty");
        assertThatThrownBy(() -> cache.add("k", new byte[0])).hasMessage("value");
        assertThatThrownBy(() -> cache.add("position_oms:P-1", new byte[] {1}))
                .hasMessage("Cache key prefix position_oms: is reserved for position OMS "
                        + "metadata");
        assertThatThrownBy(() -> cache.get(" ")).hasMessage(
                "invalid string for 'key', was all whitespace");
    }

    @Test
    void batchAddsRejectAnEmptyList() {
        assertThatThrownBy(() -> cache.addQuotes(List.of()))
                .hasMessage("the 'quotes' list was empty");
        assertThatThrownBy(() -> cache.addTrades(List.of()))
                .hasMessage("the 'trades' list was empty");
        assertThatThrownBy(() -> cache.addBars(List.of()))
                .hasMessage("the 'bars' list was empty");
        assertThatThrownBy(() -> cache.addFundingRates(List.of()))
                .hasMessage("the 'funding_rates' list was empty");
    }

    @Test
    void historiesAreUnmodifiable() {
        cache.addQuote(quote());
        List<QuoteTick> quotes = cache.quotes(AUDUSD);
        assertThat(quotes).isNotNull();

        assertThatThrownBy(() -> quotes.add(quote()))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void priceOfEveryTypeComesFromItsLatestUpdate() {
        cache.addIndexPrice(new IndexPriceUpdate(AUDUSD, Price.parse("1.1"), 1, 1));
        cache.addIndexPrice(new IndexPriceUpdate(AUDUSD, Price.parse("1.2"), 2, 2));
        cache.addQuote(quote(AUDUSD, "1.00000", "1.00002", 1));

        assertThat(cache.price(AUDUSD, PriceType.INDEX)).isEqualTo(Price.parse("1.2"));
        assertThat(cache.price(AUDUSD, PriceType.MID)).isEqualTo(Price.parse("1.000010"));
    }

    @Test
    void callFromAnotherThreadFailsTheAssertion() throws InterruptedException {
        cache.addQuote(quote());
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread other = new Thread(() -> {
            try {
                cache.quote(AUDUSD);
            } catch (AssertionError e) {
                failure.set(e);
            }
        });
        other.start();
        other.join();

        assertThat(failure.get()).isInstanceOf(AssertionError.class)
                .hasMessageStartingWith("Cache is owned by");
    }

    // -- External data clients (step 6c) -------------------------------------------------------

    /**
     * Added: upstream's {@code test_cache_external_clients_are_independent_and_survive_reset},
     * for data clients only (external execution clients come with the execution engine).
     */
    @Test
    void externalDataClientsSurviveReset() {
        var cache = new Cache();
        var alpha = new ClientId("DATA-ALPHA");
        var bravo = new ClientId("DATA-BRAVO");
        var unknown = new ClientId("UNKNOWN");
        assertThat(cache.hasExternalDataClients()).isFalse();

        cache.addExternalDataClient(bravo);
        cache.addExternalDataClient(alpha);
        cache.addExternalDataClient(bravo);
        cache.reset();

        assertThat(cache.isExternalDataClient(alpha)).isTrue();
        assertThat(cache.isExternalDataClient(bravo)).isTrue();
        assertThat(cache.isExternalDataClient(unknown)).isFalse();
        assertThat(cache.hasExternalDataClients()).isTrue();
        assertThat(cache.externalDataClients()).containsExactly(alpha, bravo);
    }
}
