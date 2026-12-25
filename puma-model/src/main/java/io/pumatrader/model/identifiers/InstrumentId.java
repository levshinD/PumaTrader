// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/instrument_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import java.util.Comparator;

/**
 * An instrument: a symbol at a venue, written {@code SYMBOL.VENUE}, such as {@code
 * BTC-PERPETUAL.DERIBIT}. Ordered by symbol, then venue.
 *
 * @param symbol the symbol, which may itself contain {@code .}
 * @param venue the venue
 */
public record InstrumentId(Symbol symbol, Venue venue) implements Comparable<InstrumentId> {

    private static final Comparator<InstrumentId> ORDER =
            Comparator.comparing(InstrumentId::symbol).thenComparing(InstrumentId::venue);

    /**
     * Parses {@code SYMBOL.VENUE}, splitting on the last {@code .} ({@code FromStr}).
     *
     * @throws IllegalArgumentException with upstream's message if there is no {@code .} or
     *     either part is invalid
     */
    public static InstrumentId parse(String value) {
        int dot = value.lastIndexOf('.');
        if (dot < 0) {
            throw new IllegalArgumentException("invalid `InstrumentId` value '" + value
                    + "': missing '.' separator between symbol and venue components");
        }
        Venue venue;
        try {
            venue = new Venue(value.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid `InstrumentId` value '" + value
                    + "': invalid venue: " + e.getMessage(), e);
        }
        Symbol symbol;
        try {
            symbol = new Symbol(value.substring(0, dot));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid `InstrumentId` value '" + value
                    + "': invalid symbol: " + e.getMessage(), e);
        }
        return new InstrumentId(symbol, venue);
    }

    /** Whether the venue is {@link Venue#synthetic()}. */
    public boolean isSynthetic() {
        return venue.isSynthetic();
    }

    @Override
    public String toString() {
        return symbol + "." + venue;
    }

    @Override
    public int compareTo(InstrumentId other) {
        return ORDER.compare(this, other);
    }
}
