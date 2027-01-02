// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/factories/order.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.factories;

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.generators.ClientOrderIdGenerator;
import io.pumatrader.common.generators.OrderListIdGenerator;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Objects;

/**
 * Builds a strategy's orders and order lists ({@code OrderFactory}), with its trader and strategy
 * IDs, the clock's time, and client order IDs and order list IDs in sequence.
 *
 * <p>Each method takes an order's required terms and returns a builder for the rest:
 * {@code factory.limit(instrumentId, side, quantity, price).postOnly(true).build()}. Event IDs
 * come from a seeded source, so the same calls give the same orders.
 *
 * <p>Owned by the engine thread; not thread-safe.
 */
public final class OrderFactory {

    private final TraderId traderId;
    private final StrategyId strategyId;
    private final Clock clock;
    private final UuidSource uuids;
    private final ClientOrderIdGenerator clientOrderIds;
    private final OrderListIdGenerator orderListIds;

    /**
     * Creates a factory whose counts start at zero.
     *
     * @param uuids the source of event IDs, and of client order IDs with {@code
     *     useUuidClientOrderIds}
     * @param useUuidClientOrderIds whether client order IDs are UUIDs instead of a sequence
     * @param useHyphensInClientOrderIds whether client order IDs keep their hyphens
     */
    public OrderFactory(
            TraderId traderId,
            StrategyId strategyId,
            Clock clock,
            UuidSource uuids,
            boolean useUuidClientOrderIds,
            boolean useHyphensInClientOrderIds) {
        this.traderId = traderId;
        this.strategyId = strategyId;
        this.clock = clock;
        this.uuids = uuids;
        this.clientOrderIds = new ClientOrderIdGenerator(traderId, strategyId, 0, clock, uuids,
                useUuidClientOrderIds, useHyphensInClientOrderIds);
        this.orderListIds = new OrderListIdGenerator(traderId, strategyId, 0, clock);
    }

    public TraderId traderId() {
        return traderId;
    }

    public StrategyId strategyId() {
        return strategyId;
    }

    // --- IDs ------------------------------------------------------------------------------------

    public long clientOrderIdCount() {
        return clientOrderIds.count();
    }

    /** Sets the client order ID count; the next ID has the one after it. */
    public void setClientOrderIdCount(long count) {
        clientOrderIds.setCount(count);
    }

    public long orderListIdCount() {
        return orderListIds.count();
    }

    /** Sets the order list ID count; the next ID has the one after it. */
    public void setOrderListIdCount(long count) {
        orderListIds.setCount(count);
    }

    /**
     * Continues both counts from the highest cached IDs with this factory's format and tags,
     * whichever strategy owns the orders. A count is never lowered.
     */
    public void restoreIdCounts(CacheView cache) {
        clientOrderIds.restoreCount(cache.clientOrderIds(QueryFilter.ALL));
        orderListIds.restoreCount(
                cache.orderLists(QueryFilter.ALL).stream().map(OrderList::id).toList());
    }

    public ClientOrderId generateClientOrderId() {
        return clientOrderIds.generate();
    }

    public OrderListId generateOrderListId() {
        return orderListIds.generate();
    }

    /** Sets both counts back to zero. */
    public void reset() {
        clientOrderIds.reset();
        orderListIds.reset();
    }

    // --- Orders ---------------------------------------------------------------------------------

    /** A market order. */
    public MarketOrderBuilder market(InstrumentId instrumentId, OrderSide side, Quantity quantity) {
        return new MarketOrderBuilder(this, draft(instrumentId, side, quantity));
    }

    /** A limit order. */
    public LimitOrderBuilder limit(
            InstrumentId instrumentId, OrderSide side, Quantity quantity, Price price) {
        OrderDraft draft = draft(instrumentId, side, quantity);
        draft.price = Objects.requireNonNull(price, "price");
        return new LimitOrderBuilder(this, draft);
    }

    /** A stop-market order. */
    public StopMarketOrderBuilder stopMarket(
            InstrumentId instrumentId, OrderSide side, Quantity quantity, Price triggerPrice) {
        OrderDraft draft = draft(instrumentId, side, quantity);
        draft.triggerPrice = Objects.requireNonNull(triggerPrice, "triggerPrice");
        draft.triggerType = TriggerType.DEFAULT;
        return new StopMarketOrderBuilder(this, draft);
    }

    /** A stop-limit order: a limit order at {@code price} once {@code triggerPrice} trades. */
    public StopLimitOrderBuilder stopLimit(InstrumentId instrumentId, OrderSide side,
            Quantity quantity, Price price, Price triggerPrice) {
        OrderDraft draft = draft(instrumentId, side, quantity);
        draft.price = Objects.requireNonNull(price, "price");
        draft.triggerPrice = Objects.requireNonNull(triggerPrice, "triggerPrice");
        draft.triggerType = TriggerType.DEFAULT;
        return new StopLimitOrderBuilder(this, draft);
    }

    private static OrderDraft draft(InstrumentId instrumentId, OrderSide side, Quantity quantity) {
        return new OrderDraft(
                Objects.requireNonNull(instrumentId, "instrumentId"),
                Objects.requireNonNull(side, "side"),
                Objects.requireNonNull(quantity, "quantity"));
    }

    /** The first event of a drafted order, created now. */
    OrderInitialized init(OrderDraft draft, OrderType type, ClientOrderId clientOrderId) {
        return draft.toInit(type, traderId, strategyId, clientOrderId, uuids.next(),
                clock.timestampNs());
    }

    // --- Lists ----------------------------------------------------------------------------------

    /**
     * An entry with a stop-loss and a take-profit, at the opposite side, linked to it and to each
     * other.
     */
    public BracketBuilder bracket(InstrumentId instrumentId, OrderSide side, Quantity quantity) {
        return new BracketBuilder(this,
                Objects.requireNonNull(instrumentId, "instrumentId"),
                Objects.requireNonNull(side, "side"),
                Objects.requireNonNull(quantity, "quantity"));
    }

    /**
     * Puts orders in a new list ({@code create_list}): draws a list ID, and sets it on each
     * order. The orders should be this factory's; the list takes its strategy ID.
     *
     * @param orders the orders, in list order
     * @param tsInit when the list was created, in UNIX nanoseconds
     * @throws IllegalArgumentException if {@code orders} is empty or spans more than one venue;
     *     nothing changes
     */
    public OrderList createList(List<Order> orders, long tsInit) {
        if (orders.isEmpty()) {
            throw new IllegalArgumentException(
                    "OrderFactory::create_list requires non-empty orders");
        }
        InstrumentId instrumentId = orders.getFirst().instrumentId();
        Venue venue = instrumentId.venue();
        for (Order order : orders) {
            Venue other = order.instrumentId().venue();
            if (!other.equals(venue)) {
                throw new IllegalArgumentException(
                        "OrderFactory::create_list requires all orders to share the same venue; "
                                + "expected " + venue + ", found " + other + " on "
                                + order.clientOrderId());
            }
        }
        OrderListId orderListId = generateOrderListId();
        for (Order order : orders) {
            // Order's only subtype, so the compiler rejects this if a second one appears.
            switch (order) {
                case MutableOrder mutable -> mutable.setOrderListId(orderListId);
            }
        }
        List<ClientOrderId> ids = orders.stream().map(Order::clientOrderId).toList();
        return new OrderList(orderListId, instrumentId, strategyId, ids, tsInit);
    }
}
