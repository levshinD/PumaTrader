// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * An {@link Order} the engine can change: by {@link #apply}, or by a setter where upstream edits
 * the order without an event. The cache and the engines hold this type; strategies get the
 * read-only {@code Order}.
 */
public sealed interface MutableOrder extends Order permits OrderBase {

    /**
     * Applies {@code event} to the order.
     *
     * @throws OrderException if the order cannot apply it; the order is then unchanged
     */
    void apply(OrderEvent event);

    /**
     * Puts the order in a list, and rewrites the list ID in its first event
     * ({@code set_order_list_id}). For the order factory: it changes the order itself, so nothing
     * else should call it.
     */
    void setOrderListId(OrderListId id);

    void setPositionId(@Nullable PositionId positionId);

    void setQuantity(Quantity quantity);

    void setLeavesQty(Quantity leavesQty);

    void setEmulationTrigger(@Nullable TriggerType emulationTrigger);

    void setIsQuoteQuantity(boolean isQuoteQuantity);

    void setLiquiditySide(LiquiditySide liquiditySide);

    /**
     * The order {@code init} describes, of the type it names, as upstream's
     * {@code TryFrom<OrderInitialized> for OrderAny}.
     *
     * @throws IllegalArgumentException if the fields fail the type's checks, or the type is one
     *     phase 1 does not port (market-to-limit, if-touched and trailing-stop orders)
     */
    static MutableOrder fromInit(OrderInitialized init) {
        return switch (init.orderType()) {
            case MARKET -> MarketOrder.fromInit(init);
            case LIMIT -> LimitOrder.fromInit(init);
            case STOP_MARKET -> StopMarketOrder.fromInit(init);
            case STOP_LIMIT -> StopLimitOrder.fromInit(init);
            case MARKET_TO_LIMIT, MARKET_IF_TOUCHED, LIMIT_IF_TOUCHED, TRAILING_STOP_MARKET,
                    TRAILING_STOP_LIMIT -> throw new IllegalArgumentException(
                            "Order type " + init.orderType() + " is not supported yet");
        };
    }

    /**
     * The order rebuilt from its history, as upstream's {@code OrderAny::from_events}: built
     * from the first event, which must be an {@link OrderInitialized}, then each later event
     * applied in turn.
     *
     * @throws IllegalArgumentException if {@code events} is empty or does not start with an
     *     {@code OrderInitialized}, or that event fails the order checks
     * @throws OrderException if a later event cannot be applied
     */
    static MutableOrder fromEvents(List<OrderEvent> events) {
        if (events.isEmpty()) {
            throw new IllegalArgumentException("No order events provided to create OrderAny");
        }
        if (!(events.getFirst() instanceof OrderInitialized init)) {
            throw new IllegalArgumentException("First event must be `OrderInitialized`");
        }
        MutableOrder order;
        try {
            order = fromInit(init);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Invalid `OrderInitialized` event: " + e.getMessage(), e);
        }
        for (OrderEvent event : events.subList(1, events.size())) {
            order.apply(event);
        }
        return order;
    }
}
