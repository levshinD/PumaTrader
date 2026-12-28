// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/identifiers.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
package io.pumatrader.common.messages.data;

import io.pumatrader.model.data.BarType;
import java.util.List;

/**
 * A subscribe or unsubscribe command over a list of bar types.
 *
 * @param <C> the command type
 */
public interface BarTypeListCommand<C extends BarTypeListCommand<C>> {

    /** The bar types, deduplicated in first-occurrence order; non-empty. */
    List<BarType> barTypes();

    /**
     * Returns this command for other bar types, with every other field kept ({@code
     * with_bar_types}).
     *
     * @throws IllegalArgumentException if the list is empty
     */
    C withBarTypes(List<BarType> barTypes);

    /** Returns this command for one bar type. */
    default C withBarTypes(BarType barType) {
        return withBarTypes(List.of(barType));
    }

    /**
     * The one bar type ({@code single_bar_type}).
     *
     * @throws IdentifierCountException if the list holds more than one
     */
    default BarType singleBarType() {
        return IdentifierLists.single(barTypes(), "subscription", "bar type");
    }
}
