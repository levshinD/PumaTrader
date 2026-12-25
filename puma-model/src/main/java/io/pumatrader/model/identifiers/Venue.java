// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/venue.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/**
 * A trading venue, such as {@code DERIBIT}.
 *
 * @param value the ID; non-empty, not all whitespace and ASCII only
 */
public record Venue(String value) implements Comparable<Venue> {

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public Venue {
        Check.validStringAscii(value, "value");
    }

    private static final String SYNTHETIC = "SYNTH";

    /** The venue of synthetic instruments ({@code SYNTH}). */
    public static Venue synthetic() {
        return new Venue(SYNTHETIC);
    }

    /** Whether this is {@link #synthetic()}. */
    public boolean isSynthetic() {
        return value.equals(SYNTHETIC);
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(Venue other) {
        return Identifiers.compare(value, other.value);
    }
}
