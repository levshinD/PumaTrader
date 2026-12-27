// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import org.jspecify.annotations.Nullable;

/**
 * An event in an order's life, from {@link OrderInitialized} to a terminal state.
 *
 * <p>Only the fields every event has are here. Upstream's {@code OrderEvent} trait also has
 * about 50 accessors that return {@code None} when an event lacks a field; in Java, switch on the
 * sealed type instead. Events are immutable, so they can cross threads.
 */
public sealed interface OrderEvent
        permits OrderInitialized,
                OrderDenied,
                OrderEmulated,
                OrderReleased,
                OrderSubmitted,
                OrderAccepted,
                OrderRejected,
                OrderCanceled,
                OrderExpired,
                OrderTriggered,
                OrderPendingUpdate,
                OrderPendingCancel,
                OrderModifyDenied,
                OrderModifyRejected,
                OrderCancelDenied,
                OrderCancelRejected,
                OrderUpdated,
                OrderFilled,
                OrderFillVoided {

    /** The kind of event, as upstream's {@code OrderEventType}. */
    OrderEventType kind();

    /** The event's type name, such as {@code OrderFilled}, as upstream's {@code type_name}. */
    default String typeName() {
        return getClass().getSimpleName();
    }

    /** The trader ID associated with the event. */
    TraderId traderId();

    /** The strategy ID associated with the event. */
    StrategyId strategyId();

    /** The instrument ID associated with the event. */
    InstrumentId instrumentId();

    /** The client order ID associated with the event. */
    ClientOrderId clientOrderId();

    /**
     * The venue order ID the event carries, or null ({@code OrderEventAny::venue_order_id}).
     * Events that carry one override this with their record component.
     */
    default @Nullable VenueOrderId venueOrderId() {
        return null;
    }

    /** The unique identifier for the event. */
    UUID4 eventId();

    /** UNIX timestamp (nanoseconds) when the event occurred. */
    long tsEvent();

    /** UNIX timestamp (nanoseconds) when the event was initialized. */
    long tsInit();

    /**
     * If the event was generated during reconciliation. Events that never come from
     * reconciliation (denials, emulation, submission) return false, as upstream.
     */
    default boolean reconciliation() {
        return false;
    }

    /** The ID of the command or event that caused this event, or null. */
    @Nullable UUID4 causationId();

    /**
     * Upstream's {@code Debug} form; {@link Object#toString} gives upstream's {@code Display}
     * form.
     */
    String toDebugString();
}
