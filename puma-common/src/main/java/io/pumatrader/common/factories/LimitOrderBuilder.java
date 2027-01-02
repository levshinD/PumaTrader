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

import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.orders.LimitOrder;
import io.pumatrader.model.orders.Order;

/** Builds a limit order from an {@link OrderFactory}. */
public final class LimitOrderBuilder extends RestingOrderBuilder<LimitOrderBuilder> {

    LimitOrderBuilder(OrderFactory factory, OrderDraft draft) {
        super(factory, draft);
    }

    /** Whether the order may only add liquidity. */
    public LimitOrderBuilder postOnly(boolean value) {
        draft.postOnly = value;
        return this;
    }

    @Override
    LimitOrderBuilder self() {
        return this;
    }

    @Override
    OrderType type() {
        return OrderType.LIMIT;
    }

    @Override
    Order fromInit(OrderInitialized init) {
        return LimitOrder.fromInit(init);
    }
}
