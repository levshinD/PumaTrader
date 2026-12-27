// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/mstr.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

/**
 * A point-to-point endpoint name ({@code MStr<Endpoint>}): not empty, not all whitespace, and
 * without the wildcards {@code *} and {@code ?}.
 */
public final class Endpoint {

    private final String value;

    private Endpoint(String value) {
        Names.checkName(value, "Endpoint");
        this.value = value;
    }

    /** An endpoint, validated. */
    public static Endpoint of(String value) {
        return new Endpoint(value);
    }

    public String value() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Endpoint endpoint && endpoint.value.equals(value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
