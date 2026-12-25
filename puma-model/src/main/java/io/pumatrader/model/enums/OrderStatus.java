// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import java.util.Optional;

/**
 * The status of an order. Open: {@code ACCEPTED}, {@code TRIGGERED}, {@code PENDING_UPDATE},
 * {@code PENDING_CANCEL}, {@code PARTIALLY_FILLED}. In flight: {@code SUBMITTED}, {@code
 * PENDING_UPDATE}, {@code PENDING_CANCEL}. Closed: {@code DENIED}, {@code REJECTED}, {@code
 * CANCELED}, {@code EXPIRED}, {@code FILLED}, {@code VOIDED}.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum OrderStatus {
    /** The order is initialized (instantiated) within the system. */
    INITIALIZED(1),
    /**
     * The order was denied by the system, either for being invalid, unprocessable, or exceeding a
     * risk limit.
     */
    DENIED(2),
    /** The order became emulated by the system in the {@code OrderEmulator} component. */
    EMULATED(3),
    /** The order was released by the system from the {@code OrderEmulator} component. */
    RELEASED(4),
    /**
     * The order was submitted by the system to the external service or trading venue (awaiting
     * acknowledgement).
     */
    SUBMITTED(5),
    /**
     * The order was acknowledged by the trading venue as being received and valid (may now be
     * working).
     */
    ACCEPTED(6),
    /** The order was rejected by the trading venue. */
    REJECTED(7),
    /** The order was canceled (closed/done). */
    CANCELED(8),
    /** The order reached a GTD expiration (closed/done). */
    EXPIRED(9),
    /** The order STOP price was triggered on a trading venue. */
    TRIGGERED(10),
    /** The order is currently pending a request to modify on a trading venue. */
    PENDING_UPDATE(11),
    /** The order is currently pending a request to cancel on a trading venue. */
    PENDING_CANCEL(12),
    /** The order has been partially filled on a trading venue. */
    PARTIALLY_FILLED(13),
    /** The order has been completely filled on a trading venue (closed/done). */
    FILLED(14),
    /** The order is terminal after an authoritative venue void or fill correction. */
    VOIDED(15);

    private final int value;

    OrderStatus(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<OrderStatus> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, OrderStatus::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static OrderStatus parse(String value) {
        return EnumStrings.parse(values(), value);
    }

    /** Whether an order in this status is working at the venue. */
    public boolean isOpen() {
        return switch (this) {
            case ACCEPTED, TRIGGERED, PENDING_UPDATE, PENDING_CANCEL, PARTIALLY_FILLED -> true;
            default -> false;
        };
    }

    /** Whether an order in this status is done: it cannot change any more. */
    public boolean isClosed() {
        return switch (this) {
            case DENIED, REJECTED, CANCELED, EXPIRED, FILLED, VOIDED -> true;
            default -> false;
        };
    }

    /** Whether a request for an order in this status is waiting for the venue's answer. */
    public boolean isInflight() {
        return switch (this) {
            case SUBMITTED, PENDING_UPDATE, PENDING_CANCEL -> true;
            default -> false;
        };
    }

    /** Whether an order in this status can be canceled. */
    public boolean isCancellable() {
        return switch (this) {
            case ACCEPTED, TRIGGERED, PENDING_UPDATE, PARTIALLY_FILLED -> true;
            default -> false;
        };
    }
}
