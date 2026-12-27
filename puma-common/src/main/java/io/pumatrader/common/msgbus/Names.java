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

import io.pumatrader.core.Check;

/** The validation of topic and endpoint names ({@code MStr::checked}). */
final class Names {

    private Names() { }

    static void checkName(String value, String kind) {
        Check.validStringUtf8(value, "value");
        if (value.indexOf('*') >= 0 || value.indexOf('?') >= 0) {
            throw new IllegalArgumentException(
                    kind + " `value` contained invalid characters, was " + value);
        }
    }
}
