// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.TradeId;

/**
 * An event that an order cannot apply, as upstream's {@code OrderError}. The order is left
 * unchanged.
 */
public final class OrderException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The kind of error, as upstream's {@code OrderError} variants. */
    public enum Kind {
        /** The event's kind is not valid for the order's type or state. */
        INVALID_ORDER_EVENT,
        /** The order's status does not allow the event. */
        INVALID_STATE_TRANSITION,
        /** A second {@code OrderInitialized} was applied. */
        ALREADY_INITIALIZED,
        /** A command rejection arrived in a pending state with no status to restore. */
        NO_PREVIOUS_STATE,
        /** A fill with the same trade ID and price was already applied. */
        DUPLICATE_FILL,
        /** A fill void repeats the cumulative correction already applied to its trade. */
        DUPLICATE_FILL_VOID,
        /** A fill void voids less than the correction already applied to its trade. */
        STALE_FILL_VOID,
        /** A fill void is zero or voids more than its fill. */
        OVER_VOID,
        /** A fill void's commission is missing or conflicts with its fill's commission. */
        INVALID_FILL_VOID_COMMISSION,
        /** An invariant failed, such as an event for another order or a quantity overflow. */
        INVARIANT,
        /** No cached order has the client order ID ({@code OrderError::NotFound}). */
        NOT_FOUND
    }

    private final Kind kind;

    OrderException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    static OrderException invalidOrderEvent() {
        return new OrderException(Kind.INVALID_ORDER_EVENT, "Invalid event for order type");
    }

    static OrderException invalidStateTransition() {
        return new OrderException(Kind.INVALID_STATE_TRANSITION, "Invalid order state transition");
    }

    static OrderException alreadyInitialized() {
        return new OrderException(Kind.ALREADY_INITIALIZED, "Order was already initialized");
    }

    static OrderException noPreviousState() {
        return new OrderException(Kind.NO_PREVIOUS_STATE, "Order had no previous state");
    }

    static OrderException duplicateFill(TradeId tradeId) {
        return new OrderException(Kind.DUPLICATE_FILL,
                "Duplicate fill: trade_id " + tradeId + " already applied to order");
    }

    static OrderException duplicateFillVoid(TradeId tradeId) {
        return new OrderException(Kind.DUPLICATE_FILL_VOID, "Duplicate fill void: trade_id "
                + tradeId + " already has this cumulative correction");
    }

    static OrderException staleFillVoid(TradeId tradeId) {
        return new OrderException(Kind.STALE_FILL_VOID,
                "Fill void for trade_id " + tradeId + " is older than the applied correction");
    }

    static OrderException overVoid(TradeId tradeId) {
        return new OrderException(Kind.OVER_VOID,
                "Fill void quantity exceeds the original fill for trade_id " + tradeId);
    }

    static OrderException invalidFillVoidCommission(TradeId tradeId) {
        return new OrderException(Kind.INVALID_FILL_VOID_COMMISSION,
                "Fill void commission is missing or conflicts with trade_id " + tradeId);
    }

    /** {@code OrderError::NotFound}: "Order not found: {id}", raised by the cache. */
    public static OrderException notFound(ClientOrderId clientOrderId) {
        return new OrderException(Kind.NOT_FOUND, "Order not found: " + clientOrderId);
    }

    static OrderException invariant(String message) {
        return new OrderException(Kind.INVARIANT, message);
    }

    /** The kind of error. */
    public Kind kind() {
        return kind;
    }
}
