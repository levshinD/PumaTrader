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
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderExpired;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderModifyDenied;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.Order;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Cancels a strategy's GTD orders when they expire, with one alert per order on the strategy's
 * clock. Does nothing unless {@link StrategyConfig#manageGtdExpiry()} is on.
 */
final class GtdExpiry {

    static final String TIMER_PREFIX = "GTD-EXPIRY:";

    private final boolean enabled;
    private final StrategyId strategyId;
    private final Clock clock;
    private final CacheView cache;
    private final ComponentLogger log;
    private final Consumer<ClientOrderId> cancelOrder;
    /** The orders with a timer, by the timer's name. */
    private final TreeMap<String, ClientOrderId> timers = new TreeMap<>();

    GtdExpiry(boolean enabled, StrategyId strategyId, Clock clock, CacheView cache,
            ComponentLogger log, Consumer<ClientOrderId> cancelOrder) {
        this.enabled = enabled;
        this.strategyId = strategyId;
        this.clock = clock;
        this.cache = cache;
        this.log = log;
        this.cancelOrder = cancelOrder;
    }

    private static String timerName(ClientOrderId id) {
        return TIMER_PREFIX + id;
    }

    /** Whether the order has a timer ({@code has_gtd_expiry_timer}). */
    boolean hasTimer(ClientOrderId id) {
        return timers.containsKey(timerName(id));
    }

    /**
     * Sets the timer of a GTD order, or cancels the order if it has already expired
     * ({@code set_gtd_expiry}). Leaves an order that is closed or being canceled alone.
     */
    void set(Order order) {
        Long expireTime = order.expireTime();
        if (!enabled || order.timeInForce() != TimeInForce.GTD || expireTime == null) {
            return;
        }
        ClientOrderId id = order.clientOrderId();
        Order cached = cache.order(id);
        if (cached != null && (cached.isClosed() || cached.hasPendingCancelCommand())) {
            return;
        }
        if (clock.timestampNs() >= expireTime) {
            log.info("GTD order " + id + " already expired, canceling immediately");
            cancelOrder.accept(id);
            return;
        }
        String name = timerName(id);
        clock.setTimeAlertNs(name, expireTime);
        timers.put(name, id);
        log.debug("Set GTD expiry timer for " + id + " at " + expireTime);
    }

    /** Cancels the order's timer, if it has one ({@code cancel_gtd_expiry}). */
    void cancel(ClientOrderId id) {
        String name = timerName(id);
        if (timers.remove(name) != null) {
            clock.cancelTimer(name);
            log.debug("Canceled GTD expiry timer for " + id);
        }
    }

    /** Cancels every timer ({@code cancel_gtd_expiries}). */
    void cancelAll() {
        timers.keySet().forEach(clock::cancelTimer);
        timers.clear();
    }

    /** Cancels the order whose timer this is, if it is one of these ({@code expire_gtd_order}). */
    void onTimer(String name) {
        ClientOrderId id = timers.remove(name);
        if (id == null) {
            return;
        }
        if (cache.order(id) == null) {
            log.warn("GTD order " + id + " not found in cache");
            return;
        }
        log.info("GTD order " + id + " expired");
        try {
            cancelOrder.accept(id);
        } catch (RuntimeException e) {
            log.error("Failed to cancel expired GTD order " + id + ": " + e.getMessage());
        }
    }

    /**
     * Sets the timers of the strategy's open GTD orders, and cancels those that have expired
     * ({@code reactivate_gtd_timers}).
     */
    void reactivate() {
        if (!enabled) {
            return;
        }
        // Copied, because canceling changes the cache.
        for (Order order : List.copyOf(
                cache.ordersOpen(QueryFilter.strategy(strategyId), null))) {
            trySet(order);
        }
    }

    private void trySet(Order order) {
        try {
            set(order);
        } catch (RuntimeException e) {
            log.error("Failed to set GTD expiry for " + order.clientOrderId() + ": "
                    + e.getMessage());
        }
    }

    /**
     * Cancels the timer of an order that has closed, in any state of the strategy. While
     * {@code current}, also restores the timer of an order whose cancel was refused, or that a
     * voided fill reopened ({@code maintain_order_event}).
     */
    void onOrderEvent(OrderEvent event, boolean current) {
        if (!enabled) {
            return;
        }
        Order order = cache.order(event.clientOrderId());
        if (isTerminal(event, order)) {
            cancel(event.clientOrderId());
        }
        if (!current || order == null || !needsTimer(event, order)
                || hasTimer(order.clientOrderId())) {
            return;
        }
        Long expireTime = order.expireTime();
        if (event instanceof OrderCancelDenied && expireTime != null
                && expireTime <= clock.timestampNs()) {
            // Canceling again would be denied again, without end.
            log.warn("GTD cancel denied for expired order " + order.clientOrderId()
                    + "; order remains open");
            return;
        }
        trySet(order);
    }

    /** Whether the event leaves the order closed. {@code order} is null if it is not cached. */
    private static boolean isTerminal(OrderEvent event, @Nullable Order order) {
        return switch (event) {
            case OrderCanceled _, OrderRejected _, OrderExpired _, OrderDenied _ -> true;
            case OrderFilled _ -> order == null || order.isClosed();
            case OrderFillVoided voided ->
                    order == null ? !voided.isReopened() : order.isClosed();
            case OrderUpdated _, OrderModifyRejected _, OrderModifyDenied _ ->
                    order != null && order.isClosed();
            default -> false;
        };
    }

    private static boolean needsTimer(OrderEvent event, Order order) {
        return switch (event) {
            case OrderCancelDenied _, OrderCancelRejected _ ->
                    (order.isOpen() || order.isInflight()) && !order.hasPendingCancelCommand();
            case OrderFillVoided voided -> voided.isReopened() && order.isOpen();
            default -> false;
        };
    }
}
