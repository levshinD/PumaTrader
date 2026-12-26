// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.model.identifiers.InstrumentId;

/**
 * Market data ({@code Data}). Sealed over the types ported so far; the order book types join in
 * phase 4.
 */
public sealed interface Data
        permits QuoteTick, TradeTick, Bar, MarkPriceUpdate, IndexPriceUpdate, FundingRateUpdate {

    /** The instrument the data is for. */
    InstrumentId instrumentId();

    /** UNIX timestamp (nanoseconds) when the data event occurred. */
    long tsEvent();

    /** UNIX timestamp (nanoseconds) when the instance was initialized ({@code HasTsInit}). */
    long tsInit();
}
