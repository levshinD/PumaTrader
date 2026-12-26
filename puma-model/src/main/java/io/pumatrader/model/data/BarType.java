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

import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import java.time.Duration;

/**
 * The type of a bar: an instrument, a {@link BarSpecification} and an aggregation source, and for a
 * composite bar also the specification and source of the bars it is built from.
 *
 * <p>The string form is {@code BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL}, and for a composite
 * {@code BTC-PERPETUAL.DERIBIT-2-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL}. Ordering is upstream's
 * derived order: standard before composite, then field by field.
 */
public sealed interface BarType extends Comparable<BarType> permits BarType.Standard,
        BarType.Composite {

    /** The instrument the bars are for. */
    InstrumentId instrumentId();

    /** How the bars are aggregated. */
    BarSpecification spec();

    /** Where the bars are aggregated. */
    AggregationSource aggregationSource();

    /**
     * A standard bar type.
     *
     * @param instrumentId the instrument
     * @param spec the bar specification
     * @param aggregationSource where the bars are aggregated
     */
    record Standard(InstrumentId instrumentId, BarSpecification spec,
            AggregationSource aggregationSource) implements BarType {

        @Override
        public String toString() {
            return instrumentId + "-" + spec + "-" + aggregationSource;
        }
    }

    /**
     * A composite bar type: bars of {@code spec} built from bars of the composite step and
     * aggregation, at the same price type.
     *
     * @param instrumentId the instrument
     * @param spec the bar specification
     * @param aggregationSource where the bars are aggregated
     * @param compositeStep the step of the source bars, unsigned
     * @param compositeAggregation the aggregation of the source bars
     * @param compositeAggregationSource where the source bars are aggregated
     */
    record Composite(InstrumentId instrumentId, BarSpecification spec,
            AggregationSource aggregationSource, long compositeStep,
            BarAggregation compositeAggregation, AggregationSource compositeAggregationSource)
            implements BarType {

        /**
         * Checks the source bars' specification eagerly, so {@link #composite()} cannot fail
         * ({@code new_composite_checked}).
         *
         * @throws IllegalArgumentException with upstream's message if it is invalid
         */
        public Composite {
            new BarSpecification(compositeStep, compositeAggregation, spec.priceType());
        }

        @Override
        public String toString() {
            return instrumentId + "-" + spec + "-" + aggregationSource + "@"
                    + Long.toUnsignedString(compositeStep) + "-" + compositeAggregation + "-"
                    + compositeAggregationSource;
        }
    }

    /** A standard bar type ({@code BarType::new}). */
    static BarType of(InstrumentId instrumentId, BarSpecification spec,
            AggregationSource aggregationSource) {
        return new Standard(instrumentId, spec, aggregationSource);
    }

    /**
     * A composite bar type ({@code new_composite_checked}).
     *
     * @throws IllegalArgumentException if the source bars' specification is invalid
     */
    static BarType ofComposite(InstrumentId instrumentId, BarSpecification spec,
            AggregationSource aggregationSource, long compositeStep,
            BarAggregation compositeAggregation, AggregationSource compositeAggregationSource) {
        return new Composite(instrumentId, spec, aggregationSource, compositeStep,
                compositeAggregation, compositeAggregationSource);
    }

    /** Whether this is a standard bar type. */
    default boolean isStandard() {
        return this instanceof Standard;
    }

    /** Whether this is a composite bar type. */
    default boolean isComposite() {
        return this instanceof Composite;
    }

    /** Whether the bars are aggregated outside the platform. */
    default boolean isExternallyAggregated() {
        return aggregationSource() == AggregationSource.EXTERNAL;
    }

    /** Whether the bars are aggregated inside the platform. */
    default boolean isInternallyAggregated() {
        return aggregationSource() == AggregationSource.INTERNAL;
    }

    /** The standard part: this type itself, or a composite without its source bars. */
    default BarType standard() {
        return switch (this) {
            case Standard s -> s;
            case Composite c -> new Standard(c.instrumentId(), c.spec(), c.aggregationSource());
        };
    }

    /**
     * The source bars' type: for a composite, the composite step and aggregation at this price
     * type, aggregated at the composite source; a standard type is returned as it is, as upstream.
     */
    default BarType composite() {
        return switch (this) {
            case Standard s -> s;
            case Composite c -> new Standard(c.instrumentId(),
                    new BarSpecification(c.compositeStep(), c.compositeAggregation(),
                            c.spec().priceType()),
                    c.compositeAggregationSource());
        };
    }

    /**
     * The instrument and specification, ignoring the aggregation source ({@code id_spec_key}).
     *
     * @param instrumentId the instrument
     * @param spec the bar specification
     */
    record IdSpecKey(InstrumentId instrumentId, BarSpecification spec) { }

    /** The instrument and specification, ignoring the aggregation source. */
    default IdSpecKey idSpecKey() {
        return new IdSpecKey(instrumentId(), spec());
    }

    /**
     * The bar interval ({@code get_bar_interval}). Months count 30 days and years 365.
     *
     * @throws IllegalStateException if the aggregation is not time based
     */
    default Duration interval() {
        if (!spec().isTimeAggregated()) {
            throw new IllegalStateException("Aggregation not time based");
        }
        return spec().timedelta();
    }

    /**
     * The bar interval in nanoseconds ({@code get_bar_interval_ns}), as an unsigned {@code long}:
     * upstream's {@code DurationNanos} is a {@code u64}, and the longest valid intervals exceed
     * {@link Long#MAX_VALUE}.
     *
     * @throws IllegalStateException if the aggregation is not time based
     */
    default long intervalNs() {
        Duration interval = interval();
        return interval.getSeconds() * 1_000_000_000L + interval.getNano();
    }

    /** Upstream's derived order. */
    @Override
    default int compareTo(BarType other) {
        return BarTypeSupport.compare(this, other);
    }

    /**
     * Parses upstream's string form ({@code FromStr}).
     *
     * @throws IllegalArgumentException with upstream's message, naming the invalid token and its
     *     position, if the string is not a bar type
     */
    static BarType parse(String value) {
        return BarTypeSupport.parse(value);
    }
}
