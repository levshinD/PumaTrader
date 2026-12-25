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

/**
 * The kind of an {@link OrderEvent}, in upstream order. {@link #PARTIALLY_FILLED} is never an
 * event's kind: an {@link OrderFilled} is {@link #FILLED}, and the order decides whether it is
 * partly or fully filled, as upstream.
 */
public enum OrderEventType {
    INITIALIZED,
    DENIED,
    EMULATED,
    RELEASED,
    SUBMITTED,
    ACCEPTED,
    REJECTED,
    CANCELED,
    EXPIRED,
    TRIGGERED,
    PENDING_UPDATE,
    PENDING_CANCEL,
    MODIFY_DENIED,
    MODIFY_REJECTED,
    CANCEL_DENIED,
    CANCEL_REJECTED,
    UPDATED,
    PARTIALLY_FILLED,
    FILLED,
    FILL_VOIDED
}
