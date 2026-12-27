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

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

/**
 * Cache properties: bar insertion against a list model of upstream's rules, for time and
 * non-time bars, and the midpoint against {@code BigDecimal} (test code only).
 */
class CachePropertiesTest {

    private static final BarType TIME = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
    private static final BarType TICK = BarType.parse("AUDUSD.SIM-100-TICK-LAST-INTERNAL");
    private static final InstrumentId ID = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");

    /** {@code insert_bar} on a list, newest first. */
    private static void modelAdd(List<Bar> model, Bar bar, int capacity) {
        if (model.isEmpty() || bar.tsEvent() > model.getFirst().tsEvent()) {
            model.addFirst(bar);
        } else if (bar.tsEvent() == model.getFirst().tsEvent()) {
            if (bar.barType().spec().isTimeAggregated()) {
                model.set(0, bar);
            } else {
                model.addFirst(bar);
            }
        }
        if (model.size() > capacity) {
            model.removeLast();
        }
    }

    /** {@code insert_bar_historical} on a list, newest first. */
    private static void modelAddHistorical(List<Bar> model, Bar bar, int capacity) {
        int index = 0;
        while (index < model.size() && model.get(index).tsEvent() > bar.tsEvent()) {
            index++;
        }
        if (bar.barType().spec().isTimeAggregated() && index < model.size()
                && model.get(index).tsEvent() == bar.tsEvent()) {
            model.set(index, bar);
        } else {
            model.add(index, bar);
            if (model.size() > capacity) {
                model.removeLast();
            }
        }
    }

    /**
     * Any mix of live and historical bars gives the model's history. Live time bars alone are
     * strictly newest first.
     */
    @Property(tries = 300)
    void barsMatchTheModel(@ForAll boolean timeBars, @ForAll @IntRange(min = 1, max = 12)
            int capacity, @ForAll @Size(max = 60) List<@IntRange(min = 0, max = 39) Integer> ops) {
        BarType barType = timeBars ? TIME : TICK;
        Cache cache = CacheStubs.cache(10, capacity);
        List<Bar> model = new ArrayList<>();
        int close = 0;
        for (int op : ops) {
            close++;
            Bar bar = CacheStubs.bar(barType, op / 2, "1." + String.format("%05d", close));
            if (op % 2 == 0) {
                cache.addBar(bar);
                modelAdd(model, bar, capacity);
            } else {
                cache.addBarHistorical(bar);
                modelAddHistorical(model, bar, capacity);
            }
            assertThat(cache.bars(barType)).isEqualTo(model);
        }
    }

    @Property(tries = 300)
    void liveTimeBarsAreStrictlyNewestFirst(@ForAll @Size(max = 60)
            List<@IntRange(min = 0, max = 20) Integer> stamps) {
        Cache cache = new Cache();
        for (int ts : stamps) {
            cache.addBar(CacheStubs.bar(TIME, ts, "1.00000"));
        }
        List<Bar> bars = cache.bars(TIME);
        if (bars != null) {
            for (int i = 1; i < bars.size(); i++) {
                assertThat(bars.get(i - 1).tsEvent()).isGreaterThan(bars.get(i).tsEvent());
            }
        }
    }

    @Provide
    Arbitrary<Long> raws() {
        return Arbitraries.oneOf(Arbitraries.longs().between(-1_000, 1_000),
                Arbitraries.longs().between(Price.RAW_MIN, Price.RAW_MAX),
                Arbitraries.of(Price.RAW_MIN, Price.RAW_MAX, Price.RAW_MAX - 1));
    }

    /**
     * The midpoint equals {@code (bid + ask) / 2} in {@code BigDecimal}: exact at one more decimal
     * below precision 9, rounded half to even at precision 9. Raws span the whole price range,
     * rounded down to the precision's step.
     */
    @Property(tries = 3_000)
    void midMatchesBigDecimal(@ForAll @IntRange(min = 0, max = 9) int precision,
            @ForAll("raws") long bid, @ForAll("raws") long ask) {
        long step = (long) Math.pow(10, 9 - precision);
        long bidRaw = bid / step * step;
        long askRaw = ask / step * step;
        Cache cache = new Cache();
        cache.addQuote(new QuoteTick(ID, Price.fromRaw(bidRaw, precision),
                Price.fromRaw(askRaw, precision), Quantity.of(1), Quantity.of(1), 0, 0));

        Price mid = cache.price(ID, PriceType.MID);

        int resultPrecision = precision < 9 ? precision + 1 : 9;
        BigDecimal expected = BigDecimal.valueOf(bidRaw).add(BigDecimal.valueOf(askRaw))
                .divide(BigDecimal.TWO).movePointLeft(9)
                .setScale(resultPrecision, RoundingMode.HALF_EVEN);
        assertThat(mid).isNotNull();
        assertThat((int) mid.precision()).isEqualTo(resultPrecision);
        assertThat(BigDecimal.valueOf(mid.raw()).movePointLeft(9)).isEqualByComparingTo(expected);
    }
}
