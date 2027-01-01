// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/core.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.common.actor.DataActor;
import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.common.logging.LogSink;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Pattern;
import io.pumatrader.core.Params;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEmulated;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderExpired;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderModifyDenied;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderReleased;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * A trading strategy: a {@link DataActor} that also sends orders ({@code Strategy} and
 * {@code StrategyCore}). See {@code docs/specs/kernel.md}, step 7c.
 *
 * <p>Build orders with {@link #orderFactory()} and pass them to the commands. The commands check
 * their arguments and throw if they refuse, where upstream returns an error. They then update the
 * cache, publish the order's event and send the command: submits and modifies to the risk engine,
 * cancels and queries to the execution engine. Every command throws an
 * {@link IllegalStateException} before the strategy is registered.
 *
 * <p>Orders and positions are read-only and live: one that the strategy keeps shows every later
 * event. The events themselves arrive through the {@code onOrder*} and {@code onPosition*} hooks,
 * which run only while the strategy is running. A hook that throws a {@link RuntimeException} is
 * logged at {@code ERROR} and the run continues; an {@link Error} propagates.
 *
 * <p>With {@link StrategyConfig#manageGtdExpiry()}, the strategy cancels its own GTD orders when
 * they expire. With {@link StrategyConfig#manageStop()}, {@link #stop()} starts a
 * {@linkplain #marketExit() market exit} and returns while the strategy is still running; it stops
 * when the exit ends. Both use timers of the strategy's clock, so {@code clock().cancelTimers()}
 * breaks them. Their events also reach {@link #onTimeEvent}.
 */
public abstract class Strategy extends DataActor {

    private final StrategyConfig strategyConfig;
    private final StrategyId strategyId;
    private @Nullable Registration registration;

    /** What registration gives the strategy. */
    private record Registration(StrategyOrders orders, MarketExit exit,
            Handler<OrderEvent> orderEvents, Handler<PositionEvent> positionEvents) {}

    /**
     * A strategy with {@code config}.
     *
     * @throws IllegalArgumentException if the ID and order ID tag do not make a valid strategy ID
     */
    protected Strategy(StrategyConfig config) {
        super(config::actorConfigFor);
        this.strategyConfig = config;
        this.strategyId = config.strategyIdFor(getClass());
    }

    /** A strategy with the {@linkplain StrategyConfig#defaults() default config}. */
    protected Strategy() {
        this(StrategyConfig.defaults());
    }

    /** The strategy's config. */
    public final StrategyConfig strategyConfig() {
        return strategyConfig;
    }

    /** The strategy's ID, with its order ID tag. */
    public final StrategyId strategyId() {
        return strategyId;
    }

    /** The tag in the strategy's order IDs: the last part of its ID. */
    public final String orderIdTag() {
        return strategyId.tag();
    }

    // -- Registration ----------------------------------------------------------------------------

    /**
     * Registers the strategy as {@link DataActor#register}, and subscribes it to its own order and
     * position events. Final, because it receives the writable cache.
     */
    @Override
    public final void register(TraderId traderId, Clock clock, Cache cache, MessageBus msgbus,
            UuidSource uuids, LogSink logSink) {
        super.register(traderId, clock, cache, msgbus, uuids, logSink);
        String id = strategyId.value();
        Consumer<OrderEvent> onOrder = this::handleOrderEvent;
        Consumer<PositionEvent> onPosition = this::handlePositionEvent;
        var orders = new StrategyOrders(traderId, strategyId, strategyConfig, clock, cache, msgbus,
                uuids, log(), this::isExiting);
        var registered = new Registration(orders,
                new MarketExit(this, orders, clock, cache, log()),
                Handler.of(id + ".order_events", event -> deliver("order event", event, onOrder)),
                Handler.of(id + ".position_events",
                        event -> deliver("position event", event, onPosition)));
        registration = registered;
        msgbus.subscribeOrderEvents(orderTopic(), registered.orderEvents());
        msgbus.subscribePositionEvents(positionTopic(), registered.positionEvents());
    }

    private Pattern orderTopic() {
        return msgbus().switchboard().eventOrderTopic(strategyId).asPattern();
    }

    private Pattern positionTopic() {
        return msgbus().switchboard().eventPositionTopic(strategyId).asPattern();
    }

    /**
     * Releases the data subscriptions, as {@link DataActor#releaseSubscriptions}. A reset, fault
     * or dispose also ends a market exit and cancels the GTD timers. The strategy's own order and
     * position events go only when it is disposed.
     */
    @Override
    public final void releaseSubscriptions() {
        super.releaseSubscriptions();
        Registration registered = registration;
        if (registered == null) {
            return;
        }
        switch (state()) {
            case RESETTING, DISPOSING, FAULTING, FAULTED -> {
                registered.exit().cancel();
                registered.orders().gtdExpiry().cancelAll();
            }
            default -> { }
        }
        if (state() == ComponentState.DISPOSING) {
            msgbus().unsubscribeOrderEvents(orderTopic(), registered.orderEvents());
            msgbus().unsubscribePositionEvents(positionTopic(), registered.positionEvents());
        }
    }

    /**
     * Continues the order ID counts from the cache, so that no ID is used twice, and sets the
     * timers of the cached GTD orders that are open.
     */
    @Override
    protected final void beforeStart() {
        Registration registered = registration;
        if (registered != null) {
            registered.orders().restoreIdCounts();
            log().info("Starting " + strategyId);
            registered.orders().gtdExpiry().reactivate();
        }
    }

    /** Starts a market exit first if the config asks for a managed stop. */
    @Override
    protected final boolean defersStop() {
        Registration registered = registration;
        return registered != null && registered.exit().defersStop();
    }

    /** Runs the GTD expiry or market exit check that the event is for, if any. */
    @Override
    protected final void beforeTimeEvent(TimeEvent event) {
        registration().orders().gtdExpiry().onTimer(event.name());
        registration().exit().onTimer(event.name());
    }

    private Registration registration() {
        Registration registered = registration;
        if (registered == null) {
            throw new IllegalStateException("Strategy not registered: trader_id is not set");
        }
        return registered;
    }

    private StrategyOrders orders() {
        return registration().orders();
    }

    // -- Commands --------------------------------------------------------------------------------

    /** Builds this strategy's orders. @throws IllegalStateException if not registered */
    protected final OrderFactory orderFactory() {
        return orders().factory();
    }

    /** Submits an order, with no position, client or params. */
    public final void submitOrder(Order order) {
        submitOrder(order, null, null, null);
    }

    /**
     * Adds the order to the cache, publishes its {@link OrderInitialized} and sends it to the risk
     * engine ({@code submit_order}).
     *
     * @param positionId the position the fills belong to, or null
     * @param clientId the execution client, or null to route by venue
     * @param params adapter parameters, or null
     * @throws IllegalStateException if the order is not {@code INITIALIZED}, or an order with its
     *     ID has already left the system
     * @throws UnsupportedOperationException if the order is emulated or has an execution algorithm
     */
    public final void submitOrder(Order order, @Nullable PositionId positionId,
            @Nullable ClientId clientId, @Nullable Params params) {
        orders().submit(order, positionId, clientId, params);
    }

    /** Submits orders as one list, with no position, client or params. */
    public final void submitOrderList(List<Order> orders) {
        submitOrderList(orders, null, null, null);
    }

    /**
     * Submits orders as one list, for one venue ({@code submit_order_list}). Orders without a list
     * ID get a new one. If the list is refused, no order changes and nothing is cached.
     *
     * @throws IllegalArgumentException if there are no orders, an ID is repeated, or the venues
     *     differ
     * @throws IllegalStateException if an order is not {@code INITIALIZED}, or the list or one of
     *     the orders is already cached
     * @throws UnsupportedOperationException if an order is emulated or has an execution algorithm
     */
    public final void submitOrderList(List<Order> orders, @Nullable PositionId positionId,
            @Nullable ClientId clientId, @Nullable Params params) {
        orders().submitList(List.copyOf(orders), positionId, clientId, params);
    }

    /** Modifies an order, with no client or params. */
    public final void modifyOrder(ClientOrderId clientOrderId, @Nullable Quantity quantity,
            @Nullable Price price, @Nullable Price triggerPrice) {
        modifyOrder(clientOrderId, quantity, price, triggerPrice, null, null);
    }

    /**
     * Marks an order pending update and asks the venue for new values ({@code modify_order}). A
     * null value stays as it is. If the order is closed or being canceled, this only logs a
     * warning.
     *
     * @throws IllegalArgumentException if nothing would change, or the order's type has no such
     *     price
     * @throws IllegalStateException if the order is not cached or has no account
     */
    public final void modifyOrder(ClientOrderId clientOrderId, @Nullable Quantity quantity,
            @Nullable Price price, @Nullable Price triggerPrice, @Nullable ClientId clientId,
            @Nullable Params params) {
        orders().modify(new OrderModification(clientOrderId, quantity, price, triggerPrice),
                clientId, params);
    }

    /**
     * Modifies several orders of one instrument with one command ({@code modify_orders}). All are
     * checked before any is marked.
     *
     * @throws IllegalArgumentException if there are no changes, the instruments differ, nothing
     *     would change for an order, or its type has no such price
     * @throws IllegalStateException if an order is not cached, still local, closed or being
     *     canceled
     */
    public final void modifyOrders(List<OrderModification> changes, @Nullable ClientId clientId,
            @Nullable Params params) {
        orders().modifyAll(List.copyOf(changes), clientId, params);
    }

    /** Cancels an order, with no client or params. */
    public final void cancelOrder(ClientOrderId clientOrderId) {
        cancelOrder(clientOrderId, null, null);
    }

    /**
     * Marks an order pending cancel and asks the venue to cancel it ({@code cancel_order}). If the
     * order is closed or already being canceled, this only logs a warning.
     *
     * @throws IllegalStateException if the order is not cached or has no account
     */
    public final void cancelOrder(ClientOrderId clientOrderId, @Nullable ClientId clientId,
            @Nullable Params params) {
        orders().cancel(clientOrderId, clientId, params);
    }

    /**
     * Cancels several orders of one instrument with one command ({@code cancel_orders}).
     *
     * @throws IllegalArgumentException if there are no orders or the instruments differ
     * @throws IllegalStateException if an order is not cached or still local
     */
    public final void cancelOrders(List<ClientOrderId> clientOrderIds,
            @Nullable ClientId clientId, @Nullable Params params) {
        orders().cancelBatch(List.copyOf(clientOrderIds), clientId, params);
    }

    /**
     * Cancels the orders of an instrument ({@code cancel_all_orders}).
     *
     * @param side only this side, or null for both
     * @param clientId only this client's orders, or null for all
     * @param strategyOnly true to cancel only this strategy's orders, each with its own command;
     *     false to send one command that covers every strategy's
     * @throws RuntimeException after every order was tried, if any could not be canceled. Several
     *     errors are joined into one {@link IllegalStateException}
     */
    public final void cancelAllOrders(InstrumentId instrumentId, @Nullable OrderSide side,
            @Nullable ClientId clientId, boolean strategyOnly, @Nullable Params params) {
        orders().cancelAll(instrumentId, side, clientId, strategyOnly, params);
    }

    /**
     * Cancels the managed GTD timer of an order, if it has one ({@code cancel_gtd_expiry}). The
     * strategy then no longer cancels the order when it expires.
     */
    public final void cancelGtdExpiry(ClientOrderId clientOrderId) {
        orders().gtdExpiry().cancel(clientOrderId);
    }

    /** Closes a position with the {@linkplain CloseOptions#DEFAULT default options}. */
    public final void closePosition(Position position) {
        closePosition(position, CloseOptions.DEFAULT);
    }

    /**
     * Submits a market order that closes the position ({@code close_position}). The quantity is
     * rounded down to the instrument's size increment. If nothing is left, or the position is
     * already closed, this only logs a warning.
     *
     * @throws IllegalStateException if the instrument is not cached
     */
    public final void closePosition(Position position, CloseOptions options) {
        orders().close(position, options);
    }

    /**
     * Closes this strategy's open positions in an instrument, as {@link #closePosition}
     * ({@code close_all_positions}).
     *
     * @param side only this side, or null for both
     */
    public final void closeAllPositions(InstrumentId instrumentId, @Nullable PositionSide side,
            CloseOptions options) {
        orders().closeAll(instrumentId, side, options);
    }

    /** Asks the venue for an account's state ({@code query_account}). */
    public final void queryAccount(AccountId accountId, @Nullable ClientId clientId,
            @Nullable Params params) {
        orders().queryAccount(accountId, clientId, params);
    }

    /** Asks the venue for an order's state ({@code query_order}). */
    public final void queryOrder(Order order, @Nullable ClientId clientId,
            @Nullable Params params) {
        orders().queryOrder(order, clientId, params);
    }

    // -- Market exit -----------------------------------------------------------------------------

    /**
     * Cancels this strategy's orders and closes its positions ({@code market_exit}). The exit goes
     * on after this returns: a timer checks every {@link StrategyConfig#marketExitIntervalMs()}
     * and closes what is still open, until nothing is left or
     * {@link StrategyConfig#marketExitMaxAttempts()} is reached. The strategy keeps running, unless
     * a stop is waiting for the exit.
     *
     * <p>Until the exit ends, a new order is denied unless it is reduce-only. If the strategy is
     * not running or is already exiting, this only logs a warning.
     */
    public final void marketExit() {
        registration().exit().begin();
    }

    /** Whether a market exit is running. */
    public final boolean isExiting() {
        Registration registered = registration;
        return registered != null && registered.exit().isActive();
    }

    /**
     * Ends a market exit without {@link #postMarketExit()} ({@code cancel_market_exit}). A stop
     * that was waiting for it is dropped, so the strategy keeps running; but if
     * {@link #onMarketExit()} cancels the exit of a stop, that stop goes ahead at once.
     */
    public final void cancelMarketExit() {
        registration().exit().cancel();
    }

    /** Runs a market exit hook, and logs what it throws. */
    final void runExitHook(Runnable hook) {
        try {
            hook.run();
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    // -- Events ----------------------------------------------------------------------------------

    /** Logs an order event and passes it to its hook and {@link #onOrderEvent} while running. */
    public final void handleOrderEvent(OrderEvent event) {
        if (isWarning(event)) {
            log().warn("<--[EVT] " + event);
        } else if (config().logEvents()) {
            log().info("<--[EVT] " + event);
        }
        boolean current = !skipsHooks();
        orders().gtdExpiry().onOrderEvent(event, current);
        if (!current) {
            return;
        }
        try {
            dispatch(event);
        } catch (RuntimeException e) {
            logHookError(e);
        }
        // The first hook can stop the strategy; the second still belongs to the same event.
        try {
            onOrderEvent(event);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    private boolean isWarning(OrderEvent event) {
        return switch (event) {
            case OrderRejected rejected -> !rejected.duePostOnly()
                    || strategyConfig.logRejectedDuePostOnlyAsWarning();
            case OrderDenied _, OrderModifyDenied _, OrderCancelDenied _, OrderCancelRejected _,
                    OrderModifyRejected _ -> true;
            default -> false;
        };
    }

    private void dispatch(OrderEvent event) {
        switch (event) {
            case OrderInitialized e -> onOrderInitialized(e);
            case OrderDenied e -> onOrderDenied(e);
            case OrderEmulated e -> onOrderEmulated(e);
            case OrderReleased e -> onOrderReleased(e);
            case OrderSubmitted e -> onOrderSubmitted(e);
            case OrderRejected e -> onOrderRejected(e);
            case OrderAccepted e -> onOrderAccepted(e);
            case OrderCanceled e -> onOrderCanceled(e);
            case OrderExpired e -> onOrderExpired(e);
            case OrderTriggered e -> onOrderTriggered(e);
            case OrderPendingUpdate e -> onOrderPendingUpdate(e);
            case OrderPendingCancel e -> onOrderPendingCancel(e);
            case OrderModifyDenied e -> onOrderModifyDenied(e);
            case OrderModifyRejected e -> onOrderModifyRejected(e);
            case OrderCancelDenied e -> onOrderCancelDenied(e);
            case OrderCancelRejected e -> onOrderCancelRejected(e);
            case OrderUpdated e -> onOrderUpdated(e);
            case OrderFilled e -> onOrderFilled(e);
            case OrderFillVoided e -> onOrderFillVoided(e);
        }
    }

    /** Logs a position event and passes it to its hook and {@link #onPositionEvent}. */
    public final void handlePositionEvent(PositionEvent event) {
        if (config().logEvents()) {
            log().info("<--[EVT] " + event);
        }
        if (skipsHooks()) {
            return;
        }
        try {
            switch (event) {
                case PositionOpened e -> onPositionOpened(e);
                case PositionChanged e -> onPositionChanged(e);
                case PositionClosed e -> onPositionClosed(e);
            }
        } catch (RuntimeException e) {
            logHookError(e);
        }
        try {
            onPositionEvent(event);
        } catch (RuntimeException e) {
            logHookError(e);
        }
    }

    // -- Hooks -----------------------------------------------------------------------------------

    /** Runs when a market exit starts, before any order is canceled. */
    protected void onMarketExit() {}

    /**
     * Runs when a market exit has ended. If a stop was waiting for it, the strategy stops next. A
     * {@link #stop()} from here takes effect at once and starts no new exit.
     */
    protected void postMarketExit() {}

    /** Receives the event of a new order. */
    protected void onOrderInitialized(OrderInitialized event) {}

    /** Receives the event of an order the system refused before sending it. */
    protected void onOrderDenied(OrderDenied event) {}

    /** Receives the event of an order the emulator took. */
    protected void onOrderEmulated(OrderEmulated event) {}

    /** Receives the event of an order the emulator released. */
    protected void onOrderReleased(OrderReleased event) {}

    /** Receives the event of an order sent to the venue. */
    protected void onOrderSubmitted(OrderSubmitted event) {}

    /** Receives the event of an order the venue refused. */
    protected void onOrderRejected(OrderRejected event) {}

    /** Receives the event of an order the venue accepted. */
    protected void onOrderAccepted(OrderAccepted event) {}

    /** Receives the event of a canceled order. */
    protected void onOrderCanceled(OrderCanceled event) {}

    /** Receives the event of an expired order. */
    protected void onOrderExpired(OrderExpired event) {}

    /** Receives the event of a triggered stop order. */
    protected void onOrderTriggered(OrderTriggered event) {}

    /** Receives the event of an order whose update is on its way. */
    protected void onOrderPendingUpdate(OrderPendingUpdate event) {}

    /** Receives the event of an order whose cancel is on its way. */
    protected void onOrderPendingCancel(OrderPendingCancel event) {}

    /** Receives the event of an update the system refused. */
    protected void onOrderModifyDenied(OrderModifyDenied event) {}

    /** Receives the event of an update the venue refused. */
    protected void onOrderModifyRejected(OrderModifyRejected event) {}

    /** Receives the event of a cancel the system refused. */
    protected void onOrderCancelDenied(OrderCancelDenied event) {}

    /** Receives the event of a cancel the venue refused. */
    protected void onOrderCancelRejected(OrderCancelRejected event) {}

    /** Receives the event of an updated order. */
    protected void onOrderUpdated(OrderUpdated event) {}

    /** Receives the event of a fill. */
    protected void onOrderFilled(OrderFilled event) {}

    /** Receives the event of a fill the venue took back. */
    protected void onOrderFillVoided(OrderFillVoided event) {}

    /** Receives every order event, after its own hook. */
    protected void onOrderEvent(OrderEvent event) {}

    /** Receives the event of a new position. */
    protected void onPositionOpened(PositionOpened event) {}

    /** Receives the event of a position that a fill changed. */
    protected void onPositionChanged(PositionChanged event) {}

    /** Receives the event of a closed position. */
    protected void onPositionClosed(PositionClosed event) {}

    /** Receives every position event, after its own hook. */
    protected void onPositionEvent(PositionEvent event) {}
}
