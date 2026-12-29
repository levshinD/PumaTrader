// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/list.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The IDs of a group of related orders. The orders themselves live in the cache.
 *
 * <p>Building a list never fails, as upstream: {@link #validate()} checks that it is non-empty
 * and has no repeated client order IDs, so a strategy can deny a bad list with an event instead
 * of an exception. The instrument is the first order's and stands for the list; the orders may
 * trade other instruments at the same venue. Two lists are equal when their IDs are.
 */
public final class OrderList {

    private final OrderListId id;
    private final InstrumentId instrumentId;
    private final StrategyId strategyId;
    private final List<ClientOrderId> clientOrderIds;
    private final long tsInit;

    /**
     * Creates a list without checking it, as upstream's {@code OrderList::new}.
     *
     * @param id the list ID
     * @param instrumentId the instrument that stands for the list
     * @param strategyId the strategy that owns the orders
     * @param clientOrderIds the orders, in list order
     * @param tsInit when the list was created, in UNIX nanoseconds
     */
    public OrderList(
            OrderListId id,
            InstrumentId instrumentId,
            StrategyId strategyId,
            List<ClientOrderId> clientOrderIds,
            long tsInit) {
        this.id = Objects.requireNonNull(id, "id");
        this.instrumentId = Objects.requireNonNull(instrumentId, "instrumentId");
        this.strategyId = Objects.requireNonNull(strategyId, "strategyId");
        this.clientOrderIds = List.copyOf(clientOrderIds);
        this.tsInit = tsInit;
    }

    /**
     * Builds a list from orders, taking its ID, instrument and strategy from the first.
     *
     * @param orders the orders, in list order
     * @param tsInit when the list was created, in UNIX nanoseconds
     * @return the list
     * @throws IllegalArgumentException if {@code orders} is empty, the first order has no list
     *     ID, or the orders are on more than one venue
     */
    public static OrderList fromOrders(List<? extends Order> orders, long tsInit) {
        if (orders.isEmpty()) {
            throw new IllegalArgumentException("OrderList::from_orders requires non-empty orders");
        }
        Order first = orders.getFirst();
        @Nullable OrderListId listId = first.orderListId();
        if (listId == null) {
            throw new IllegalArgumentException(
                    "OrderList::from_orders requires first order to have order_list_id");
        }
        Venue venue = first.venue();
        for (Order order : orders) {
            if (!order.venue().equals(venue)) {
                throw new IllegalArgumentException(
                        "OrderList::from_orders requires all orders to share the same venue; "
                                + "expected " + venue + ", found " + order.venue() + " on "
                                + order.clientOrderId());
            }
        }
        List<ClientOrderId> ids = orders.stream().map(Order::clientOrderId).toList();
        return new OrderList(listId, first.instrumentId(), first.strategyId(), ids, tsInit);
    }

    /**
     * Checks that the list has orders and no client order ID twice.
     *
     * @throws OrderListValidationException if it does not
     */
    public void validate() {
        if (clientOrderIds.isEmpty()) {
            throw new OrderListValidationException(
                    OrderListValidationException.Kind.EMPTY_CLIENT_ORDER_IDS, id);
        }
        Set<ClientOrderId> unique = new HashSet<>(clientOrderIds);
        if (unique.size() != clientOrderIds.size()) {
            throw new OrderListValidationException(
                    OrderListValidationException.Kind.DUPLICATE_CLIENT_ORDER_IDS, id);
        }
    }

    /** Returns the list ID. */
    public OrderListId id() {
        return id;
    }

    /** Returns the instrument that stands for the list: the first order's. */
    public InstrumentId instrumentId() {
        return instrumentId;
    }

    /** Returns the strategy that owns the orders. */
    public StrategyId strategyId() {
        return strategyId;
    }

    /** Returns the orders' client order IDs, in list order. */
    public List<ClientOrderId> clientOrderIds() {
        return clientOrderIds;
    }

    /** Returns when the list was created, in UNIX nanoseconds. */
    public long tsInit() {
        return tsInit;
    }

    /** Returns the first order's client order ID, if the list has any. */
    public Optional<ClientOrderId> first() {
        return clientOrderIds.isEmpty() ? Optional.empty() : Optional.of(clientOrderIds.getFirst());
    }

    /** Returns the number of orders. */
    public int size() {
        return clientOrderIds.size();
    }

    /** Returns whether the list has no orders. */
    public boolean isEmpty() {
        return clientOrderIds.isEmpty();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof OrderList list && id.equals(list.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    /** Returns upstream's {@code Display} form; the IDs print as Rust's {@code Debug} list. */
    @Override
    public String toString() {
        String ids = clientOrderIds.stream()
                .map(cid -> "\"" + cid.value() + "\"")
                .collect(Collectors.joining(", ", "[", "]"));
        return "OrderList(id=" + id + ", instrument_id=" + instrumentId + ", strategy_id="
                + strategyId + ", client_order_ids=" + ids + ", ts_init=" + tsInit + ")";
    }
}
