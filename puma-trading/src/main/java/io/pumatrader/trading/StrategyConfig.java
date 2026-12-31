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

import io.pumatrader.common.actor.DataActorConfig;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.StrategyId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A strategy's configuration ({@code StrategyConfig}). Build one with {@link #builder()}.
 *
 * <p>A setting whose feature is not built yet is refused, so that none is silently ignored:
 * {@code manageContingentOrders}. Upstream's {@code external_order_instrument_ids} comes with the
 * execution engine.
 *
 * @param strategyId the strategy's ID, or null to name it after its class
 * @param orderIdTag the tag that ends the strategy's ID and marks its order IDs. It must be unique
 *     among a trader's strategies, and cannot contain {@code -}. Null to use the ID's own tag
 * @param useUuidClientOrderIds whether client order IDs are UUIDs
 * @param useHyphensInClientOrderIds whether client order IDs contain hyphens
 * @param omsType how the execution engine assigns position IDs, or null for the venue's way
 * @param manageContingentOrders whether the strategy manages its open OTO, OCO and OUO orders
 * @param manageGtdExpiry whether the strategy cancels its GTD orders when they expire
 * @param manageStop whether a stop first cancels all orders and closes all positions
 * @param marketExitIntervalMs the milliseconds between two checks of a market exit
 * @param marketExitMaxAttempts the number of checks after which a market exit gives up
 * @param marketExitTimeInForce the time in force of a market exit's closing orders
 * @param marketExitReduceOnly whether a market exit's closing orders are reduce-only
 * @param logEvents whether events are logged; refusals are logged as warnings either way
 * @param logCommands whether commands are logged
 * @param logRejectedDuePostOnlyAsWarning whether an order rejected because it was post-only is
 *     logged as a warning
 */
