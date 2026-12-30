// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/factories/order.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.factories;

import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;

/**
 * The optional terms of every order type but market orders.
 *
 * @param <B> the builder's own type
 * @param <T> the order type
 */
public abstract sealed class RestingOrderBuilder<
                B extends RestingOrderBuilder<B, T>, T extends Order>
        extends FactoryOrderBuilder<B, T>
        permits LimitOrderBuilder, StopMarketOrderBuilder, StopLimitOrderBuilder {

    RestingOrderBuilder(OrderFactory factory, OrderDraft draft) {
        super(factory, draft);
    }

    /** UNIX timestamp (nanoseconds) when the order expires; required for GTD. */
    public B expireTime(@Nullable Long value) {
        draft.expireTime = value;
        return self();
    }

    /** The quantity to show on the book; at most the order's. */
    public B displayQty(@Nullable Quantity value) {
        draft.displayQty = value;
        return self();
    }

    /** The price that releases the order if it is emulated, or {@code null} for no emulation. */
    public B emulationTrigger(@Nullable TriggerType value) {
        draft.emulationTrigger = value;
        return self();
    }

    /** The instrument whose price triggers the order, if not its own. */
    public B triggerInstrumentId(@Nullable InstrumentId value) {
        draft.triggerInstrumentId = value;
        return self();
    }
}
