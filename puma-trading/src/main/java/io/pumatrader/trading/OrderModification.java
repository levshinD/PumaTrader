// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The new values for one order of {@link Strategy#modifyOrders} ({@code BatchModifyOrder}). A null
 * value stays as it is.
 *
 * @param clientOrderId the order
 * @param quantity the new quantity, or null
 * @param price the new limit price, or null
 * @param triggerPrice the new trigger price, or null
 */
public record OrderModification(ClientOrderId clientOrderId, @Nullable Quantity quantity,
        @Nullable Price price, @Nullable Price triggerPrice) {

    /** Checks the required field. */
    public OrderModification {
        Objects.requireNonNull(clientOrderId, "clientOrderId");
    }
}
