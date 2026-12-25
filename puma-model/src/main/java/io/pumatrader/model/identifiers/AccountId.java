// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/account_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/**
 * An account, written {@code <issuer>-<number>}, such as {@code DERIBIT-001}.
 *
 * @param value the ID; ASCII, with a non-empty issuer and account around the first {@code -}
 */
public record AccountId(String value) implements Comparable<AccountId> {

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public AccountId {
        Check.validStringAscii(value, "value");
        Check.stringContains(value, "-", "value");
        int dash = value.indexOf('-');
        Check.predicateFalse(dash == 0, "`value` issuer part (before '-') cannot be empty");
        Check.predicateFalse(dash == value.length() - 1,
                "`value` account part (after '-') cannot be empty");
    }

    /**
     * The issuer, the part before the first {@code -}, as a venue. Upstream skips validation
     * here; an issuer of only whitespace, which upstream accepts, is rejected by {@link Venue}.
     */
    public Venue issuer() {
        return new Venue(value.substring(0, value.indexOf('-')));
    }

    /** The issuer's account number, the part after the first {@code -}. */
    public String issuersId() {
        return value.substring(value.indexOf('-') + 1);
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(AccountId other) {
        return Identifiers.compare(value, other.value);
    }
}
