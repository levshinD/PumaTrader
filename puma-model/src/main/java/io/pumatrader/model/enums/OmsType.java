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
 * The order management system (OMS) type for a trading venue or trading strategy.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum OmsType {
    /** There is no specific type of order management specified (will defer to the venue OMS). */
    UNSPECIFIED(0),
    /** The netting type where there is one position per instrument. */
    NETTING(1),
    /**
     * The hedging type where there can be multiple positions per instrument. This can be in
     * LONG/SHORT directions, by position/ticket ID, or tracked virtually by the system.
     */
    HEDGING(2);

    private final int value;

    OmsType(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<OmsType> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, OmsType::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static OmsType parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
