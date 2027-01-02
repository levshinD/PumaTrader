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

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.common.messages.execution.BatchCancelOrders;
import io.pumatrader.common.messages.execution.BatchModifyOrders;
import io.pumatrader.common.messages.execution.CancelAllOrders;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.messages.execution.ModifyOrder;
import io.pumatrader.common.messages.execution.QueryAccount;
import io.pumatrader.common.messages.execution.QueryOrder;
import io.pumatrader.common.messages.execution.SubmitOrder;
import io.pumatrader.common.messages.execution.SubmitOrderList;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Endpoint;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.common.msgbus.Topic;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderException;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.orders.OrderListValidationException;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

/**
 * The order commands of a registered {@link Strategy}, and the only code in this module that
 * writes to the cache. It stays package-private, so that user code never reaches the writable
 * {@link Cache} or a {@link MutableOrder}. {@link Strategy} documents each command.
 */
final class StrategyOrders {

    private final TraderId traderId;
    private final StrategyId strategyId;
    private final Clock clock;
    private final Cache cache;
    private final MessageBus bus;
    private final UuidSource uuids;
    private final ComponentLogger log;
    private final boolean logCommands;
    private final OrderFactory factory;
    private final GtdExpiry gtdExpiry;
    private final BooleanSupplier exiting;

    /** @param exiting whether a market exit is running, when most new orders are denied */
    StrategyOrders(TraderId traderId, StrategyId strategyId, StrategyConfig config, Clock clock,
            Cache cache, MessageBus bus, UuidSource uuids, ComponentLogger log,
            BooleanSupplier exiting) {
        this.traderId = traderId;
        this.strategyId = strategyId;
        this.clock = clock;
        this.cache = cache;
        this.bus = bus;
        this.uuids = uuids;
        this.log = log;
        this.logCommands = config.logCommands();
        this.factory = new OrderFactory(traderId, strategyId, clock, uuids,
                config.useUuidClientOrderIds(), config.useHyphensInClientOrderIds());
        this.gtdExpiry = new GtdExpiry(config.manageGtdExpiry(), strategyId, clock, cache, log,
                id -> cancel(id, null, null));
        this.exiting = exiting;
    }

    GtdExpiry gtdExpiry() {
        return gtdExpiry;
    }

    OrderFactory factory() {
        return factory;
    }

    void restoreIdCounts() {
        factory.restoreIdCounts(cache);
    }

    // -- Submit ----------------------------------------------------------------------------------

    void submit(Order order, @Nullable PositionId positionId, @Nullable ClientId clientId,
            @Nullable Params params) {
        long tsInit = clock.timestampNs();
        ClientOrderId clientOrderId = order.clientOrderId();
        if (order.status() != OrderStatus.INITIALIZED) {
            throw new IllegalStateException("Order denied: invalid status for " + clientOrderId
                    + ", expected INITIALIZED");
        }
        refuseLocalRouting(order);
        Order cached = cache.order(clientOrderId);
        if (cached != null && !cached.isActiveLocal()) {
            throw new IllegalStateException("Order denied: duplicate " + clientOrderId);
        }
        if (isDeniedByExit(order)) {
            deny(order, MarketExit.DENIED);
            return;
        }
        cache.addOrder(mutable(order), positionId, clientId, true);
        publishInitialized(order);
        sendToRisk(new SubmitOrder(traderId, clientId, strategyId, order.instrumentId(),
                clientOrderId, order.initEvent(), order.execAlgorithmId(), positionId,
                nonEmpty(params), uuids.next(), tsInit, null));
        gtdExpiry.set(order);
    }

