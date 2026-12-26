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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's tests of {@code BarSpecification}, {@code BarType} and {@code Bar}. Out of scope:
 * {@code to_trade_ticks} (phase 4), time-bar bounds (phase 8) and serde (phase 6).
 */
class BarTest {

    private static final InstrumentId BINANCE = InstrumentId.parse("BTCUSDT-PERP.BINANCE");

    private static BarSpecification spec(long step, BarAggregation aggregation) {
        return new BarSpecification(step, aggregation, PriceType.LAST);
    }

    // ---------------------------------------------------------------------------------------------
    // BarSpecification
    // ---------------------------------------------------------------------------------------------

    @Test
    void zeroStepThrows() {
        assertThatThrownBy(() -> spec(0, BarAggregation.TICK))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid step: 0 (must be non-zero)");
    }

    @Test
    void nonPeriodicMinuteStepThrows() {
        assertThatThrownBy(() -> spec(7, BarAggregation.MINUTE))
                .hasMessageStartingWith("Invalid step in bar_type.spec.step: 7");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "MILLISECOND|12|Invalid step in bar_type.spec.step: 12 for aggregation=MILLISECOND. step"
                + " must evenly divide 1000",
        "MILLISECOND|1000|Invalid step in bar_type.spec.step: 1000 for aggregation=MILLISECOND."
                + " step must not be 1000",
        "SECOND|50|Invalid step in bar_type.spec.step: 50 for aggregation=SECOND. step must evenly"
                + " divide 60",
        "SECOND|60|Invalid step in bar_type.spec.step: 60 for aggregation=SECOND. step must not be"
                + " 60",
        "MINUTE|40|Invalid step in bar_type.spec.step: 40 for aggregation=MINUTE. step must evenly"
                + " divide 60",
        "MINUTE|60|Invalid step in bar_type.spec.step: 60 for aggregation=MINUTE. step must not be"
                + " 60",
        "HOUR|5|Invalid step in bar_type.spec.step: 5 for aggregation=HOUR. step must evenly divide"
                + " 24",
        "HOUR|13|Invalid step in bar_type.spec.step: 13 for aggregation=HOUR. step must evenly"
                + " divide 24",
        "HOUR|24|Invalid step in bar_type.spec.step: 24 for aggregation=HOUR. step must not be 24",
        "MONTH|5|Invalid step in bar_type.spec.step: 5 for aggregation=MONTH. step must evenly"
                + " divide 12",
    })
    void invalidPeriodicStep(BarAggregation aggregation, long step, String expected) {
        assertThatThrownBy(() -> spec(step, aggregation)).hasMessageStartingWith(expected);
    }

    @Test
    void periodicMessagesAreComplete() {
        assertThatThrownBy(() -> spec(40, BarAggregation.MINUTE)).hasMessage(
                "Invalid step in bar_type.spec.step: 40 for aggregation=MINUTE. step must evenly"
                        + " divide 60 (so it is periodic).");
        assertThatThrownBy(() -> spec(60, BarAggregation.MINUTE)).hasMessage(
                "Invalid step in bar_type.spec.step: 60 for aggregation=MINUTE. step must not be"
                        + " 60. Use higher aggregation unit instead.");
    }

    @ParameterizedTest
    @EnumSource(value = BarAggregation.class, names = {"DAY", "WEEK", "YEAR", "TICK",
        "TICK_IMBALANCE", "TICK_RUNS", "VOLUME", "VOLUME_IMBALANCE", "VOLUME_RUNS", "VALUE",
        "VALUE_IMBALANCE", "VALUE_RUNS", "RENKO"})
    void nonPeriodicStepsAllowed(BarAggregation aggregation) {
        assertThatCode(() -> spec(7, aggregation)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"DAY, 213503", "WEEK, 30500", "YEAR, 584"})
    void acceptsMaxIntervalStep(BarAggregation aggregation, long step) {
        BarSpecification spec = spec(step, aggregation);
        Duration interval = spec.timedelta();
        long intervalNs = interval.getSeconds() * 1_000_000_000L + interval.getNano();

        assertThat(spec.step()).isEqualTo(step);
        assertThat(BarType.of(BINANCE, spec, AggregationSource.INTERNAL).intervalNs())
                .isEqualTo(intervalNs);
        assertThat(Long.compareUnsigned(intervalNs, Long.MAX_VALUE))
                .as("the longest intervals exceed a signed long").isPositive();
    }

    @ParameterizedTest
    @CsvSource({"DAY, 213504", "WEEK, 30501", "YEAR, 585"})
    void rejectsUnrepresentableInterval(BarAggregation aggregation, long step) {
        assertThatThrownBy(() -> spec(step, aggregation))
                .hasMessageContaining("interval overflows nanoseconds");
    }

    @Test
    void acceptsTwelveMonthInterval() {
        BarSpecification spec = spec(12, BarAggregation.MONTH);

        assertThat(spec).isEqualTo(BarSpecification.TWELVE_MONTH_LAST);
        assertThat(spec.timedelta()).isEqualTo(Duration.ofDays(360));
        assertThat(spec.timedelta().toNanos()).isEqualTo(31_104_000_000_000_000L);
    }

    /**
     * Upstream checks {@code try_time_interval} and {@code try_duration_days} directly, and three
     * more tests build a specification without validation to reach the guards in {@code
     * timedelta} and {@code get_bar_interval}. A record's constructor always validates, so here the
     * same steps are refused at construction.
     */
    @Test
    void timeIntervalCoversDerivedMultipliers() {
        long i64Max = Long.MAX_VALUE;

        assertThatThrownBy(() -> spec(i64Max, BarAggregation.WEEK))
                .hasMessageContaining("step overflows i64 days");
        assertThatThrownBy(() -> BarSpecification.tryTimeInterval(-1L, BarAggregation.DAY))
                .hasMessageContaining("step exceeds i64 range");
        assertThatThrownBy(() -> BarSpecification.tryTimeInterval(i64Max, BarAggregation.WEEK))
                .hasMessageContaining("step overflows i64 days");
        assertThatThrownBy(() -> BarSpecification.tryTimeInterval(i64Max, BarAggregation.MONTH))
                .hasMessageContaining("step overflows i64 days");
        assertThatThrownBy(() -> BarSpecification.tryTimeInterval(i64Max, BarAggregation.YEAR))
                .hasMessageContaining("step overflows i64 days");
        assertThatThrownBy(() -> BarSpecification.tryDurationDays(Long.MAX_VALUE))
                .hasMessage("days overflow i64 hours");
        assertThatThrownBy(() -> BarSpecification.tryDurationDays(Long.MAX_VALUE / 24))
                .hasMessage("days exceed signed duration range");
        assertThatThrownBy(() -> spec(-1L, BarAggregation.SECOND))
                .hasMessageContaining("step must evenly divide 60");
        assertThatThrownBy(() -> spec(-1L, BarAggregation.DAY))
                .hasMessageContaining("step exceeds i64 range");
    }

    @Test
    void parseRejectsUnrepresentableInterval() {
        assertThatThrownBy(() -> BarType.parse("BTCUSDT-PERP.BINANCE-30501-WEEK-LAST-INTERNAL"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(BarType.parse("BTCUSDT-PERP.BINANCE-30500-WEEK-LAST-INTERNAL").spec()
                .timedelta()).isEqualTo(Duration.ofDays(213_500));
    }

    @ParameterizedTest
    @CsvSource({
        "MILLISECOND, 1, 1000000", "MILLISECOND, 10, 10000000", "SECOND, 1, 1000000000",
        "SECOND, 15, 15000000000", "MINUTE, 1, 60000000000", "MINUTE, 30, 1800000000000",
        "HOUR, 1, 3600000000000", "HOUR, 4, 14400000000000", "DAY, 1, 86400000000000",
        "DAY, 2, 172800000000000", "WEEK, 1, 604800000000000", "WEEK, 2, 1209600000000000",
        "MONTH, 1, 2592000000000000", "MONTH, 3, 7776000000000000",
        "YEAR, 1, 31536000000000000", "YEAR, 2, 63072000000000000",
    })
    void barInterval(BarAggregation aggregation, long step, long expectedNs) {
        BarType barType = BarType.of(BINANCE, spec(step, aggregation), AggregationSource.INTERNAL);

        assertThat(barType.interval()).isEqualTo(Duration.ofNanos(expectedNs));
        assertThat(barType.intervalNs()).isEqualTo(expectedNs);
    }

    @Test
    void barIntervalOfNonTimeAggregationThrows() {
        BarType barType = BarType.of(BINANCE, spec(1, BarAggregation.TICK),
                AggregationSource.INTERNAL);

        assertThatThrownBy(barType::interval).hasMessage("Aggregation not time based");
        assertThatThrownBy(barType::intervalNs).hasMessage("Aggregation not time based");
        assertThatThrownBy(() -> spec(1, BarAggregation.TICK_IMBALANCE).timedelta())
                .hasMessage("Timedelta not supported for aggregation type: TickImbalance");
    }

    @Test
    void aggregationPredicates() {
        assertThat(spec(1, BarAggregation.MINUTE).isTimeAggregated()).isTrue();
        assertThat(spec(1, BarAggregation.TICK).isThresholdAggregated()).isTrue();
        assertThat(spec(1, BarAggregation.TICK_RUNS).isInformationAggregated()).isTrue();
        assertThat(spec(1, BarAggregation.RENKO).isTimeAggregated()).isFalse();
        assertThat(spec(1, BarAggregation.RENKO).isThresholdAggregated()).isFalse();
        assertThat(spec(1, BarAggregation.RENKO).isInformationAggregated()).isFalse();
    }

    @Test
    void barSpecStringReprs() {
        assertThat(new BarSpecification(1, BarAggregation.MINUTE, PriceType.BID))
                .hasToString("1-MINUTE-BID");
    }

    // ---------------------------------------------------------------------------------------------
    // BarType
    // ---------------------------------------------------------------------------------------------

    @Test
    void barTypeParseValid() {
        String input = "BTCUSDT-PERP.BINANCE-1-MINUTE-LAST-EXTERNAL";
        BarType barType = BarType.parse(input);

        assertThat(barType.instrumentId()).isEqualTo(BINANCE);
        assertThat(barType.spec()).isEqualTo(spec(1, BarAggregation.MINUTE));
        assertThat(barType.aggregationSource()).isEqualTo(AggregationSource.EXTERNAL);
        assertThat(barType).isEqualTo(BarType.parse(input)).hasToString(input);
    }

    @ParameterizedTest
    @CsvSource({
        "BTCUSDT-PERP.BINANCE-1-MINUTE-LAST-EXTERNAL, true, false",
        "BTCUSDT-PERP.BINANCE-1-MINUTE-LAST-INTERNAL, false, true",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL, false, true",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-EXTERNAL@1-MINUTE-INTERNAL, true, false",
    })
    void aggregationSourcePredicates(String input, boolean external, boolean internal) {
        BarType barType = BarType.parse(input);

        assertThat(barType.isExternallyAggregated()).isEqualTo(external);
        assertThat(barType.isInternallyAggregated()).isEqualTo(internal);
    }

    @Test
    void compositeAggregationSourcePredicatesTrackInner() {
        BarType barType =
                BarType.parse("BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL");

        assertThat(barType.isInternallyAggregated()).isTrue();
        assertThat(barType.isExternallyAggregated()).isFalse();
        assertThat(barType.composite().isExternallyAggregated()).isTrue();
        assertThat(barType.composite().isInternallyAggregated()).isFalse();
    }

    @Test
    void parseWithUtf8Symbol() {
        String input = "T\u00cbST-P\u00c9RP.BINANCE-1-MINUTE-LAST-EXTERNAL";
        BarType barType = BarType.parse(input);

        assertThat(barType.instrumentId())
                .isEqualTo(InstrumentId.parse("T\u00cbST-P\u00c9RP.BINANCE"));
        assertThat(barType.spec()).isEqualTo(spec(1, BarAggregation.MINUTE));
        assertThat(barType).hasToString(input);
    }

    @Test
    void compositeParseValid() {
        String input = "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL";
        BarType barType = BarType.parse(input);
        BarType standard = barType.standard();
        BarType composite = barType.composite();

        assertThat(barType.instrumentId()).isEqualTo(BINANCE);
        assertThat(barType.spec()).isEqualTo(spec(2, BarAggregation.MINUTE));
        assertThat(barType.aggregationSource()).isEqualTo(AggregationSource.INTERNAL);
        assertThat(barType).isEqualTo(BarType.parse(input)).hasToString(input);
        assertThat(barType.isComposite()).isTrue();
        assertThat(standard.spec()).isEqualTo(spec(2, BarAggregation.MINUTE));
        assertThat(standard.aggregationSource()).isEqualTo(AggregationSource.INTERNAL);
        assertThat(standard.isStandard()).isTrue();
        assertThat(composite.spec()).isEqualTo(spec(1, BarAggregation.MINUTE));
        assertThat(composite.aggregationSource()).isEqualTo(AggregationSource.EXTERNAL);
        assertThat(composite)
                .isEqualTo(BarType.parse("BTCUSDT-PERP.BINANCE-1-MINUTE-LAST-EXTERNAL"));
        assertThat(composite.isStandard()).isTrue();
        assertThat(standard.composite()).isSameAs(standard);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "BTCUSDT-PERP-1-MINUTE-LAST-INTERNAL|BTCUSDT-PERP|0",
        "BTCUSDT-PERP.BINANCE-INVALID-MINUTE-LAST-INTERNAL|INVALID|1",
        "BTCUSDT-PERP.BINANCE-60-MINUTE-LAST-INTERNAL|60|1",
        "BTCUSDT-PERP.BINANCE-1-INVALID-LAST-INTERNAL|INVALID|2",
        "BTCUSDT-PERP.BINANCE-1-MINUTE-INVALID-INTERNAL|INVALID|3",
        "BTCUSDT-PERP.BINANCE-1-MINUTE-BID-INVALID|INVALID|4",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@INVALID-MINUTE-EXTERNAL|INVALID|5",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@60-MINUTE-EXTERNAL|60|5",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-INVALID-EXTERNAL|INVALID|6",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE-INVALID|INVALID|7",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL@1-HOUR-EXTERNAL"
                + "|1-HOUR-EXTERNAL|5",
    })
    void parseInvalidToken(String input, String token, int position) {
        assertThatThrownBy(() -> BarType.parse(input))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Error parsing `BarType` from '" + input + "', invalid token: '"
                        + token + "' at position " + position);
    }

    /** Fewer than five pieces, or fewer than three after the {@code @}: an empty token. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "BTCUSDT.BINANCE-1-MINUTE-LAST|0",
        "|0",
        "BTCUSDT-PERP.BINANCE-2-MINUTE-LAST-INTERNAL@1-MINUTE|5",
    })
    void parseTooFewPieces(String input, int position) {
        String value = input == null ? "" : input;
        assertThatThrownBy(() -> BarType.parse(value)).hasMessage("Error parsing `BarType` from '"
                + value + "', invalid token: '' at position " + position);
    }

    /** Rust's {@code usize::from_str}: an optional plus sign, ASCII digits only. */
    @ParameterizedTest
    @ValueSource(strings = {"+1", "01"})
    void parseStepAcceptsRustUsizeForms(String step) {
        assertThat(BarType.parse("ESM4.XCME-" + step + "-MINUTE-LAST-EXTERNAL").spec().step())
                .isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"+", " 1", "1.5", "\u0661", "18446744073709551616"})
    void parseStepRejectsOtherForms(String step) {
        assertThatThrownBy(() -> BarType.parse("ESM4.XCME-" + step + "-TICK-LAST-EXTERNAL"))
                .hasMessageEndingWith("at position 1");
    }

    /** A {@code usize} step beyond {@code i64::MAX} is valid for a tick bar, as upstream. */
    @Test
    void parseKeepsUnsignedStep() {
        BarType barType = BarType.parse("ESM4.XCME-18446744073709551615-TICK-LAST-EXTERNAL");

        assertThat(barType.spec().step()).isEqualTo(-1L);
        assertThat(barType).hasToString("ESM4.XCME-18446744073709551615-TICK-LAST-EXTERNAL");
        assertThat(barType.spec().compareTo(spec(1, BarAggregation.TICK))).isPositive();
    }

    @Test
    void barTypeEquality() {
        BarSpecification spec = new BarSpecification(1, BarAggregation.MINUTE, PriceType.BID);
        BarType barType1 = BarType.of(InstrumentId.parse("AUD/USD.SIM"), spec,
                AggregationSource.EXTERNAL);
        BarType barType2 = BarType.of(InstrumentId.parse("AUD/USD.SIM"), spec,
                AggregationSource.EXTERNAL);
        BarType barType3 = BarType.of(InstrumentId.parse("GBP/USD.SIM"), spec,
                AggregationSource.EXTERNAL);

        assertThat(barType1).isEqualTo(barType2).hasSameHashCodeAs(barType2);
        assertThat(barType1).isNotEqualTo(barType3);
    }

    @Test
    void idSpecKeyIgnoresAggregationSource() {
        BarType external = BarType.parse("ESM4.XCME-1-MINUTE-LAST-EXTERNAL");
        BarType internal = BarType.parse("ESM4.XCME-1-MINUTE-LAST-INTERNAL");

        assertThat(external).isNotEqualTo(internal);
        assertThat(external.idSpecKey()).isEqualTo(internal.idSpecKey());
        assertThat(external.idSpecKey().instrumentId()).isEqualTo(external.instrumentId());
        assertThat(external.idSpecKey().spec()).isEqualTo(external.spec());
    }

    @Test
    void barTypeComparison() {
        BarSpecification spec = new BarSpecification(1, BarAggregation.MINUTE, PriceType.BID);
        BarSpecification spec2 = new BarSpecification(2, BarAggregation.MINUTE, PriceType.BID);
        InstrumentId aud = InstrumentId.parse("AUD/USD.SIM");
        InstrumentId gbp = InstrumentId.parse("GBP/USD.SIM");
        BarType barType1 = BarType.of(aud, spec, AggregationSource.EXTERNAL);
        BarType barType2 = BarType.of(aud, spec, AggregationSource.EXTERNAL);
        BarType barType3 = BarType.of(gbp, spec, AggregationSource.EXTERNAL);
        BarType barType4 = BarType.ofComposite(gbp, spec2, AggregationSource.INTERNAL, 1,
                BarAggregation.MINUTE, AggregationSource.EXTERNAL);

        assertThat(barType1.compareTo(barType2)).isZero();
        assertThat(barType1.compareTo(barType3)).isNegative();
        assertThat(barType3.compareTo(barType1)).isPositive();
        assertThat(barType4.compareTo(barType1)).isPositive();
        assertThat(barType4.compareTo(barType3)).isPositive();
    }

    /** Upstream's derived {@code Ord}: composites with equal standard parts order by their fields. */
    @Test
    void compositeOrderingBreaksTiesFieldByField() {
        List<String> sorted = Stream.of(
                "X.Y-1-HOUR-LAST-INTERNAL@30-MINUTE-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-MINUTE-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-MINUTE-EXTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-SECOND-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL",
                "X.Y-1-HOUR-LAST-EXTERNAL@15-MINUTE-INTERNAL")
                .map(BarType::parse).sorted().map(BarType::toString).toList();

        assertThat(sorted).containsExactly(
                "X.Y-1-HOUR-LAST-INTERNAL",
                "X.Y-1-HOUR-LAST-EXTERNAL@15-MINUTE-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-SECOND-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-MINUTE-EXTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@15-MINUTE-INTERNAL",
                "X.Y-1-HOUR-LAST-INTERNAL@30-MINUTE-INTERNAL");
    }

    @Test
    void twelveMonthRoundTrips() {
        BarType barType = BarType.of(InstrumentId.parse("BTC-USDT.OKX"),
                BarSpecification.TWELVE_MONTH_LAST, AggregationSource.EXTERNAL);

        assertThat(BarType.parse(barType.toString())).isEqualTo(barType);
        assertThat(spec(12, BarAggregation.MONTH)).isEqualTo(BarSpecification.TWELVE_MONTH_LAST);
    }

    @Test
    void newCompositeCheckedInvalidStep() {
        BarSpecification spec = new BarSpecification(5, BarAggregation.MINUTE, PriceType.BID);

        assertThatThrownBy(() -> BarType.ofComposite(InstrumentId.parse("AUD/USD.SIM"), spec,
                AggregationSource.INTERNAL, 0, BarAggregation.MINUTE, AggregationSource.EXTERNAL))
                .hasMessage("Invalid step: 0 (must be non-zero)");
    }

    // ---------------------------------------------------------------------------------------------
    // Bar
    // ---------------------------------------------------------------------------------------------

    @Test
    void barNew() {
        BarType barType = BarType.parse("AAPL.XNAS-1-MINUTE-LAST-INTERNAL");
        Bar bar = new Bar(barType, Price.parse("100.0"), Price.parse("105.0"),
                Price.parse("95.0"), Price.parse("102.0"), Quantity.parse("1000"), 1_000_000,
                2_000_000);

        assertThat(bar.barType()).isEqualTo(barType);
        assertThat(bar.instrumentId()).isEqualTo(InstrumentId.parse("AAPL.XNAS"));
        assertThat(bar.open()).isEqualTo(Price.parse("100.0"));
        assertThat(bar.high()).isEqualTo(Price.parse("105.0"));
        assertThat(bar.low()).isEqualTo(Price.parse("95.0"));
        assertThat(bar.close()).isEqualTo(Price.parse("102.0"));
        assertThat(bar.volume()).isEqualTo(Quantity.parse("1000"));
        assertThat(bar.tsEvent()).isEqualTo(1_000_000);
        assertThat(((Data) bar).tsInit()).isEqualTo(2_000_000);
        assertThat(bar).hasToString(
                "AAPL.XNAS-1-MINUTE-LAST-INTERNAL,100.0,105.0,95.0,102.0,1000,1000000");
    }

    @ParameterizedTest
    @CsvSource({
        "100.0, 90.0, 95.0, 92.0, high >= open",
        "100.0, 105.0, 110.0, 102.0, high >= low",
        "100.0, 105.0, 95.0, 110.0, high >= close",
        "100.0, 105.0, 95.0, 90.0, low <= close",
        "100.0, 110.0, 105.0, 108.0, low <= open",
        "100.0, 90.0, 110.0, 120.0, high >= open",
    })
    void barNewCheckedConditions(String open, String high, String low, String close,
            String expected) {
        BarType barType = BarType.parse("AAPL.XNAS-1-MINUTE-LAST-INTERNAL");

        assertThatThrownBy(() -> new Bar(barType, Price.parse(open), Price.parse(high),
                Price.parse(low), Price.parse(close), Quantity.parse("1000"), 1_000_000,
                2_000_000)).isInstanceOf(IllegalArgumentException.class).hasMessage(expected);
    }

    /**
     * Upstream's {@code test_bar_equality} builds its bars as struct literals with low above open,
     * which the checked constructor refuses; here the bars are valid, and differ in the open.
     */
    @Test
    void barEquality() {
        BarType barType = BarType.of(InstrumentId.parse("AUDUSD.SIM"),
                new BarSpecification(1, BarAggregation.MINUTE, PriceType.BID),
                AggregationSource.EXTERNAL);
        Bar bar1 = new Bar(barType, Price.parse("1.00001"), Price.parse("1.00004"),
                Price.parse("1.00000"), Price.parse("1.00003"), Quantity.parse("100000"), 0, 1);
        Bar bar2 = new Bar(barType, Price.parse("1.00000"), Price.parse("1.00004"),
                Price.parse("1.00000"), Price.parse("1.00003"), Quantity.parse("100000"), 0, 1);

        assertThat(bar1).isEqualTo(new Bar(barType, Price.parse("1.00001"),
                Price.parse("1.00004"), Price.parse("1.00000"), Price.parse("1.00003"),
                Quantity.parse("100000"), 0, 1));
        assertThat(bar1).isNotEqualTo(bar2);
    }
}
