// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/config.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.trading.StrategyFixture.STRATEGY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.TimeInForce;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code StrategyConfig} tests, and those marked as added. */
class StrategyConfigTest {

    private static StrategyConfig.Builder builder() {
        return StrategyConfig.builder();
    }

    private static void assertRefused(StrategyConfig.Builder builder, String message) {
        assertThatThrownBy(builder::build).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    /** {@code test_default_config_is_valid} and {@code test_strategy_config_default}. */
    @Test
    void defaults() {
        StrategyConfig config = StrategyConfig.defaults();

        assertThat(config).isEqualTo(new StrategyConfig(null, null, false, true, null, false,
                false, false, 100, 100, TimeInForce.GTC, true, true, true, true));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void intervalMustBePositive(long interval) {
        assertRefused(builder().marketExitIntervalMs(interval), "invalid "
                + "market_exit_interval_ms: must be a positive number of milliseconds, was "
                + interval);
    }

    /** The two {@code …_nanosecond_bound_*} tests, at the bound of a signed long. */
    @Test
    void intervalMustFitInNanoseconds() {
        long bound = 9_223_372_036_854L;
        assertThat(builder().marketExitIntervalMs(bound).build().marketExitIntervalMs())
                .isEqualTo(bound);
        assertRefused(builder().marketExitIntervalMs(bound + 1), "invalid "
                + "market_exit_interval_ms: must be at most 9223372036854 milliseconds to convert "
                + "to nanoseconds without overflow, was 9223372036855");
    }

    @Test
    void maxAttemptsMustBePositive() {
        assertRefused(builder().marketExitMaxAttempts(0), "invalid market_exit_max_attempts: "
                + "must be a positive number of attempts, was 0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"001", "ABC"})
    void orderIdTagWithoutSeparator(String tag) {
        assertThat(builder().orderIdTag(tag).build().orderIdTag()).isEqualTo(tag);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A-B", "XNAS-T01"})
    void orderIdTagWithSeparatorIsRefused(String tag) {
        assertRefused(builder().orderIdTag(tag), "invalid order_id_tag: `order_id_tag` cannot "
                + "contain the '-' strategy ID separator, was '" + tag + "'");
    }

    /** The GTD and non-GTD tests of {@code market_exit_time_in_force}. */
    @ParameterizedTest
    @EnumSource(TimeInForce.class)
    void onlyGtdIsRefusedForAMarketExit(TimeInForce timeInForce) {
        StrategyConfig.Builder builder = builder().marketExitTimeInForce(timeInForce);
        if (timeInForce == TimeInForce.GTD) {
            assertRefused(builder, "unsupported market_exit_time_in_force: GTD is not supported "
                    + "for market orders");
        } else {
            assertThat(builder.build().marketExitTimeInForce()).isEqualTo(timeInForce);
        }
    }

    /** {@code test_multiple_violations_collected}: every error, in order. */
    @Test
    void allErrorsAreReported() {
        assertThatThrownBy(() -> builder().marketExitIntervalMs(0).marketExitMaxAttempts(0)
                .marketExitTimeInForce(TimeInForce.GTD).build())
                .hasMessageMatching("multiple config validation errors: "
                        + "invalid market_exit_interval_ms: [^;]*; "
                        + "invalid market_exit_max_attempts: [^;]*; "
                        + "unsupported market_exit_time_in_force: [^;]*");
    }

    /** A strategy written in Python has the name of its Python class. */
    @Test
    void namedGivesTheIdOfAStrategyWithThatName() {
        assertThat(builder().build().named("EmaCross").strategyId())
                .hasToString("EmaCross-000");
        assertThat(builder().orderIdTag("007").build().named("EmaCross").strategyId())
                .hasToString("EmaCross-007");
        assertThat(builder().strategyId(STRATEGY).build().named("EmaCross").strategyId())
                .isEqualTo(STRATEGY);

        StrategyConfig config = new StrategyConfig(STRATEGY, "001", true, false, OmsType.HEDGING,
                false, true, true, 250, 7, TimeInForce.IOC, false, false, false, false);
        assertThat(config.named("Other").named("Another")).isEqualTo(config.named("Other"));
        assertThat(config.named("Other")).usingRecursiveComparison()
                .ignoringFields("strategyId").isEqualTo(config);
    }

    @Test
    void withStrategyId() {
        assertThat(builder().strategyId(STRATEGY).build().strategyId()).isEqualTo(STRATEGY);
    }

    /** Added: a setting that would do nothing is refused. */
    @Test
    void settingsNotBuiltYetAreRefused() {
        assertRefused(builder().manageContingentOrders(true),
                "unsupported manage_contingent_orders: not supported yet");
    }

    /** Added: each setter sets its own field. */
    @Test
    void everySetterSetsItsField() {
        StrategyConfig config = builder().strategyId(STRATEGY).orderIdTag("T")
                .useUuidClientOrderIds(true).useHyphensInClientOrderIds(false)
                .omsType(OmsType.HEDGING).manageGtdExpiry(true).marketExitIntervalMs(1).marketExitMaxAttempts(2)
                .marketExitTimeInForce(TimeInForce.IOC).marketExitReduceOnly(false)
                .logEvents(false).logCommands(false).logRejectedDuePostOnlyAsWarning(false)
                .build();

        assertThat(config).isEqualTo(new StrategyConfig(STRATEGY, "T", true, false,
                OmsType.HEDGING, false, true, false, 1, 2, TimeInForce.IOC, false, false, false,
                false));
        assertThat(builder().manageStop(true).build()).isEqualTo(new StrategyConfig(null, null,
                false, true, null, false, false, true, 100, 100, TimeInForce.GTC, true, true, true,
                true));
    }
}
