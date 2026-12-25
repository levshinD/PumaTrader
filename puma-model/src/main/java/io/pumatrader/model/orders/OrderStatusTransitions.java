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

import static io.pumatrader.model.enums.OrderStatus.ACCEPTED;
import static io.pumatrader.model.enums.OrderStatus.CANCELED;
import static io.pumatrader.model.enums.OrderStatus.DENIED;
import static io.pumatrader.model.enums.OrderStatus.EMULATED;
import static io.pumatrader.model.enums.OrderStatus.EXPIRED;
import static io.pumatrader.model.enums.OrderStatus.FILLED;
import static io.pumatrader.model.enums.OrderStatus.INITIALIZED;
import static io.pumatrader.model.enums.OrderStatus.PARTIALLY_FILLED;
import static io.pumatrader.model.enums.OrderStatus.PENDING_CANCEL;
import static io.pumatrader.model.enums.OrderStatus.PENDING_UPDATE;
import static io.pumatrader.model.enums.OrderStatus.REJECTED;
import static io.pumatrader.model.enums.OrderStatus.RELEASED;
import static io.pumatrader.model.enums.OrderStatus.SUBMITTED;
import static io.pumatrader.model.enums.OrderStatus.TRIGGERED;
import static io.pumatrader.model.enums.OrderStatus.VOIDED;

import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.events.order.OrderEventType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The order state machine: upstream's {@code OrderStatus::transition} table as data. A
 * {@code FILLED} entry means "filled or partly filled"; the order decides which after the fill.
 */
public final class OrderStatusTransitions {

    private OrderStatusTransitions() {}

    private static final Map<OrderStatus, Map<OrderEventType, OrderStatus>> TABLE = build();

