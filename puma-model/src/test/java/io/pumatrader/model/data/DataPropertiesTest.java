// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/bar.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigDecimal;
import java.util.Map;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Properties of the market data types. {@link #barTypeStringRoundTrip} is upstream's
 * {@code prop_bar_type_string_round_trip}, with its generators; upstream's other bar properties
 * cover {@code to_trade_ticks} and time-bar bounds, which come in later phases.
 */
class DataPropertiesTest {

    /** A specification step with its aggregation. */
    private record Step(BarAggregation aggregation, long step) { }

    private static Arbitrary<Step> step(BarAggregation aggregation, Long... steps) {
        return Arbitraries.of(steps).map(s -> new Step(aggregation, s));
    }

    /** Upstream's {@code time_spec_strategy}. */
    private static Arbitrary<Step> timeSteps() {
        return Arbitraries.oneOf(
                step(BarAggregation.MILLISECOND, 1L, 2L, 5L, 10L, 25L, 50L, 100L, 250L, 500L),
                step(BarAggregation.SECOND, 1L, 2L, 3L, 5L, 10L, 15L, 30L),
                step(BarAggregation.MINUTE, 1L, 2L, 5L, 15L, 30L),
                step(BarAggregation.HOUR, 1L, 2L, 4L, 12L),
                step(BarAggregation.DAY, 1L, 2L, 3L),
                step(BarAggregation.WEEK, 1L));
    }

    /** Upstream's {@code spec_strategy}. */
    private static Arbitrary<Step> specSteps() {
        Arbitrary<Long> counts = Arbitraries.longs().between(1, 10_000);
        return Arbitraries.oneOf(timeSteps(),
                step(BarAggregation.MONTH, 1L, 2L, 3L, 4L, 6L, 12L),
                counts.map(s -> new Step(BarAggregation.TICK, s)),
                counts.map(s -> new Step(BarAggregation.VOLUME, s)),
                counts.map(s -> new Step(BarAggregation.VALUE, s)));
    }

    @Provide
    Arbitrary<BarType> barTypes() {
        Arbitrary<InstrumentId> ids = Combinators.combine(
                Arbitraries.of("AAPL", "BTC-PERP", "EUR/USD", "ES-MINI-4", "MSFT.OQ", "6E",
                        "BTC-PERPETUAL", "BTC-27DEC24-100000-C"),
                Arbitraries.of("SIM", "XNAS", "GLBX", "BINANCE", "DERIBIT"))
                .as((symbol, venue) -> InstrumentId.parse(symbol + "." + venue));
        Arbitrary<PriceType> priceTypes =
                Arbitraries.of(PriceType.BID, PriceType.ASK, PriceType.MID, PriceType.LAST);
        Arbitrary<AggregationSource> sources = Arbitraries.of(AggregationSource.class);
        Arbitrary<BarType> standard = Combinators.combine(ids, specSteps(), priceTypes, sources)
                .as((id, s, priceType, source) ->
                        BarType.of(id, new BarSpecification(s.step(), s.aggregation(), priceType),
                                source));
        return Arbitraries.oneOf(standard, Combinators.combine(standard, timeSteps(), sources)
                .as((t, c, source) -> BarType.ofComposite(t.instrumentId(), t.spec(),
                        t.aggregationSource(), c.step(), c.aggregation(), source)));
    }

    @Property(tries = 1000)
    void barTypeStringRoundTrip(@ForAll("barTypes") BarType barType) {
        assertThat(BarType.parse(barType.toString())).isEqualTo(barType);
    }

    private static final Map<BarAggregation, Long> PERIODS = Map.of(
            BarAggregation.MILLISECOND, 1000L, BarAggregation.SECOND, 60L,
            BarAggregation.MINUTE, 60L, BarAggregation.HOUR, 24L, BarAggregation.MONTH, 12L);

    @Provide
    Arbitrary<BarAggregation> periodic() {
        return Arbitraries.of(PERIODS.keySet().stream().sorted().toList());
    }

    /**
     * A periodic aggregation accepts a step exactly when it divides the period, and is not the
     * period itself, except that 12 months is allowed.
     */
    @Property(tries = 2000)
    void periodicStepRule(@ForAll("periodic") BarAggregation aggregation,
            @ForAll @LongRange(min = 1, max = 2500) long step) {
        long period = PERIODS.get(aggregation);
        boolean valid = period % step == 0
                && (step != period || aggregation == BarAggregation.MONTH);

        if (valid) {
            assertThat(new BarSpecification(step, aggregation, PriceType.LAST).step())
                    .isEqualTo(step);
        } else {
            assertThatThrownBy(() -> new BarSpecification(step, aggregation, PriceType.LAST))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("Invalid step in bar_type.spec.step: " + step
                            + " for aggregation=" + aggregation + ".");
        }
    }

    /** A quote's mid price lies between its bid and ask, at one more decimal. */
    @Property(tries = 2000)
    void quoteMidLiesBetweenBidAndAsk(@ForAll @IntRange(min = 0, max = 8) int precision,
            @ForAll @LongRange(min = -1_000_000_000L, max = 1_000_000_000L) long bid,
            @ForAll @LongRange(min = -1_000_000_000L, max = 1_000_000_000L) long ask) {
        Price bidPrice = Price.parse(BigDecimal.valueOf(bid, precision).toPlainString());
        Price askPrice = Price.parse(BigDecimal.valueOf(ask, precision).toPlainString());
        QuoteTick quote = new QuoteTick(InstrumentId.parse("BTC-PERPETUAL.DERIBIT"), bidPrice,
                askPrice, Quantity.parse("1"), Quantity.parse("1"), 0, 0);

        Price mid = quote.extractPrice(PriceType.MID);

        Price low = bidPrice.compareTo(askPrice) <= 0 ? bidPrice : askPrice;
        Price high = bidPrice.compareTo(askPrice) <= 0 ? askPrice : bidPrice;
        assertThat(mid.compareTo(low)).isGreaterThanOrEqualTo(0);
        assertThat(mid.compareTo(high)).isLessThanOrEqualTo(0);
        assertThat(mid.precision()).isEqualTo((byte) (precision + 1));
        assertThat(new BigDecimal(mid.toString()))
                .isEqualByComparingTo(BigDecimal.valueOf(bid + ask, precision)
                        .divide(BigDecimal.TWO));
    }
}
