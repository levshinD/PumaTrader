// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/quote.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code quote.rs} tests, except {@code test_clone} (Rust {@code Clone}). */
class QuoteCacheTest {

    private static final InstrumentId BTCUSDT = InstrumentId.parse("BTCUSDT.BINANCE");
    private static final InstrumentId ETHUSDT = InstrumentId.parse("ETHUSDT.BINANCE");
    private static final InstrumentId XRPUSDT = InstrumentId.parse("XRPUSDT.BINANCE");

    private static QuoteTick makeQuote(InstrumentId instrumentId, String bid, String ask) {
        return new QuoteTick(instrumentId, Price.parse(bid), Price.parse(ask),
                Quantity.parse("10.0"), Quantity.parse("20.0"), 0, 0);
    }

    private static QuoteTick process(QuoteCache cache, InstrumentId instrumentId,
            @Nullable String bid, @Nullable String ask, @Nullable String bidSize,
            @Nullable String askSize, long tsEvent, long tsInit) {
        return cache.process(instrumentId, bid == null ? null : Price.parse(bid),
                ask == null ? null : Price.parse(ask),
                bidSize == null ? null : Quantity.parse(bidSize),
                askSize == null ? null : Quantity.parse(askSize), tsEvent, tsInit);
    }

    @Test
    void newCacheIsEmpty() {
        QuoteCache cache = new QuoteCache();

        assertThat(cache.isEmpty()).isTrue();
        assertThat(cache.size()).isZero();
    }