    private static Map<OrderStatus, Map<OrderEventType, OrderStatus>> build() {
        Map<OrderStatus, Map<OrderEventType, OrderStatus>> t = new EnumMap<>(OrderStatus.class);
        // In upstream order, with upstream's comments.
        rule(t, INITIALIZED, OrderEventType.DENIED, DENIED);
        rule(t, INITIALIZED, OrderEventType.EMULATED, EMULATED); // Emulated orders
        rule(t, INITIALIZED, OrderEventType.RELEASED, RELEASED); // Emulated orders
        rule(t, INITIALIZED, OrderEventType.SUBMITTED, SUBMITTED);
        rule(t, INITIALIZED, OrderEventType.REJECTED, REJECTED); // External orders
        rule(t, INITIALIZED, OrderEventType.ACCEPTED, ACCEPTED); // External orders
        rule(t, INITIALIZED, OrderEventType.CANCELED, CANCELED); // External orders
        rule(t, INITIALIZED, OrderEventType.EXPIRED, EXPIRED); // External orders
        rule(t, INITIALIZED, OrderEventType.TRIGGERED, TRIGGERED); // External orders
        rule(t, INITIALIZED, OrderEventType.UPDATED, INITIALIZED); // In-place modification
        rule(t, EMULATED, OrderEventType.CANCELED, CANCELED); // Emulated orders
        rule(t, EMULATED, OrderEventType.EXPIRED, EXPIRED); // Emulated orders
        rule(t, EMULATED, OrderEventType.UPDATED, EMULATED); // In-place modification
        rule(t, EMULATED, OrderEventType.RELEASED, RELEASED); // Emulated orders
        rule(t, RELEASED, OrderEventType.SUBMITTED, SUBMITTED); // Emulated orders
        rule(t, RELEASED, OrderEventType.DENIED, DENIED); // Emulated orders
        rule(t, RELEASED, OrderEventType.CANCELED, CANCELED); // Execution algo
        rule(t, RELEASED, OrderEventType.UPDATED, RELEASED); // In-place modification
        rule(t, SUBMITTED, OrderEventType.PENDING_UPDATE, PENDING_UPDATE);
        rule(t, SUBMITTED, OrderEventType.PENDING_CANCEL, PENDING_CANCEL);
        rule(t, SUBMITTED, OrderEventType.MODIFY_REJECTED, SUBMITTED);
        // Cancel can fail before submission is acknowledged
        rule(t, SUBMITTED, OrderEventType.CANCEL_REJECTED, SUBMITTED);
        rule(t, SUBMITTED, OrderEventType.REJECTED, REJECTED);
        rule(t, SUBMITTED, OrderEventType.CANCELED, CANCELED); // FOK and IOC cases
        rule(t, SUBMITTED, OrderEventType.ACCEPTED, ACCEPTED);
        rule(t, SUBMITTED, OrderEventType.UPDATED, SUBMITTED);
        rule(t, SUBMITTED, OrderEventType.FILLED, FILLED);
        rule(t, ACCEPTED, OrderEventType.REJECTED, REJECTED); // StopLimit order
        rule(t, ACCEPTED, OrderEventType.PENDING_UPDATE, PENDING_UPDATE);
        rule(t, ACCEPTED, OrderEventType.PENDING_CANCEL, PENDING_CANCEL);
        rule(t, ACCEPTED, OrderEventType.MODIFY_REJECTED, ACCEPTED);
        // Acceptance can overtake a cancel rejection
        rule(t, ACCEPTED, OrderEventType.CANCEL_REJECTED, ACCEPTED);
        rule(t, ACCEPTED, OrderEventType.CANCELED, CANCELED);
        rule(t, ACCEPTED, OrderEventType.TRIGGERED, TRIGGERED);
        rule(t, ACCEPTED, OrderEventType.UPDATED, ACCEPTED); // Updates should preserve state
        rule(t, ACCEPTED, OrderEventType.EXPIRED, EXPIRED);
        rule(t, ACCEPTED, OrderEventType.FILLED, FILLED);
        rule(t, ACCEPTED, OrderEventType.FILL_VOIDED, ACCEPTED);
        rule(t, CANCELED, OrderEventType.FILLED, FILLED); // Real world possibility
        rule(t, CANCELED, OrderEventType.FILL_VOIDED, CANCELED);
        rule(t, CANCELED, OrderEventType.UPDATED, CANCELED);
        rule(t, PENDING_UPDATE, OrderEventType.REJECTED, REJECTED);
        rule(t, PENDING_UPDATE, OrderEventType.ACCEPTED, ACCEPTED);
        rule(t, PENDING_UPDATE, OrderEventType.CANCELED, CANCELED);
        rule(t, PENDING_UPDATE, OrderEventType.EXPIRED, EXPIRED);
        rule(t, PENDING_UPDATE, OrderEventType.TRIGGERED, TRIGGERED);
        rule(t, PENDING_UPDATE, OrderEventType.SUBMITTED, PENDING_UPDATE); // Real world possibility
        rule(t, PENDING_UPDATE, OrderEventType.PENDING_UPDATE, PENDING_UPDATE); // Multiple requests
        rule(t, PENDING_UPDATE, OrderEventType.PENDING_CANCEL, PENDING_CANCEL);
        // Preserve in-flight modification
        rule(t, PENDING_UPDATE, OrderEventType.CANCEL_REJECTED, PENDING_UPDATE);
        // Handled by modify_rejected to restore previous_status
        rule(t, PENDING_UPDATE, OrderEventType.MODIFY_REJECTED, PENDING_UPDATE);
        // Handled by updated to restore previous_status
        rule(t, PENDING_UPDATE, OrderEventType.UPDATED, PENDING_UPDATE);
        rule(t, PENDING_UPDATE, OrderEventType.FILLED, FILLED);
        rule(t, PENDING_UPDATE, OrderEventType.FILL_VOIDED, PENDING_UPDATE);
        rule(t, PENDING_CANCEL, OrderEventType.REJECTED, REJECTED);
        rule(t, PENDING_CANCEL, OrderEventType.PENDING_CANCEL, PENDING_CANCEL); // Multiple requests
        // Preserve in-flight cancellation
        rule(t, PENDING_CANCEL, OrderEventType.MODIFY_REJECTED, PENDING_CANCEL);
        // Handled by cancel_rejected to restore previous_status
        rule(t, PENDING_CANCEL, OrderEventType.CANCEL_REJECTED, PENDING_CANCEL);
        rule(t, PENDING_CANCEL, OrderEventType.CANCELED, CANCELED);
        rule(t, PENDING_CANCEL, OrderEventType.EXPIRED, EXPIRED);
        rule(t, PENDING_CANCEL, OrderEventType.ACCEPTED, ACCEPTED); // Allow failed cancel requests
        // Handled by updated to restore previous_status
        rule(t, PENDING_CANCEL, OrderEventType.UPDATED, PENDING_CANCEL);
        rule(t, PENDING_CANCEL, OrderEventType.FILLED, FILLED);
        rule(t, PENDING_CANCEL, OrderEventType.FILL_VOIDED, PENDING_CANCEL);
        rule(t, TRIGGERED, OrderEventType.REJECTED, REJECTED);
        rule(t, TRIGGERED, OrderEventType.PENDING_UPDATE, PENDING_UPDATE);
        rule(t, TRIGGERED, OrderEventType.PENDING_CANCEL, PENDING_CANCEL);
        rule(t, TRIGGERED, OrderEventType.MODIFY_REJECTED, TRIGGERED);
        rule(t, TRIGGERED, OrderEventType.CANCEL_REJECTED, TRIGGERED);
        rule(t, TRIGGERED, OrderEventType.CANCELED, CANCELED);
        rule(t, TRIGGERED, OrderEventType.EXPIRED, EXPIRED);
        rule(t, TRIGGERED, OrderEventType.FILLED, FILLED);
        rule(t, TRIGGERED, OrderEventType.UPDATED, TRIGGERED);
        rule(t, TRIGGERED, OrderEventType.FILL_VOIDED, TRIGGERED);
        rule(t, PARTIALLY_FILLED, OrderEventType.PENDING_UPDATE, PENDING_UPDATE);
        rule(t, PARTIALLY_FILLED, OrderEventType.PENDING_CANCEL, PENDING_CANCEL);
        rule(t, PARTIALLY_FILLED, OrderEventType.MODIFY_REJECTED, PARTIALLY_FILLED);
        rule(t, PARTIALLY_FILLED, OrderEventType.CANCEL_REJECTED, PARTIALLY_FILLED);
        rule(t, PARTIALLY_FILLED, OrderEventType.CANCELED, CANCELED);
        rule(t, PARTIALLY_FILLED, OrderEventType.EXPIRED, EXPIRED);
        rule(t, PARTIALLY_FILLED, OrderEventType.FILLED, FILLED);
        rule(t, PARTIALLY_FILLED, OrderEventType.ACCEPTED, ACCEPTED);
        rule(t, PARTIALLY_FILLED, OrderEventType.UPDATED, PARTIALLY_FILLED);
        rule(t, PARTIALLY_FILLED, OrderEventType.FILL_VOIDED, PARTIALLY_FILLED);
        rule(t, FILLED, OrderEventType.FILL_VOIDED, VOIDED);
        rule(t, FILLED, OrderEventType.UPDATED, FILLED);
        rule(t, EXPIRED, OrderEventType.FILLED, FILLED); // Real world possibility
        rule(t, EXPIRED, OrderEventType.FILL_VOIDED, EXPIRED);
        rule(t, EXPIRED, OrderEventType.UPDATED, EXPIRED);
        rule(t, VOIDED, OrderEventType.FILL_VOIDED, VOIDED);
        Map<OrderStatus, Map<OrderEventType, OrderStatus>> frozen =
                new EnumMap<>(OrderStatus.class);
        t.forEach((status, row) -> frozen.put(status, Collections.unmodifiableMap(row)));
        return Collections.unmodifiableMap(frozen);
    }

