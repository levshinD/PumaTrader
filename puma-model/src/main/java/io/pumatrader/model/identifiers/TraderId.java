// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/trader_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

/**
 * A trader, written {@code <name>-<tag>}, such as {@code TRADER-001}.
 *
 * @param value the ID; ASCII, with a non-empty name and tag around the last {@code -}
 */
public record TraderId(String value) implements Comparable<TraderId> {

    private static final String EXTERNAL = "EXTERNAL-0";

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public TraderId {
        Identifiers.checkNameAndTag(value);
    }

    /** The trader for orders that did not come from this system ({@code EXTERNAL-0}). */
    public static TraderId external() {
        return new TraderId(EXTERNAL);
    }

    /** Whether this is {@link #external()}. */
    public boolean isExternal() {
        return value.equals(EXTERNAL);
    }

    /** The part after the last {@code -}. */
    public String tag() {
        return value.substring(value.lastIndexOf('-') + 1);
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(TraderId other) {
        return Identifiers.compare(value, other.value);
    }
}
