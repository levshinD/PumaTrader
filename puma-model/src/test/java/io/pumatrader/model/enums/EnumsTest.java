// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class EnumsTest {

    /** One enum's constants, its parser and its value lookup. */
    private record Spec(List<Enum<?>> constants, Function<String, ?> parse, IntFunction<?> fromValue,
            Function<Enum<?>, Integer> value) {
    }

    private static final Map<String, Spec> SPECS = Map.ofEntries(
            spec("AggregationSource", AggregationSource.values(), AggregationSource::parse,
                    AggregationSource::fromValue, e -> ((AggregationSource) e).value()),
            spec("AggressorSide", AggressorSide.values(), AggressorSide::parse,
                    AggressorSide::fromValue, e -> ((AggressorSide) e).value()),
            spec("BarAggregation", BarAggregation.values(), BarAggregation::parse,
                    BarAggregation::fromValue, e -> ((BarAggregation) e).value()),
            spec("PriceType", PriceType.values(), PriceType::parse, PriceType::fromValue,
                    e -> ((PriceType) e).value()),
            spec("AccountType", AccountType.values(), AccountType::parse, AccountType::fromValue,
                    e -> ((AccountType) e).value()),
            spec("AssetClass", AssetClass.values(), AssetClass::parse, AssetClass::fromValue,
                    e -> ((AssetClass) e).value()),
            spec("ContingencyType", ContingencyType.values(), ContingencyType::parse,
                    ContingencyType::fromValue, e -> ((ContingencyType) e).value()),
            spec("CurrencyType", CurrencyType.values(), CurrencyType::parse, CurrencyType::fromValue,
                    e -> ((CurrencyType) e).value()),
            spec("ExerciseStyle", ExerciseStyle.values(), ExerciseStyle::parse, ExerciseStyle::fromValue,
                    e -> ((ExerciseStyle) e).value()),
            spec("InstrumentClass", InstrumentClass.values(), InstrumentClass::parse,
                    InstrumentClass::fromValue, e -> ((InstrumentClass) e).value()),
            spec("LiquiditySide", LiquiditySide.values(), LiquiditySide::parse,
                    LiquiditySide::fromValue, e -> ((LiquiditySide) e).value()),
            spec("OmsType", OmsType.values(), OmsType::parse, OmsType::fromValue,
                    e -> ((OmsType) e).value()),
            spec("OptionKind", OptionKind.values(), OptionKind::parse, OptionKind::fromValue,
                    e -> ((OptionKind) e).value()),
            spec("OptionPremiumStyle", OptionPremiumStyle.values(), OptionPremiumStyle::parse, OptionPremiumStyle::fromValue,
                    e -> ((OptionPremiumStyle) e).value()),
            spec("OrderSide", OrderSide.values(), OrderSide::parse, OrderSide::fromValue,
                    e -> ((OrderSide) e).value()),
            spec("OrderStatus", OrderStatus.values(), OrderStatus::parse, OrderStatus::fromValue,
                    e -> ((OrderStatus) e).value()),
            spec("OrderType", OrderType.values(), OrderType::parse, OrderType::fromValue,
                    e -> ((OrderType) e).value()),
            spec("PositionSide", PositionSide.values(), PositionSide::parse,
                    PositionSide::fromValue, e -> ((PositionSide) e).value()),
            spec("SettlementType", SettlementType.values(), SettlementType::parse, SettlementType::fromValue,
                    e -> ((SettlementType) e).value()),
            spec("TimeInForce", TimeInForce.values(), TimeInForce::parse, TimeInForce::fromValue,
                    e -> ((TimeInForce) e).value()),
            spec("TrailingOffsetType", TrailingOffsetType.values(), TrailingOffsetType::parse,
                    TrailingOffsetType::fromValue, e -> ((TrailingOffsetType) e).value()),
            spec("TriggerType", TriggerType.values(), TriggerType::parse, TriggerType::fromValue,
                    e -> ((TriggerType) e).value()));

    /**
     * Printed by the oracle, {@code nautilus-trader==2.0.0rc11}: each enum's numeric value and
     * name, in value order. One entry comes from the pinned source instead, where the wheel is
     * behind it: {@code PriceType::Index = 6} ({@code crates/model/src/enums.rs} at 3bc9d273) is
     * not in the wheel.
     */
    private static final Map<String, String> ORACLE = Map.ofEntries(
            Map.entry("AggregationSource", "1 EXTERNAL, 2 INTERNAL"),
            Map.entry("AggressorSide", "0 NO_AGGRESSOR, 1 BUY, 2 SELL"),
            Map.entry("BarAggregation", "1 TICK, 2 TICK_IMBALANCE, 3 TICK_RUNS, 4 VOLUME,"
                    + " 5 VOLUME_IMBALANCE, 6 VOLUME_RUNS, 7 VALUE, 8 VALUE_IMBALANCE,"
                    + " 9 VALUE_RUNS, 10 MILLISECOND, 11 SECOND, 12 MINUTE, 13 HOUR, 14 DAY,"
                    + " 15 WEEK, 16 MONTH, 17 YEAR, 18 RENKO"),
            Map.entry("PriceType", "1 BID, 2 ASK, 3 MID, 4 LAST, 5 MARK, 6 INDEX"),
            Map.entry("AccountType", "1 CASH, 2 MARGIN, 3 BETTING, 4 WALLET"),
            Map.entry("AssetClass", "1 FX, 2 EQUITY, 3 COMMODITY, 4 DEBT, 5 INDEX, 6 CRYPTOCURRENCY,"
                    + " 7 ALTERNATIVE"),
            Map.entry("ContingencyType", "1 OCO, 2 OTO, 3 OUO"),
            Map.entry("CurrencyType", "1 CRYPTO, 2 FIAT, 3 COMMODITY_BACKED"),
            Map.entry("ExerciseStyle", "1 AMERICAN, 2 EUROPEAN, 3 BERMUDAN"),
            Map.entry("InstrumentClass", "1 SPOT, 2 SWAP, 3 FUTURE, 4 FUTURES_SPREAD, 5 FORWARD,"
                    + " 6 CFD, 7 BOND, 8 OPTION, 9 OPTION_SPREAD, 10 WARRANT, 11 SPORTS_BETTING,"
                    + " 12 BINARY_OPTION"),
            Map.entry("LiquiditySide", "0 NO_LIQUIDITY_SIDE, 1 MAKER, 2 TAKER"),
            Map.entry("OmsType", "0 UNSPECIFIED, 1 NETTING, 2 HEDGING"),
            Map.entry("OptionKind", "1 CALL, 2 PUT"),
            Map.entry("OptionPremiumStyle", "1 UPFRONT, 2 FUTURES_STYLE"),
            Map.entry("OrderSide", "1 BUY, 2 SELL"),
            Map.entry("OrderStatus", "1 INITIALIZED, 2 DENIED, 3 EMULATED, 4 RELEASED, 5 SUBMITTED,"
                    + " 6 ACCEPTED, 7 REJECTED, 8 CANCELED, 9 EXPIRED, 10 TRIGGERED,"
                    + " 11 PENDING_UPDATE, 12 PENDING_CANCEL, 13 PARTIALLY_FILLED, 14 FILLED,"
                    + " 15 VOIDED"),
            Map.entry("OrderType", "1 MARKET, 2 LIMIT, 3 STOP_MARKET, 4 STOP_LIMIT,"
                    + " 5 MARKET_TO_LIMIT, 6 MARKET_IF_TOUCHED, 7 LIMIT_IF_TOUCHED,"
                    + " 8 TRAILING_STOP_MARKET, 9 TRAILING_STOP_LIMIT"),
            Map.entry("PositionSide", "1 FLAT, 2 LONG, 3 SHORT"),
            Map.entry("SettlementType", "1 CASH, 2 PHYSICAL"),
            Map.entry("TimeInForce", "1 GTC, 2 IOC, 3 FOK, 4 GTD, 5 DAY, 6 AT_THE_OPEN,"
                    + " 7 AT_THE_CLOSE"),
            Map.entry("TrailingOffsetType", "1 PRICE, 2 BASIS_POINTS, 3 TICKS, 4 PRICE_TIER"),
            Map.entry("TriggerType", "1 DEFAULT, 2 LAST_PRICE, 3 MARK_PRICE, 4 INDEX_PRICE,"
                    + " 5 BID_ASK, 6 DOUBLE_LAST, 7 DOUBLE_BID_ASK, 8 LAST_OR_BID_ASK,"
                    + " 9 MID_POINT"));

    private static Map.Entry<String, Spec> spec(String name, Enum<?>[] constants,
            Function<String, ?> parse, IntFunction<?> fromValue,
            Function<Enum<?>, Integer> value) {
        return Map.entry(name, new Spec(List.of(constants), parse, fromValue, value));
    }

    @Test
    void valuesAndNamesMatchTheOracle() {
        assertThat(SPECS.keySet()).isEqualTo(ORACLE.keySet());
        for (Map.Entry<String, Spec> entry : SPECS.entrySet()) {
            Spec spec = entry.getValue();
            String actual = spec.constants().stream()
                    .map(c -> spec.value().apply(c) + " " + c)
                    .collect(Collectors.joining(", "));
            assertThat(actual).as(entry.getKey()).isEqualTo(ORACLE.get(entry.getKey()));
        }
    }

    @Test
    void parseIgnoresAsciiCaseAndRoundTrips() {
        for (Map.Entry<String, Spec> entry : SPECS.entrySet()) {
            Spec spec = entry.getValue();
            for (Enum<?> constant : spec.constants()) {
                String name = constant.toString();
                assertThat(spec.parse().apply(name)).as(name).isSameAs(constant);
                assertThat(spec.parse().apply(name.toLowerCase(java.util.Locale.ROOT))).isSameAs(constant);
                assertThat(spec.fromValue().apply(spec.value().apply(constant)))
                        .isEqualTo(java.util.Optional.of(constant));
            }
            assertThatThrownBy(() -> spec.parse().apply("INVALID"))
                    .hasMessage("Matching variant not found");
            assertThatThrownBy(() -> spec.parse().apply("")).isInstanceOf(IllegalArgumentException.class);
            assertThat(spec.fromValue().apply(255)).isEqualTo(java.util.Optional.empty());
        }
    }

    @Test
    void caseFoldingIsAsciiOnly() {
        assertThat(OrderSide.parse("sElL")).isEqualTo(OrderSide.SELL);
        // U+017F (long s) upper-cases to S in Java, but strum folds ASCII only.
        assertThatThrownBy(() -> OrderSide.parse("\u017FELL"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TimeInForce.parse("gtc ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void orderSideOpposite() {
        assertThat(OrderSide.BUY.opposite()).isEqualTo(OrderSide.SELL);
        assertThat(OrderSide.SELL.opposite()).isEqualTo(OrderSide.BUY);
    }

    @Test
    void optionalEnumsUseUpstreamNoneTokens() {
        assertThat(OrderSide.format(null)).isEqualTo("NO_ORDER_SIDE");
        assertThat(PositionSide.format(null)).isEqualTo("NO_POSITION_SIDE");
        assertThat(ContingencyType.format(null)).isEqualTo("NO_CONTINGENCY");
        assertThat(TriggerType.format(null)).isEqualTo("NO_TRIGGER");
        assertThat(TrailingOffsetType.format(null)).isEqualTo("NO_TRAILING_OFFSET");
        assertThat(TrailingOffsetType.parseOptional("no_trailing_offset")).isNull();
        assertThat(TrailingOffsetType.parseOptional("TICKS")).isEqualTo(TrailingOffsetType.TICKS);
        assertThat(TriggerType.format(TriggerType.LAST_PRICE)).isEqualTo("LAST_PRICE");
        assertThat(OrderSide.parseOptional("NO_ORDER_SIDE")).isNull();
        assertThat(OrderSide.parseOptional("no_order_side")).isNull();
        assertThat(PositionSide.parseOptional("LONG")).isEqualTo(PositionSide.LONG);
        assertThat(ContingencyType.parseOptional("NO_CONTINGENCY")).isNull();
        assertThat(TriggerType.parseOptional("LAST_PRICE")).isEqualTo(TriggerType.LAST_PRICE);
        assertThatThrownBy(() -> ContingencyType.parseOptional("INVALID"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TriggerType.parseOptional("INVALID"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void orderStatusGroups() {
        assertThat(matching(OrderStatus::isOpen)).containsExactly(OrderStatus.ACCEPTED,
                OrderStatus.TRIGGERED, OrderStatus.PENDING_UPDATE, OrderStatus.PENDING_CANCEL,
                OrderStatus.PARTIALLY_FILLED);
        assertThat(matching(OrderStatus::isClosed)).containsExactly(OrderStatus.DENIED,
                OrderStatus.REJECTED, OrderStatus.CANCELED, OrderStatus.EXPIRED, OrderStatus.FILLED,
                OrderStatus.VOIDED);
        assertThat(matching(OrderStatus::isInflight)).containsExactly(OrderStatus.SUBMITTED,
                OrderStatus.PENDING_UPDATE, OrderStatus.PENDING_CANCEL);
        assertThat(matching(OrderStatus::isCancellable)).containsExactly(OrderStatus.ACCEPTED,
                OrderStatus.TRIGGERED, OrderStatus.PENDING_UPDATE, OrderStatus.PARTIALLY_FILLED);
    }

    @Test
    void openAndClosedNeverOverlap() {
        for (OrderStatus status : OrderStatus.values()) {
            assertThat(status.isOpen() && status.isClosed()).as(status.toString()).isFalse();
        }
    }

    private static List<OrderStatus> matching(java.util.function.Predicate<OrderStatus> test) {
        return Arrays.stream(OrderStatus.values()).filter(test).toList();
    }

    @ParameterizedTest
    @CsvSource({"FUTURE, true", "OPTION, true", "FUTURES_SPREAD, true", "OPTION_SPREAD, true",
        "SPOT, false", "SWAP, false", "FORWARD, false", "CFD, false", "BOND, false", "WARRANT, false",
        "SPORTS_BETTING, false", "BINARY_OPTION, false"})
    void allowsNegativePrice(InstrumentClass instrumentClass, boolean expected) {
        assertThat(instrumentClass.allowsNegativePrice()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"OPTION, true", "OPTION_SPREAD, true", "BINARY_OPTION, true", "WARRANT, true",
        "SPOT, false", "SWAP, false", "FUTURE, false", "FUTURES_SPREAD, false", "FORWARD, false",
        "CFD, false", "BOND, false", "SPORTS_BETTING, false"})
    void isPremiumBased(InstrumentClass instrumentClass, boolean expected) {
        assertThat(instrumentClass.isPremiumBased()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"OPTION, true, false", "OPTION_SPREAD, true, false", "BINARY_OPTION, true, false",
        "WARRANT, true, false", "SPOT, true, true", "SWAP, true, true", "FUTURE, true, true",
        "FUTURES_SPREAD, true, true", "FORWARD, true, true", "CFD, true, true", "BOND, true, true",
        "SPORTS_BETTING, true, true", "FUTURE, false, false", "OPTION, false, false"})
    void dividesNotionalByPrice(InstrumentClass instrumentClass, boolean inverse, boolean expected) {
        assertThat(instrumentClass.dividesNotionalByPrice(inverse)).isEqualTo(expected);
    }

    @Test
    void hasExpiration() {
        assertThat(EnumSet.allOf(InstrumentClass.class).stream()
                .filter(InstrumentClass::hasExpiration).toList())
                .containsExactly(InstrumentClass.FUTURE, InstrumentClass.FUTURES_SPREAD,
                        InstrumentClass.OPTION, InstrumentClass.OPTION_SPREAD);
    }

    @ParameterizedTest
    @CsvSource({"FUT, FUTURE", "FUTURE, FUTURE", "OPT, OPTION", "OPTION, OPTION"})
    void parentSuffixes(String suffix, InstrumentClass expected) {
        assertThat(InstrumentClass.fromParentSuffix(suffix)).contains(expected);
    }

    @Test
    void unknownParentSuffixes() {
        assertThat(InstrumentClass.fromParentSuffix("fut")).isEmpty();
        assertThat(InstrumentClass.fromParentSuffix("UNKNOWN")).isEmpty();
        assertThat(InstrumentClass.FUTURE.parentSuffix()).contains("FUT");
        assertThat(InstrumentClass.OPTION.parentSuffix()).contains("OPT");
        assertThat(InstrumentClass.SPOT.parentSuffix()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(InstrumentClass.class)
    void parentSuffixRoundTrips(InstrumentClass instrumentClass) {
        instrumentClass.parentSuffix().ifPresent(suffix ->
                assertThat(InstrumentClass.fromParentSuffix(suffix)).contains(instrumentClass));
    }

    /** Upstream's {@code test_aggressor_side_from_u8}. */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"0, NO_AGGRESSOR", "1, BUY", "2, SELL", "3, -",
        "255, -"})
    void aggressorSideFromValue(int value, @Nullable AggressorSide expected) {
        assertThat(AggressorSide.fromValue(value)).isEqualTo(Optional.ofNullable(expected));
    }

    /**
     * Upstream's {@code test_aggressor_side_from_str}: strum also accepts the historical
     * {@code BUYER} and {@code SELLER}, in any ASCII case.
     */
    @ParameterizedTest
    @CsvSource({"NO_AGGRESSOR, NO_AGGRESSOR", "BUY, BUY", "SELL, SELL", "BUY, BUYER",
        "SELL, SELLER", "BUY, buy", "SELL, seller"})
    void aggressorSideFromString(AggressorSide expected, String value) {
        assertThat(AggressorSide.parse(value)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"NO_AGGRESSOR, NO_AGGRESSOR", "BUY, BUY", "SELL, SELL"})
    void aggressorSideToString(AggressorSide value, String expected) {
        assertThat(value).hasToString(expected);
    }
}
