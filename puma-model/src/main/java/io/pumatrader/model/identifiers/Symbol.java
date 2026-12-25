// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/symbol.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/**
 * An instrument's ticker at its venue, such as {@code BTC-PERPETUAL}. Any non-blank
 * text, including non-ASCII.
 *
 * @param value the ID; non-empty and not all whitespace
 */
public record Symbol(String value) implements Comparable<Symbol> {

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public Symbol {
        Check.validStringUtf8(value, "value");
    }

    /** Whether the symbol has a {@code .}, as composite symbols such as {@code ES.FUT} do. */
    public boolean isComposite() {
        return value.indexOf('.') >= 0;
    }

    /** The part before the first {@code .}, or the whole symbol. */
    public String root() {
        int dot = value.indexOf('.');
        return dot < 0 ? value : value.substring(0, dot);
    }

    /** The subscription topic: the symbol, or its root followed by {@code *} if composite. */
    public String topic() {
        String root = root();
        return root.equals(value) ? root : root + "*";
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(Symbol other) {
        return Identifiers.compare(value, other.value);
    }
}
