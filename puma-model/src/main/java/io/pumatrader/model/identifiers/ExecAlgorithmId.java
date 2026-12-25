// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/exec_algorithm_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/**
 * An execution algorithm.
 *
 * @param value the ID; non-empty, not all whitespace and ASCII only
 */
public record ExecAlgorithmId(String value) implements Comparable<ExecAlgorithmId> {

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public ExecAlgorithmId {
        Check.validStringAscii(value, "value");
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(ExecAlgorithmId other) {
        return Identifiers.compare(value, other.value);
    }
}