public record StrategyConfig(
        @Nullable StrategyId strategyId,
        @Nullable String orderIdTag,
        boolean useUuidClientOrderIds,
        boolean useHyphensInClientOrderIds,
        @Nullable OmsType omsType,
        boolean manageContingentOrders,
        boolean manageGtdExpiry,
        boolean manageStop,
        long marketExitIntervalMs,
        long marketExitMaxAttempts,
        TimeInForce marketExitTimeInForce,
        boolean marketExitReduceOnly,
        boolean logEvents,
        boolean logCommands,
        boolean logRejectedDuePostOnlyAsWarning) {

    /** The longest market exit interval whose nanoseconds fit a {@code long}. */
    static final long MAX_MARKET_EXIT_INTERVAL_MS = Long.MAX_VALUE / 1_000_000;

    /** The tag of a strategy that has none, the first one upstream's trader assigns. */
    private static final String FIRST_ORDER_ID_TAG = "000";

    /**
     * Checks every field ({@code StrategyConfig::validate}).
     *
     * @throws IllegalArgumentException naming every invalid field
     */
    public StrategyConfig {
        Objects.requireNonNull(marketExitTimeInForce, "marketExitTimeInForce");
        List<String> errors = new ArrayList<>();
        if (orderIdTag != null) {
            try {
                StrategyId.checkOrderIdTag(orderIdTag);
            } catch (IllegalArgumentException e) {
                errors.add("invalid order_id_tag: " + e.getMessage());
            }
        }
        if (marketExitIntervalMs <= 0) {
            errors.add("invalid market_exit_interval_ms: must be a positive number of "
                    + "milliseconds, was " + marketExitIntervalMs);
        }
        if (marketExitIntervalMs > MAX_MARKET_EXIT_INTERVAL_MS) {
            errors.add("invalid market_exit_interval_ms: must be at most "
                    + MAX_MARKET_EXIT_INTERVAL_MS + " milliseconds to convert to nanoseconds "
                    + "without overflow, was " + marketExitIntervalMs);
        }
        if (marketExitMaxAttempts <= 0) {
            errors.add("invalid market_exit_max_attempts: must be a positive number of attempts, "
                    + "was " + marketExitMaxAttempts);
        }
        if (marketExitTimeInForce == TimeInForce.GTD) {
            errors.add("unsupported market_exit_time_in_force: " + marketExitTimeInForce
                    + " is not supported for market orders");
        }
        if (manageContingentOrders) {
            errors.add("unsupported manage_contingent_orders: not supported yet");
        }
        if (errors.size() == 1) {
            throw new IllegalArgumentException(errors.getFirst());
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "multiple config validation errors: " + String.join("; ", errors));
        }
    }

    /** The default config. */
    public static StrategyConfig defaults() {
        return builder().build();
    }

    /** A builder that starts from the defaults. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The ID of a strategy of class {@code type} with this config: the configured ID, with the
     * order ID tag added unless it already ends in it. Without an ID, the class name stands in,
     * with the tag or {@code 000}.
     *
     * @throws IllegalArgumentException if the parts do not make a valid strategy ID
     */
    StrategyId strategyIdFor(Class<?> type) {
        return strategyIdFor(nameOf(type));
    }

    private StrategyId strategyIdFor(String name) {
        String tag = StrategyId.normalizeOrderIdTag(orderIdTag).orElse(null);
        if (strategyId == null) {
            return new StrategyId(name + "-" + (tag == null ? FIRST_ORDER_ID_TAG : tag));
        }
        return tag == null || strategyId.tag().equals(tag) ? strategyId
                : new StrategyId(strategyId + "-" + tag);
    }

    /**
     * This config with the ID of a strategy called {@code name}, for a strategy that is not named
     * after its Java class, such as one written in Python.
     *
     * @throws IllegalArgumentException if the parts do not make a valid strategy ID
     */
    public StrategyConfig named(String name) {
        return new StrategyConfig(strategyIdFor(name), orderIdTag, useUuidClientOrderIds,
                useHyphensInClientOrderIds, omsType, manageContingentOrders, manageGtdExpiry,
                manageStop, marketExitIntervalMs, marketExitMaxAttempts, marketExitTimeInForce,
                marketExitReduceOnly, logEvents, logCommands, logRejectedDuePostOnlyAsWarning);
    }

    /** The actor config of a strategy of class {@code type}. */
    DataActorConfig actorConfigFor(Class<?> type) {
        return new DataActorConfig(new ComponentId(strategyIdFor(type).value()), logEvents,
                logCommands);
    }

    /** The simple name of {@code type}, or of the class it extends if it is anonymous. */
    private static String nameOf(Class<?> type) {
        Class<?> named = type;
        while (named.isAnonymousClass()) {
            named = named.getSuperclass();
        }
        return named.getSimpleName();
    }

    /** Builds a {@link StrategyConfig}. Every setting starts at upstream's default. */
    public static final class Builder {

        private @Nullable StrategyId strategyId;
        private @Nullable String orderIdTag;
        private boolean useUuidClientOrderIds;
        private boolean useHyphensInClientOrderIds = true;
        private @Nullable OmsType omsType;
        private boolean manageContingentOrders;
        private boolean manageGtdExpiry;
        private boolean manageStop;
        private long marketExitIntervalMs = 100;
        private long marketExitMaxAttempts = 100;
        private TimeInForce marketExitTimeInForce = TimeInForce.GTC;
        private boolean marketExitReduceOnly = true;
        private boolean logEvents = true;
        private boolean logCommands = true;
        private boolean logRejectedDuePostOnlyAsWarning = true;

        private Builder() {}

        /** Sets {@link StrategyConfig#strategyId()}. */
        public Builder strategyId(@Nullable StrategyId value) {
            strategyId = value;
            return this;
        }

        /** Sets {@link StrategyConfig#orderIdTag()}. */
        public Builder orderIdTag(@Nullable String value) {
            orderIdTag = value;
            return this;
        }

        /** Sets {@link StrategyConfig#useUuidClientOrderIds()}. */
        public Builder useUuidClientOrderIds(boolean value) {
            useUuidClientOrderIds = value;
            return this;
        }

        /** Sets {@link StrategyConfig#useHyphensInClientOrderIds()}. */
        public Builder useHyphensInClientOrderIds(boolean value) {
            useHyphensInClientOrderIds = value;
            return this;
        }

        /** Sets {@link StrategyConfig#omsType()}. */
        public Builder omsType(@Nullable OmsType value) {
            omsType = value;
            return this;
        }

        /** Sets {@link StrategyConfig#manageContingentOrders()}. */
        public Builder manageContingentOrders(boolean value) {
            manageContingentOrders = value;
            return this;
        }

        /** Sets {@link StrategyConfig#manageGtdExpiry()}. */
        public Builder manageGtdExpiry(boolean value) {
            manageGtdExpiry = value;
            return this;
        }

        /** Sets {@link StrategyConfig#manageStop()}. */
        public Builder manageStop(boolean value) {
            manageStop = value;
            return this;
        }

        /** Sets {@link StrategyConfig#marketExitIntervalMs()}. */
        public Builder marketExitIntervalMs(long value) {
            marketExitIntervalMs = value;
            return this;
        }

        /** Sets {@link StrategyConfig#marketExitMaxAttempts()}. */
        public Builder marketExitMaxAttempts(long value) {
            marketExitMaxAttempts = value;
            return this;
        }

        /** Sets {@link StrategyConfig#marketExitTimeInForce()}. */
        public Builder marketExitTimeInForce(TimeInForce value) {
            marketExitTimeInForce = value;
            return this;
        }

        /** Sets {@link StrategyConfig#marketExitReduceOnly()}. */
        public Builder marketExitReduceOnly(boolean value) {
            marketExitReduceOnly = value;
            return this;
        }

        /** Sets {@link StrategyConfig#logEvents()}. */
        public Builder logEvents(boolean value) {
            logEvents = value;
            return this;
        }

        /** Sets {@link StrategyConfig#logCommands()}. */
        public Builder logCommands(boolean value) {
            logCommands = value;
            return this;
        }

        /** Sets {@link StrategyConfig#logRejectedDuePostOnlyAsWarning()}. */
        public Builder logRejectedDuePostOnlyAsWarning(boolean value) {
            logRejectedDuePostOnlyAsWarning = value;
            return this;
        }

        /** The config. @throws IllegalArgumentException naming every invalid field */
        public StrategyConfig build() {
            return new StrategyConfig(strategyId, orderIdTag, useUuidClientOrderIds,
                    useHyphensInClientOrderIds, omsType, manageContingentOrders, manageGtdExpiry,
                    manageStop, marketExitIntervalMs, marketExitMaxAttempts,
                    marketExitTimeInForce, marketExitReduceOnly, logEvents, logCommands,
                    logRejectedDuePostOnlyAsWarning);
        }
    }
}
