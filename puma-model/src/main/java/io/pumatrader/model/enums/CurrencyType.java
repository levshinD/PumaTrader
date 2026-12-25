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

/**
 * The type of a currency. Upstream's string form is the constant name ({@code CRYPTO}, {@code
 * FIAT}, {@code COMMODITY_BACKED}), in upstream order.
 */
public enum CurrencyType {
    /** A cryptocurrency or crypto token. */
    CRYPTO,
    /** A government-issued currency. */
    FIAT,
    /** A currency backed by a commodity, such as gold. */
    COMMODITY_BACKED,
}