    private static void rule(Map<OrderStatus, Map<OrderEventType, OrderStatus>> table,
            OrderStatus from, OrderEventType event, OrderStatus to) {
        OrderStatus previous = table.computeIfAbsent(from, s -> new EnumMap<>(OrderEventType.class))
                .put(event, to);
        if (previous != null) {
            throw new IllegalStateException("duplicate rule " + from + " + " + event);
        }
    }

    /**
     * The status after {@code event} in {@code status}, or null if the table does not allow it.
     * A denied modify or cancel keeps any status, as upstream's first rule.
     */
    public static @Nullable OrderStatus next(OrderStatus status, OrderEventType event) {
        if (event == OrderEventType.MODIFY_DENIED || event == OrderEventType.CANCEL_DENIED) {
            return status;
        }
        Map<OrderEventType, OrderStatus> row = TABLE.get(status);
        return row == null ? null : row.get(event);
    }

    /**
     * The status after {@code event} in {@code status}.
     *
     * @throws OrderException ({@code INVALID_STATE_TRANSITION}) if the table does not allow it
     */
    public static OrderStatus transition(OrderStatus status, OrderEventType event) {
        OrderStatus next = next(status, event);
        if (next == null) {
            throw OrderException.invalidStateTransition();
        }
        return next;
    }

    /** The table's rules, by status then event, not counting the denied-command rule. */
    public static Map<OrderStatus, Map<OrderEventType, OrderStatus>> rules() {
        return TABLE;
    }
}
