// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.position.Position;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * A strategy's market exit, and the stop that can wait for it. {@link Strategy} documents what it
 * does.
 *
 * <p>Without the callback queue, a hook can run inside any command sent here, and can end the exit
 * or stop the strategy. So each step first checks that the exit is still active.
 */
final class MarketExit {

    /** The tag of the exit's closing orders. */
    static final String TAG = "MARKET_EXIT";

    /** Upstream's {@code OrderDeniedReason::MarketExitInProgress}. */
    static final String DENIED = "MARKET_EXIT_IN_PROGRESS";

    private static final long NANOS_PER_MILLI = 1_000_000;

    private final Strategy strategy;
    private final StrategyConfig config;
    private final StrategyOrders orders;
    private final Clock clock;
    private final CacheView cache;
    private final ComponentLogger log;
    private final String timerName;
    private final QueryFilter own;
    private final CloseOptions closeOptions;

    private boolean active;
    private boolean stopPending;
    private boolean finishing;
    private long attempts;

    MarketExit(Strategy strategy, StrategyOrders orders, Clock clock, CacheView cache,
            ComponentLogger log) {
        this.strategy = strategy;
        this.config = strategy.strategyConfig();
        this.orders = orders;
        this.clock = clock;
        this.cache = cache;
        this.log = log;
        this.timerName = "MARKET_EXIT_CHECK:" + strategy.strategyId();
        this.own = QueryFilter.strategy(strategy.strategyId());
        this.closeOptions = CloseOptions.DEFAULT.withTags(List.of(TAG))
                .withTimeInForce(config.marketExitTimeInForce())
                .withReduceOnly(config.marketExitReduceOnly());
    }

    boolean isActive() {
        return active;
    }

    /** Starts an exit ({@code market_exit}). */
    void begin() {
        if (strategy.state() != ComponentState.RUNNING) {
            log.warn("Cannot market exit: strategy is not running");
            return;
        }
        if (active) {
            log.warn("Market exit called when already in progress");
            return;
        }
        active = true;
        attempts = 0;
        log.info("Initiating market exit...");
        strategy.runExitHook(strategy::onMarketExit);

        if (active && strategy.state() != ComponentState.RUNNING) {
            cancel();
        }
        if (!active) {
            return;
        }
        for (InstrumentId instrumentId : instruments()) {
            if (active) {
                cancelOrders(instrumentId);
            }
            if (active) {
                closePositions(instrumentId);
            }
        }
        if (!active) {
            return;
        }
        long intervalMs = config.marketExitIntervalMs();
        log.info("Setting market exit timer at " + intervalMs + "ms intervals");
        try {
            clock.setTimerNs(timerName, intervalMs * NANOS_PER_MILLI);
        } catch (RuntimeException e) {
            // Without its timer the exit would never end.
            cancel();
            throw e;
        }
    }

    /** The instruments with something to cancel or close, sorted. */
    private Set<InstrumentId> instruments() {
        var instruments = new TreeSet<InstrumentId>();
        Stream.of(cache.ordersOpen(own, null), cache.ordersInflight(own, null),
                        cache.ordersEmulated(own, null), cache.ordersActiveLocal(own, null))
                .flatMap(List::stream)
                .forEach(order -> instruments.add(order.instrumentId()));
        for (Position position : cache.positionsOpen(own, null)) {
            instruments.add(position.instrumentId());
        }
        return instruments;
    }

    private void cancelOrders(InstrumentId instrumentId) {
        try {
            orders.cancelAll(instrumentId, null, null, true, null);
        } catch (RuntimeException e) {
            log.error("Error canceling orders for " + instrumentId + ": " + e.getMessage());
        }
    }

    private void closePositions(InstrumentId instrumentId) {
        try {
            orders.closeAll(instrumentId, null, closeOptions);
        } catch (RuntimeException e) {
            log.error("Error closing positions for " + instrumentId + ": " + e.getMessage());
        }
    }

    /** Checks the exit if {@code name} is its timer ({@code check_market_exit}). */
    void onTimer(String name) {
        // An event can still arrive after the exit was canceled.
        if (active && name.equals(timerName) && isFinished()) {
            finish();
        }
    }

    /** Whether the exit is over. If only positions are left, closes them again. */
    private boolean isFinished() {
        attempts++;
        long maxAttempts = config.marketExitMaxAttempts();
        log.debug("Market exit check triggered (attempt " + attempts + "/" + maxAttempts + ")");
        if (attempts >= maxAttempts) {
            log.warn("Market exit max attempts (" + maxAttempts + ") reached, completing with "
                    + "open orders: " + cache.ordersOpenCount(own, null)
                    + ", inflight orders: " + cache.ordersInflightCount(own, null)
                    + ", emulated orders: " + cache.ordersEmulatedCount(own, null)
                    + ", active-local orders: " + cache.ordersActiveLocalCount(own, null)
                    + ", open positions: " + cache.positionsOpenCount(own, null));
            return true;
        }
        if (cache.hasOrdersOpen(own, null) || cache.hasOrdersInflight(own, null)
                || cache.hasOrdersEmulated(own, null) || cache.hasOrdersActiveLocal(own, null)) {
            return false;
        }
        var instruments = new TreeSet<InstrumentId>();
        for (Position position : cache.positionsOpen(own, null)) {
            if (orders.needsClosing(position)) {
                instruments.add(position.instrumentId());
            }
        }
        if (instruments.isEmpty()) {
            return true;
        }
        for (InstrumentId instrumentId : instruments) {
            if (active) {
                closePositions(instrumentId);
            }
        }
        return false;
    }

    /** Ends the exit, and stops the strategy if a stop waits ({@code finalize_market_exit}). */
    private void finish() {
        boolean stops = stopPending;
        cancel();
        finishing = true;
        try {
            strategy.runExitHook(strategy::postMarketExit);
            if (stops && strategy.state() != ComponentState.STOPPED) {
                log.info("Market exit complete, stopping strategy");
                strategy.stop();
            }
        } catch (RuntimeException e) {
            log.error("Failed to stop: " + e.getMessage());
        } finally {
            finishing = false;
        }
    }

    /** Ends the exit without hooks, and drops a waiting stop ({@code cancel_market_exit}). */
    void cancel() {
        if (active) {
            clock.cancelTimer(timerName);
        }
        active = false;
        stopPending = false;
    }

    /**
     * Whether a stop has to wait, or is already done ({@code begin_stop}, {@code complete_stop}).
     * With a managed stop, this starts the exit that the stop waits for.
     */
    boolean defersStop() {
        if (finishing || !config.manageStop() || strategy.state() != ComponentState.RUNNING) {
            cancel();
            return false;
        }
        if (stopPending) {
            return true;
        }
        stopPending = true;
        if (active) {
            return true;
        }
        log.info("Initiating market exit before stop");
        try {
            begin();
        } catch (RuntimeException e) {
            log.warn("Market exit failed during stop: " + e.getMessage()
                    + ", proceeding with stop");
            return false;
        }
        if (active) {
            return true;
        }
        // A hook ended the exit, so nothing is left to wait for. It may also have stopped.
        return strategy.state() == ComponentState.STOPPED;
    }
}
