// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.jspecify.annotations.Nullable;
import org.openjdk.jmh.annotations.Warmup;

/**
 * The cache's market data hot path (cache.md): adding a quote to a full history, reading the
 * latest quote and the mid price, and replacing the latest time bar, rotating over 1 or 1,000
 * instruments. Run with the {@code gc} profiler: adding and reading quotes must allocate nothing.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
@SuppressWarnings("NullAway.Init") // JMH sets the parameters, and setUp the rest, before a run
public class CacheBenchmark {

    private static final int CAPACITY = 1_000;

    @Param({"1", "1000"})
    int instruments;

    private Cache cache;
    private InstrumentId[] ids;
    private QuoteTick[] quotes;
    private Bar[] bars;
    private int next;

    @Setup
    public void setUp() {
        cache = new Cache(new CacheConfig(CAPACITY, CAPACITY, true));
        ids = new InstrumentId[instruments];
        quotes = new QuoteTick[instruments];
        bars = new Bar[instruments];
        for (int i = 0; i < instruments; i++) {
            ids[i] = InstrumentId.parse("BTC-" + i + ".DERIBIT");
            quotes[i] = new QuoteTick(ids[i], Price.parse("100000.0"), Price.parse("100000.5"),
                    Quantity.of(10), Quantity.of(20), 1, 1);
            BarType barType = BarType.parse(ids[i] + "-1-MINUTE-LAST-EXTERNAL");
            Price price = Price.parse("100000.0");
            bars[i] = new Bar(barType, price, price, price, price, Quantity.of(1), 1, 1);
            for (int j = 0; j < CAPACITY; j++) {
                cache.addQuote(quotes[i]);
            }
            cache.addBar(bars[i]);
        }
    }

    private int nextIndex() {
        int i = next;
        next = i + 1 == instruments ? 0 : i + 1;
        return i;
    }

    @Benchmark
    public void addQuote() {
        cache.addQuote(quotes[nextIndex()]);
    }

    @Benchmark
    public @Nullable QuoteTick quote() {
        return cache.quote(ids[nextIndex()]);
    }

    @Benchmark
    public @Nullable Price priceMid() {
        return cache.price(ids[nextIndex()], PriceType.MID);
    }

    @Benchmark
    public @Nullable Price priceBid() {
        return cache.price(ids[nextIndex()], PriceType.BID);
    }

    /** A time bar with the latest bar's {@code ts_event} replaces it. */
    @Benchmark
    public void addBarSameTimestamp() {
        cache.addBar(bars[nextIndex()]);
    }
}