    void submitList(List<Order> orders, @Nullable PositionId positionId,
            @Nullable ClientId clientId, @Nullable Params params) {
        if (orders.isEmpty()) {
            throw new IllegalArgumentException("OrderList denied: no orders to submit");
        }
        for (Order order : orders) {
            if (order.status() != OrderStatus.INITIALIZED) {
                throw new IllegalStateException("Order in list denied: invalid status for "
                        + order.clientOrderId() + ", expected INITIALIZED");
            }
        }
        Order first = orders.getFirst();
        Venue venue = first.venue();
        for (Order order : orders) {
            if (!order.venue().equals(venue)) {
                throw new IllegalArgumentException("OrderList denied: orders must share the same "
                        + "venue; expected " + venue + ", found " + order.venue() + " on "
                        + order.clientOrderId());
            }
        }
        orders.forEach(StrategyOrders::refuseLocalRouting);
        if (orders.stream().anyMatch(this::isDeniedByExit)) {
            orders.forEach(order -> deny(order, MarketExit.DENIED));
            return;
        }

        long tsInit = clock.timestampNs();
        OrderListId given = first.orderListId();
        OrderListId listId = given == null ? factory.generateOrderListId() : given;
        OrderList list = new OrderList(listId, first.instrumentId(),
                given == null ? strategyId : first.strategyId(),
                orders.stream().map(Order::clientOrderId).toList(), tsInit);
        checkNew(list);

        // Nothing has changed until here, except that a new list has used up its ID.
        if (given == null) {
            orders.forEach(order -> mutable(order).setOrderListId(listId));
        }
        cache.addOrderList(list);
        for (Order order : orders) {
            cache.addOrder(mutable(order), positionId, clientId, true);
        }
        orders.forEach(this::publishInitialized);
        List<OrderInitialized> inits = orders.stream().map(Order::initEvent).toList();
        sendToRisk(new SubmitOrderList(traderId, clientId, strategyId, list, inits,
                first.execAlgorithmId(), positionId, nonEmpty(params), uuids.next(), tsInit,
                null));
        orders.forEach(gtdExpiry::set);
    }

    /** Whether a market exit is running and the order is neither reduce-only nor its own. */
    private boolean isDeniedByExit(Order order) {
        List<String> tags = order.tags();
        return exiting.getAsBoolean() && !order.isReduceOnly()
                && (tags == null || !tags.contains(MarketExit.TAG));
    }

    /** Caches the order if its ID is new, then denies it, and publishes both ({@code deny_order}). */
    private void deny(Order order, String reason) {
        ClientOrderId id = order.clientOrderId();
        log.warn("Order " + id + " denied: " + reason);
        long now = clock.timestampNs();
        var event = new OrderDenied(traderId, strategyId, order.instrumentId(), id, reason,
                uuids.next(), now, now, null);
        if (!cache.orderExists(id)) {
            cache.addOrder(mutable(order), null, null, true);
            publishInitialized(order);
        }
        try {
            cache.updateOrder(event);
        } catch (OrderException e) {
            log.warn("Failed to apply OrderDenied event: " + e.getMessage());
            return;
        }
        bus.publishOrderEvent(bus.switchboard().eventOrderTopic(strategyId), event);
    }

    private void checkNew(OrderList list) {
        try {
            list.validate();
        } catch (OrderListValidationException e) {
            throw new IllegalArgumentException("OrderList denied: " + e.getMessage(), e);
        }
        if (cache.orderListExists(list.id())) {
            throw new IllegalStateException("OrderList denied: duplicate " + list.id());
        }
        for (ClientOrderId id : list.clientOrderIds()) {
            if (cache.orderExists(id)) {
                throw new IllegalStateException("Order in list denied: duplicate " + id);
            }
        }
    }

    private void publishInitialized(Order order) {
        bus.publishOrderEvent(bus.switchboard().eventOrderTopic(order.strategyId()),
                order.initEvent());
    }

    // -- Modify ----------------------------------------------------------------------------------

    void modify(OrderModification change, @Nullable ClientId clientId, @Nullable Params params) {
        Order order = cached(change.clientOrderId(), "modify");
        refuseLocalRouting(order);
        if (!changes(order, change, order.isPendingUpdate())) {
            throw new IllegalArgumentException("Cannot create command ModifyOrder: quantity, "
                    + "price, and trigger were either None or the same as existing values");
        }
        if (order.isClosed() || order.isPendingCancel()) {
            log.warn("Cannot create command ModifyOrder: state is " + order.status() + ", "
                    + order.clientOrderId());
            return;
        }
        ClientId route = clientFor(order, clientId);
        UUID4 commandId = uuids.next();
        if (markPendingUpdate(order, commandId, change.quantity())) {
            sendToRisk(modifyCommand(order, change, route, commandId, clock.timestampNs(),
                    nonEmpty(params)));
        }
    }

