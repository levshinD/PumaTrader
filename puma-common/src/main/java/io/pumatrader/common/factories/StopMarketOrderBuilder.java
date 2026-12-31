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
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.StopMarketOrder;
import java.util.Objects;

/** Builds a stop-market order from an {@link OrderFactory}. */
public final class StopMarketOrderBuilder
        extends RestingOrderBuilder<StopMarketOrderBuilder> {

    StopMarketOrderBuilder(OrderFactory factory, OrderDraft draft) {
        super(factory, draft);
    }

    /** The price that triggers the order; {@link TriggerType#DEFAULT} by default. */
    public StopMarketOrderBuilder triggerType(TriggerType value) {
        draft.triggerType = Objects.requireNonNull(value, "triggerType");
        return this;
    }

    @Override
    StopMarketOrderBuilder self() {
        return this;
    }

    @Override
    OrderType type() {
        return OrderType.STOP_MARKET;
    }

    @Override
    Order fromInit(OrderInitialized init) {
        return StopMarketOrder.fromInit(init);
    }
}
