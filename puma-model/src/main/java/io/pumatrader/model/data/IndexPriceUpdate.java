// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/index.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;

/**
 * An update of an instrument's index price.
 *
 * @param instrumentId the instrument
 * @param value the index price
 * @param tsEvent UNIX timestamp (nanoseconds) when the update occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the instance was initialized
 */
public record IndexPriceUpdate(InstrumentId instrumentId, Price value, long tsEvent, long tsInit)
        implements Data {

    /** Upstream's {@code Display}: instrument, value, event time, init time. */
    @Override
    public String toString() {
        return instrumentId + "," + value + "," + Long.toUnsignedString(tsEvent) + ","
                + Long.toUnsignedString(tsInit);
    }
}