    void modifyAll(List<OrderModification> changes, @Nullable ClientId clientId,
            @Nullable Params params) {
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Cannot batch modify empty order list");
        }
        long tsInit = clock.timestampNs();
        List<Order> orders = changes.stream()
                .map(change -> cached(change.clientOrderId(), "modify")).toList();
        InstrumentId instrumentId = orders.getFirst().instrumentId();
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            checkBatch(order, instrumentId, "modify");
            if (!changes(order, changes.get(i), false)) {
                throw new IllegalArgumentException("Cannot create command BatchModifyOrders: "
                        + "quantity, price, and trigger were either None or the same as existing "
                        + "values for " + order.clientOrderId());
            }
            if (order.isClosed() || order.isPendingCancel()) {
                throw new IllegalStateException("Cannot create command BatchModifyOrders: state "
                        + "is " + order.status() + ", " + order.clientOrderId());
            }
        }

        Params sent = nonEmpty(params);
        List<ModifyOrder> modifies = new ArrayList<>(orders.size());
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            OrderModification change = changes.get(i);
            UUID4 commandId = uuids.next();
            if (markPendingUpdate(order, commandId, change.quantity())) {
                modifies.add(modifyCommand(order, change, clientId, commandId, tsInit, sent));
            }
        }
        if (modifies.isEmpty()) {
            log.warn("Cannot send `BatchModifyOrders`, no valid modify commands");
            return;
        }
        sendToRisk(new BatchModifyOrders(traderId, clientId, strategyId, instrumentId, modifies,
                uuids.next(), tsInit, sent, null));
    }

    private ModifyOrder modifyCommand(Order order, OrderModification change,
            @Nullable ClientId clientId, UUID4 commandId, long tsInit, @Nullable Params params) {
        return new ModifyOrder(traderId, clientId, strategyId, order.instrumentId(),
                order.clientOrderId(), order.venueOrderId(), change.quantity(), change.price(),
                change.triggerPrice(), commandId, tsInit, params, null);
    }

    /**
     * Whether {@code change} gives the order a new value, or, with {@code repeats}, any quantity.
     *
     * @throws IllegalArgumentException if the order's type has no such price
     */
    private static boolean changes(Order order, OrderModification change, boolean repeats) {
        Quantity quantity = change.quantity();
        boolean changes =
                quantity != null && (repeats || !quantity.equals(order.quantity()));
        Price price = change.price();
        if (price != null) {
            if (!Order.LIMIT_ORDER_TYPES.contains(order.orderType())) {
                throw new IllegalArgumentException(
                        order.orderType() + " orders do not have a LIMIT price");
            }
            changes |= !price.equals(order.price());
        }
        Price trigger = change.triggerPrice();
        if (trigger != null) {
            if (!Order.STOP_ORDER_TYPES.contains(order.orderType())) {
                throw new IllegalArgumentException(
                        order.orderType() + " orders do not have a STOP trigger price");
            }
            changes |= !trigger.equals(order.triggerPrice());
        }
        return changes;
    }

    // -- Cancel ----------------------------------------------------------------------------------

    void cancel(ClientOrderId clientOrderId, @Nullable ClientId clientId,
            @Nullable Params params) {
        long tsInit = clock.timestampNs();
        Order order = cached(clientOrderId, "cancel");
        refuseLocalRouting(order);
        ClientId route = clientFor(order, clientId);
        UUID4 commandId = uuids.next();
        if (markPendingCancel(order, commandId)) {
            sendToExec(cancelCommand(order, route, commandId, tsInit, nonEmpty(params)));
            if (cache.isOrderPendingCancelLocal(clientOrderId)) {
                gtdExpiry.cancel(clientOrderId);
            }
        }
    }

    void cancelBatch(List<ClientOrderId> clientOrderIds, @Nullable ClientId clientId,
            @Nullable Params params) {
        if (clientOrderIds.isEmpty()) {
            throw new IllegalArgumentException("Cannot batch cancel empty order list");
        }
        long tsInit = clock.timestampNs();
        List<Order> orders = clientOrderIds.stream().map(id -> cached(id, "cancel")).toList();
        InstrumentId instrumentId = orders.getFirst().instrumentId();
        for (Order order : orders) {
            checkBatch(order, instrumentId, "cancel");
        }

        Params sent = nonEmpty(params);
        List<CancelOrder> cancels = new ArrayList<>(orders.size());
        for (Order order : orders) {
            UUID4 commandId = uuids.next();
            if (markPendingCancel(order, commandId)) {
                cancels.add(cancelCommand(order, clientId, commandId, tsInit, sent));
            }
        }
        if (cancels.isEmpty()) {
            log.warn("Cannot send `BatchCancelOrders`, no valid cancel commands");
            return;
        }
        sendToExec(new BatchCancelOrders(traderId, clientId, strategyId, instrumentId, cancels,
                uuids.next(), tsInit, sent, null));
    }

    private CancelOrder cancelCommand(Order order, @Nullable ClientId clientId, UUID4 commandId,
            long tsInit, @Nullable Params params) {
        return new CancelOrder(traderId, clientId, strategyId, order.instrumentId(),
                order.clientOrderId(), order.venueOrderId(), commandId, tsInit, params, null);
    }

    void cancelAll(InstrumentId instrumentId, @Nullable OrderSide side,
            @Nullable ClientId clientId, boolean strategyOnly, @Nullable Params params) {
        if (!strategyOnly) {
            UUID4 commandId = uuids.next();
            sendToExec(new CancelAllOrders(traderId, clientId, strategyId, instrumentId, side,
                    commandId, clock.timestampNs(), nonEmpty(params), commandId));
            return;
        }

        QueryFilter own = QueryFilter.instrument(instrumentId).andStrategy(strategyId);
        List<ClientOrderId> open = idsFor(cache.ordersOpen(own, side), clientId);
        List<ClientOrderId> emulated = idsFor(cache.ordersEmulated(own, side), clientId);
        List<ClientOrderId> inflight = idsFor(cache.ordersInflight(own, side), clientId);
        // A sorted set: an order can be in several of these, and cancels go out in order of ID.
        var ids = new TreeSet<ClientOrderId>();
        ids.addAll(open);
        ids.addAll(emulated);
        ids.addAll(inflight);
        // An order submitted earlier in the same handler stays local until its queued command is
        // processed, so it is not open or in flight yet.
        ids.addAll(idsFor(cache.ordersActiveLocal(own, side), clientId));
        for (ExecAlgorithmId algorithm : cache.execAlgorithmIds()) {
            ids.addAll(idsFor(cache.ordersForExecAlgorithm(algorithm, own, side), clientId));
        }

        String sideText = side == null ? "" : " " + side;
        if (ids.isEmpty()) {
            log.info("No " + instrumentId + " open, emulated, or inflight" + sideText
                    + " orders to cancel");
            return;
        }
        logCanceling(open.size(), "open", sideText, instrumentId);
        logCanceling(emulated.size(), "emulated", sideText, instrumentId);
        logCanceling(inflight.size(), "inflight", sideText, instrumentId);

        // The routes are read before the first cancel, as upstream.
        record Route(ClientOrderId id, @Nullable ClientId clientId) {}
        List<Route> routes = ids.stream()
                .map(id -> new Route(id, clientId != null ? clientId : cache.clientId(id)))
                .toList();
        List<RuntimeException> errors = new ArrayList<>();
        for (Route route : routes) {
            try {
                cancel(route.id(), route.clientId(), params);
            } catch (RuntimeException e) {
                errors.add(e);
            }
        }
        throwAll(errors);
    }

    /** The IDs of {@code orders}, without those that belong to another client. */
    private List<ClientOrderId> idsFor(List<Order> orders, @Nullable ClientId clientId) {
        return orders.stream()
                .map(Order::clientOrderId)
                .filter(id -> {
                    ClientId owner = clientId == null ? null : cache.clientId(id);
                    return owner == null || owner.equals(clientId);
                })
                .toList();
    }

    private void logCanceling(int count, String kind, String side, InstrumentId instrumentId) {
        if (count > 0) {
            log.info("Canceling " + count + " " + kind + side + " " + instrumentId + " order"
                    + (count == 1 ? "" : "s"));
        }
    }

    private static void throwAll(List<RuntimeException> errors) {
        if (errors.isEmpty()) {
            return;
        }
        if (errors.size() == 1) {
            throw errors.getFirst();
        }
        var all = new IllegalStateException(String.join("; ",
                errors.stream().map(e -> String.valueOf(e.getMessage())).toList()));
        errors.forEach(all::addSuppressed);
        throw all;
    }

    // -- Close -----------------------------------------------------------------------------------

    void close(Position position, CloseOptions options) {
        if (position.isClosed()) {
            log.warn("Cannot close position (already closed): " + position.id());
            return;
        }
        close(position.id(), position.instrumentId(), position.side(), position.quantity(),
                options);
    }

    void closeAll(InstrumentId instrumentId, @Nullable PositionSide side, CloseOptions options) {
        List<Position> positions = cache.positionsOpen(
                QueryFilter.instrument(instrumentId).andStrategy(strategyId), side);
        String sideText = side == null ? "" : " " + side;
        if (positions.isEmpty()) {
            log.info("No " + instrumentId + " open" + sideText + " positions to close");
            return;
        }
        log.info("Closing " + positions.size() + " open" + sideText + " position"
                + (positions.size() == 1 ? "" : "s"));
        // Positions are live here, so their values are read before the first order goes out.
        record Open(PositionId id, PositionSide side, Quantity quantity) {}
        List<Open> open = positions.stream()
                .map(p -> new Open(p.id(), p.side(), p.quantity())).toList();
        for (Open position : open) {
            close(position.id(), instrumentId, position.side(), position.quantity(), options);
        }
    }

    private void close(PositionId positionId, InstrumentId instrumentId, PositionSide side,
            Quantity quantity, CloseOptions options) {
        OrderSide closingSide = Order.closingSide(side);
        if (closingSide == null) {
            log.warn("Cannot close flat position: " + positionId);
            return;
        }
        Quantity rounded = closingQuantity(instrumentId, quantity);
        if (rounded == null) {
            return;
        }
        Order order = factory.market(instrumentId, closingSide, rounded)
                .timeInForce(options.timeInForce())
                .reduceOnly(options.reduceOnly())
                .quoteQuantity(options.quoteQuantity())
                .tags(options.tags())
                .build();
        submit(order, positionId, options.clientId(), options.params());
    }

    /** Whether {@link #closeAll} would act on the position: send an order, or report an error. */
    boolean needsClosing(Position position) {
        try {
            return closingQuantity(position.instrumentId(), position.quantity()) != null;
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** The quantity rounded down to the size increment, or null, with a warning, if that is 0. */
    private @Nullable Quantity closingQuantity(InstrumentId instrumentId, Quantity quantity) {
        Instrument instrument = cache.instrument(instrumentId);
        if (instrument == null) {
            throw new IllegalStateException("Cannot close position: instrument " + instrumentId
                    + " is not cached");
        }
        Quantity rounded = quantity.checkedFloorToIncrement(instrument.sizeIncrement());
        if (rounded == null) {
            throw new IllegalStateException(
                    "close quantity cannot be aligned to the size increment");
        }
        if (rounded.isZero()) {
            log.warn("Cannot close " + instrumentId + " position: quantity " + quantity
                    + " is below the size increment");
            return null;
        }
        return rounded;
    }

    // -- Query -----------------------------------------------------------------------------------

    void queryAccount(AccountId accountId, @Nullable ClientId clientId, @Nullable Params params) {
        sendToExec(new QueryAccount(traderId, clientId, accountId, uuids.next(),
                clock.timestampNs(), params, null));
    }

    void queryOrder(Order order, @Nullable ClientId clientId, @Nullable Params params) {
        sendToExec(new QueryOrder(traderId, clientId, strategyId, order.instrumentId(),
                order.clientOrderId(), order.venueOrderId(), uuids.next(), clock.timestampNs(),
                params, null));
    }

    // -- Pending marks ---------------------------------------------------------------------------

    /** Marks an order pending update, and returns whether its command can be sent. */
    private boolean markPendingUpdate(Order order, UUID4 commandId,
            @Nullable Quantity requested) {
        if (order.isActiveLocal()) {
            return true;
        }
        AccountId accountId = requireAccountId(order, "pending update");
        long now = clock.timestampNs();
        var event = new OrderPendingUpdate(order.traderId(), order.strategyId(),
                order.instrumentId(), order.clientOrderId(), accountId, uuids.next(), now, now,
                false, order.venueOrderId(), commandId, order.pendingUpdateQuantity(requested));
        if (!apply(event, "pending update")) {
            return false;
        }
        publishMark(event, bus.switchboard().orderPendingUpdateTopic(order.instrumentId()));
        return true;
    }

    /** Marks an order pending cancel, and returns whether its command can be sent. */
    private boolean markPendingCancel(Order order, UUID4 commandId) {
        if (order.isClosed() || order.isPendingCancel()) {
            log.warn("Cannot cancel order: state is " + order.status() + ", "
                    + order.clientOrderId());
            return false;
        }
        if (order.isActiveLocal()) {
            return true;
        }
        AccountId accountId = requireAccountId(order, "pending cancel");
        long now = clock.timestampNs();
        var event = new OrderPendingCancel(order.traderId(), order.strategyId(),
                order.instrumentId(), order.clientOrderId(), accountId, uuids.next(), now, now,
                false, order.venueOrderId(), commandId);
        if (!apply(event, "pending cancel")) {
            return false;
        }
        cache.updateOrderPendingCancelLocal(order);
        publishMark(event, bus.switchboard().orderPendingCancelTopic(order.instrumentId()));
        return true;
    }

    private boolean apply(OrderEvent event, String name) {
        try {
            cache.updateOrder(event);
            return true;
        } catch (OrderException e) {
            if (e.kind() != OrderException.Kind.INVALID_STATE_TRANSITION) {
                throw e;
            }
            log.warn("InvalidStateTrigger: " + e.getMessage() + ", did not apply " + name
                    + " event");
            return false;
        }
    }

    private void publishMark(OrderEvent event, Topic instrumentTopic) {
        bus.publishOrderEvent(bus.switchboard().eventOrderTopic(event.strategyId()), event);
        bus.publishOrderEvent(instrumentTopic, event);
    }

    private static AccountId requireAccountId(Order order, String operation) {
        AccountId accountId = order.accountId();
        if (accountId == null) {
            throw new IllegalStateException("Cannot generate " + operation + " event for "
                    + order.clientOrderId() + ": account_id is not set");
        }
        return accountId;
    }

    // -- Helpers ---------------------------------------------------------------------------------

    private Order cached(ClientOrderId clientOrderId, String operation) {
        try {
            return cache.tryOrder(clientOrderId);
        } catch (IllegalStateException e) {
            throw new IllegalStateException("Cannot " + operation + " order: " + e.getMessage(),
                    e);
        }
    }

    /** The client a command goes to: an algorithm's order remembers its own. */
    private @Nullable ClientId clientFor(Order order, @Nullable ClientId clientId) {
        return clientId == null && order.execAlgorithmId() != null
                ? cache.clientId(order.clientOrderId()) : clientId;
    }

    private static void checkBatch(Order order, InstrumentId instrumentId, String operation) {
        if (!order.instrumentId().equals(instrumentId)) {
            throw new IllegalArgumentException("Cannot batch " + operation + " orders for "
                    + "different instruments: " + instrumentId + " vs " + order.instrumentId());
        }
        if (order.isActiveLocal()) {
            throw new IllegalStateException(
                    "Cannot include emulated or local orders in batch " + operation);
        }
    }

    /**
     * Refuses an order whose commands upstream routes to the order emulator, or to the execution
     * algorithm that holds it. Neither exists before phase 3.
     */
    private static void refuseLocalRouting(Order order) {
        if (order.emulationTrigger() != null || order.isEmulated()) {
            throw new UnsupportedOperationException("Order " + order.clientOrderId()
                    + " is emulated, which is not supported yet");
        }
        if (order.execAlgorithmId() != null && order.isActiveLocal()) {
            throw new UnsupportedOperationException("Order " + order.clientOrderId()
                    + " has an execution algorithm, which is not supported yet");
        }
    }

    /** The order as the type the cache stores. */
    private static MutableOrder mutable(Order order) {
        // Order's only subtype, so the compiler rejects this if a second one appears.
        return switch (order) {
            case MutableOrder mutable -> mutable;
        };
    }

    private static @Nullable Params nonEmpty(@Nullable Params params) {
        return params == null || params.isEmpty() ? null : params;
    }

    private void sendToRisk(TradingCommand command) {
        send(Switchboard.RISK_ENGINE_QUEUE_EXECUTE, command);
    }

    private void sendToExec(TradingCommand command) {
        send(Switchboard.EXEC_ENGINE_QUEUE_EXECUTE, command);
    }

    private void send(Endpoint endpoint, TradingCommand command) {
        if (logCommands) {
            log.info("[CMD]--> " + command);
        }
        bus.send(TradingCommand.class, endpoint, command);
    }
}
