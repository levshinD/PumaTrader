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
 * The 'Time in Force' instruction for an order.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum TimeInForce {
    /** Good Till Cancel (GTC) - Remains active until canceled. */
    GTC(1),
    /**
     * Immediate or Cancel (IOC) - Executes immediately to the extent possible, with any unfilled
     * portion canceled.
     */
    IOC(2),
    /**
     * Fill or Kill (FOK) - Executes in its entirety immediately or is canceled if full execution is
     * not possible.
     */
    FOK(3),
    /**
     * Good Till Date (GTD) - Remains active until the specified expiration date or time is reached.
     */
    GTD(4),
    /** Day - Remains active until the close of the current trading session. */
    DAY(5),
    /** At the Opening (ATO) - Executes at the market opening or expires if not filled. */
    AT_THE_OPEN(6),
    /** At the Closing (ATC) - Executes at the market close or expires if not filled. */
    AT_THE_CLOSE(7);

    private final int value;

    TimeInForce(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<TimeInForce> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, TimeInForce::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static TimeInForce parse(String value) {
        return EnumStrings.parse(values(), value);
    }
}
