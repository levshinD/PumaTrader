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

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The terms of an order being built, with upstream's defaults. */
final class OrderDraft {

    final InstrumentId instrumentId;
    final OrderSide side;
    final Quantity quantity;
    TimeInForce timeInForce = TimeInForce.GTC;
    boolean postOnly;
    boolean reduceOnly;
    boolean quoteQuantity;
    @Nullable Price price;
    @Nullable Price triggerPrice;
    @Nullable TriggerType triggerType;
    @Nullable Long expireTime;
    @Nullable Quantity displayQty;
    @Nullable TriggerType emulationTrigger;
    @Nullable InstrumentId triggerInstrumentId;
    @Nullable ContingencyType contingencyType;
    @Nullable OrderListId orderListId;
    @Nullable List<ClientOrderId> linkedOrderIds;
    @Nullable ClientOrderId parentOrderId;
    @Nullable ExecAlgorithmId execAlgorithmId;
    @Nullable Map<String, String> execAlgorithmParams;
    @Nullable List<String> tags;

    OrderDraft(InstrumentId instrumentId, OrderSide side, Quantity quantity) {
        this.instrumentId = instrumentId;
        this.side = side;
        this.quantity = quantity;
    }

    /** The order's first event. With an execution algorithm, the order is its own spawn ID. */
    OrderInitialized toInit(OrderType type, TraderId traderId, StrategyId strategyId,
            ClientOrderId clientOrderId, UUID4 eventId, long ts) {
        return new OrderInitialized(traderId, strategyId, instrumentId, clientOrderId, side, type,
                quantity, timeInForce, postOnly, reduceOnly, quoteQuantity, false, eventId, ts, ts,
                price, null, triggerPrice, triggerType, null, null, null, expireTime, displayQty,
                emulationTrigger, triggerInstrumentId, contingencyType, orderListId,
                linkedOrderIds, parentOrderId, execAlgorithmId, execAlgorithmParams,
                execAlgorithmId == null ? null : clientOrderId, tags, null);
    }
}
