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

import io.pumatrader.model.identifiers.OrderListId;

/** An order list that fails {@link OrderList#validate()}, as upstream's error enum. */
public final class OrderListValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The kind of failure, as upstream's {@code OrderListValidationError} variants. */
    public enum Kind {
        /** The list has no client order IDs. */
        EMPTY_CLIENT_ORDER_IDS,
        /** The list holds a client order ID more than once. */
        DUPLICATE_CLIENT_ORDER_IDS
    }

    private final Kind kind;
    private final transient OrderListId orderListId;

    OrderListValidationException(Kind kind, OrderListId orderListId) {
        super(message(kind, orderListId));
        this.kind = kind;
        this.orderListId = orderListId;
    }

    /** Returns the kind of failure. */
    public Kind kind() {
        return kind;
    }

    /** Returns the ID of the list that failed. */
    public OrderListId orderListId() {
        return orderListId;
    }

    private static String message(Kind kind, OrderListId id) {
        return switch (kind) {
            case EMPTY_CLIENT_ORDER_IDS -> "OrderList " + id + " has no orders";
            case DUPLICATE_CLIENT_ORDER_IDS ->
                    "OrderList " + id + " contains duplicate client_order_ids";
        };
    }
}
