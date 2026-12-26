// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/bar.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.core.Check;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;

/**
 * An aggregated bar: open, high, low and close prices and volume.
 *
 * @param barType the bar type
 * @param open the open price
 * @param high the high price
 * @param low the low price
 * @param close the close price
 * @param volume the volume
 * @param tsEvent UNIX timestamp (nanoseconds) when the bar closed
 * @param tsInit UNIX timestamp (nanoseconds) when the instance was initialized
 */
public record Bar(BarType barType, Price open, Price high, Price low, Price close, Quantity volume,
        long tsEvent, long tsInit) implements Data {

    /**
     * Checks the prices ({@code new_checked}), in upstream's order, reporting the first that fails.
     *
     * @throws IllegalArgumentException with upstream's message
     */
    public Bar {
        Check.predicateTrue(high.compareTo(open) >= 0, "high >= open");
        Check.predicateTrue(high.compareTo(low) >= 0, "high >= low");
        Check.predicateTrue(high.compareTo(close) >= 0, "high >= close");
        Check.predicateTrue(low.compareTo(close) <= 0, "low <= close");
        Check.predicateTrue(low.compareTo(open) <= 0, "low <= open");
        assert open.precision() == high.precision() && open.precision() == low.precision()
                && open.precision() == close.precision()
                : "Bar prices must share a uniform precision";
    }

    /** The bar type's instrument. */
    @Override
    public InstrumentId instrumentId() {
        return barType.instrumentId();
    }

    /** Upstream's {@code Display}: bar type, open, high, low, close, volume, event time. */
    @Override
    public String toString() {
        return barType + "," + open + "," + high + "," + low + "," + close + "," + volume + ","
                + Long.toUnsignedString(tsEvent);
    }
}
