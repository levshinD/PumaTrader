// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/position_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/**
 * A position. Any non-blank text, including non-ASCII.
 *
 * @param value the ID; non-empty and not all whitespace
 */
public record PositionId(String value) implements Comparable<PositionId> {

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public PositionId {
        Check.validStringUtf8(value, "value");
    }

    /** Whether the ID is a virtual one made by the system, which starts {@code P-}. */
    public boolean isVirtual() {
        return value.startsWith("P-");
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(PositionId other) {
        return Identifiers.compare(value, other.value);
    }
}