    @Test
    void insertAndGet() {
        QuoteCache cache = new QuoteCache();
        QuoteTick quote = makeQuote(BTCUSDT, "100.0", "101.0");

        assertThat(cache.insert(BTCUSDT, quote)).isNull();
        assertThat(cache.size()).isEqualTo(1);
        assertThat(cache.contains(BTCUSDT)).isTrue();
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote);
    }

    @Test
    void insertReturnsPreviousValue() {
        QuoteCache cache = new QuoteCache();
        QuoteTick quote1 = makeQuote(BTCUSDT, "100.0", "101.0");
        QuoteTick quote2 = makeQuote(BTCUSDT, "102.0", "103.0");
        cache.insert(BTCUSDT, quote1);

        assertThat(cache.insert(BTCUSDT, quote2)).isEqualTo(quote1);
        assertThat(cache.size()).isEqualTo(1);
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote2);
    }

    @Test
    void remove() {
        QuoteCache cache = new QuoteCache();
        QuoteTick quote = makeQuote(BTCUSDT, "100.0", "101.0");
        cache.insert(BTCUSDT, quote);

        assertThat(cache.remove(BTCUSDT)).isEqualTo(quote);
        assertThat(cache.isEmpty()).isTrue();
        assertThat(cache.contains(BTCUSDT)).isFalse();
        assertThat(cache.get(BTCUSDT)).isNull();
    }

    @Test
    void removeNonexistent() {
        assertThat(new QuoteCache().remove(BTCUSDT)).isNull();
    }

    @Test
    void clear() {
        QuoteCache cache = new QuoteCache();
        cache.insert(BTCUSDT, makeQuote(BTCUSDT, "100.0", "101.0"));
        cache.insert(ETHUSDT, makeQuote(ETHUSDT, "200.0", "201.0"));
        assertThat(cache.size()).isEqualTo(2);

        cache.clear();

        assertThat(cache.isEmpty()).isTrue();
        assertThat(cache.size()).isZero();
        assertThat(cache.contains(BTCUSDT)).isFalse();
        assertThat(cache.contains(ETHUSDT)).isFalse();
    }

    @Test
    void multipleInstruments() {
        QuoteCache cache = new QuoteCache();
        QuoteTick quote1 = makeQuote(BTCUSDT, "100.0", "101.0");
        QuoteTick quote2 = makeQuote(ETHUSDT, "200.0", "201.0");
        QuoteTick quote3 = makeQuote(XRPUSDT, "0.50", "0.51");
        cache.insert(BTCUSDT, quote1);
        cache.insert(ETHUSDT, quote2);
        cache.insert(XRPUSDT, quote3);

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote1);
        assertThat(cache.get(ETHUSDT)).isEqualTo(quote2);
        assertThat(cache.get(XRPUSDT)).isEqualTo(quote3);
    }

    /** {@code test_default}: the no-argument constructor. */
    @Test
    void defaultCacheIsEmpty() {
        assertThat(new QuoteCache().isEmpty()).isTrue();
    }

    @Test
    void processCompleteQuote() {
        QuoteCache cache = new QuoteCache();

        QuoteTick quote = process(cache, BTCUSDT, "100.5", "101.0", "10.0", "20.0", 0, 0);

        assertThat(quote.instrumentId()).isEqualTo(BTCUSDT);
        assertThat(quote.bidPrice()).isEqualTo(Price.parse("100.5"));
        assertThat(quote.askPrice()).isEqualTo(Price.parse("101.0"));
        assertThat(quote.bidSize()).isEqualTo(Quantity.parse("10.0"));
        assertThat(quote.askSize()).isEqualTo(Quantity.parse("20.0"));
        assertThat(cache.size()).isEqualTo(1);
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bid_price", "ask_price", "bid_size", "ask_size"})
    void processPartialQuoteWithoutCache(String missingField) {
        QuoteCache cache = new QuoteCache();

        assertThatThrownBy(() -> process(cache, BTCUSDT,
                missingField.equals("bid_price") ? null : "100.0",
                missingField.equals("ask_price") ? null : "101.0",
                missingField.equals("bid_size") ? null : "10.0",
                missingField.equals("ask_size") ? null : "20.0", 0, 0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot process partial quote for BTCUSDT.BINANCE: missing "
                        + missingField + " and no cached value");
        assertThat(cache.isEmpty()).isTrue();
    }

    @Test
    void processPartialQuoteWithCache() {
        QuoteCache cache = new QuoteCache();
        QuoteTick first = process(cache, BTCUSDT, "100.0", "101.0", "10.0", "20.0", 0, 0);

        QuoteTick quote = process(cache, BTCUSDT, "100.5", null, "15.0", null, 0, 0);

        assertThat(quote.bidPrice()).isEqualTo(Price.parse("100.5"));
        assertThat(quote.bidSize()).isEqualTo(Quantity.parse("15.0"));
        assertThat(quote.askPrice()).isEqualTo(first.askPrice());
        assertThat(quote.askSize()).isEqualTo(first.askSize());
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote);
    }

    @Test
    void processPartialQuoteUsesCachedBidSide() {
        QuoteCache cache = new QuoteCache();
        QuoteTick first = process(cache, BTCUSDT, "100.0", "101.0", "10.0", "20.0", 1, 2);

        QuoteTick quote = process(cache, BTCUSDT, null, "101.5", null, "25.0", 3, 4);

        assertThat(quote.bidPrice()).isEqualTo(first.bidPrice());
        assertThat(quote.askPrice()).isEqualTo(Price.parse("101.5"));
        assertThat(quote.bidSize()).isEqualTo(first.bidSize());
        assertThat(quote.askSize()).isEqualTo(Quantity.parse("25.0"));
        assertThat(quote.tsEvent()).isEqualTo(3);
        assertThat(quote.tsInit()).isEqualTo(4);
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote);
    }

    @Test
    void processUpdatesCache() {
        QuoteCache cache = new QuoteCache();
        process(cache, BTCUSDT, "100.0", "101.0", "10.0", "20.0", 0, 0);

        QuoteTick quote2 = process(cache, BTCUSDT, "102.0", "103.0", "30.0", "40.0", 0, 0);

        assertThat(cache.get(BTCUSDT)).isEqualTo(quote2);
        assertThat(quote2.bidPrice()).isEqualTo(Price.parse("102.0"));
    }

    @Test
    void processMultipleInstruments() {
        QuoteCache cache = new QuoteCache();
        QuoteTick quote1 = process(cache, BTCUSDT, "100.0", "101.0", "10.0", "20.0", 0, 0);
        QuoteTick quote2 = process(cache, ETHUSDT, "200.0", "201.0", "30.0", "40.0", 0, 0);

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.get(BTCUSDT)).isEqualTo(quote1);
        assertThat(cache.get(ETHUSDT)).isEqualTo(quote2);
    }

    @Test
    void processClearRemovesCachedValues() {
        QuoteCache cache = new QuoteCache();
        process(cache, BTCUSDT, "100.0", "101.0", "10.0", "20.0", 0, 0);
        assertThat(cache.size()).isEqualTo(1);

        cache.clear();

        assertThatThrownBy(() -> process(cache, BTCUSDT, "100.5", null, "15.0", null, 0, 0))
                .isInstanceOf(IllegalStateException.class);
    }
}
