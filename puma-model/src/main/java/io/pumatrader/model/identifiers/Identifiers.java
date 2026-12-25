// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;

/** Shared rules for the identifier records. */
final class Identifiers {

    private Identifiers() {
    }

    /**
     * Orders as Rust's {@code str} does: by UTF-8 bytes, which is code point order. {@link
     * String#compareTo} uses UTF-16 units instead, which differs for characters above U+FFFF.
     */
    static int compare(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            int ca = a.codePointAt(i);
            int cb = b.codePointAt(j);
            if (ca != cb) {
                return Integer.compare(ca, cb);
            }
            i += Character.charCount(ca);
            j += Character.charCount(cb);
        }
        return Boolean.compare(i < a.length(), j < b.length());
    }

    /**
     * Upstream's rule for trader and strategy IDs: ASCII, containing {@code -}, with a non-empty
     * name before and tag after the last {@code -}.
     */
    static void checkNameAndTag(String value) {
        Check.validStringAscii(value, "value");
        Check.stringContains(value, "-", "value");
        int dash = value.lastIndexOf('-');
        Check.predicateFalse(dash == 0, "`value` name part (before '-') cannot be empty");
        Check.predicateFalse(dash == value.length() - 1,
                "`value` tag part (after '-') cannot be empty");
    }
}
