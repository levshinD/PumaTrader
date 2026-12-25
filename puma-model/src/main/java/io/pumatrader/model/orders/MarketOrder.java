// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/market.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import io.pumatrader.core.RustDebug;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.jspecify.annotations.Nullable;

/**
 * An order to buy or sell at the best available price, as upstream's {@code MarketOrder}. A
 * venue may hold a protection price, which an update can set; {@link #price()} returns it.
 */
public final class MarketOrder extends OrderBase {

    private @Nullable Price protectionPrice;

    private MarketOrder(OrderInitialized init) {
        super(init);
    }

    /** A builder for a new market order. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The market order {@code init} describes, as upstream's {@code TryFrom<OrderInitialized>}.
     *
     * @throws IllegalArgumentException if the fields fail the market order checks
     */
    public static MarketOrder fromInit(OrderInitialized init) {
        check(init.quantity(), init.timeInForce());
        return new MarketOrder(normalized(init, OrderType.MARKET, false, null, null, null, null,
                null, null, null));
    }

    private static void check(Quantity quantity, io.pumatrader.model.enums.TimeInForce tif) {
        checkQuantity(quantity);
        io.pumatrader.core.Check.predicateFalse(tif == io.pumatrader.model.enums.TimeInForce.GTD,
                "GTD not supported for Market orders");
    }

    @Override
    void afterApply(OrderEvent event) {
        if (event instanceof OrderUpdated update) {
            Price protection = update.protectionPrice();
            if (protection != null) {
                protectionPrice = protection;
            }
            core.applyUpdatedQuantity(update.quantity());
        }
    }

    /** The protection price, or null. */
    public @Nullable Price protectionPrice() {
        return protectionPrice;
    }

    @Override
    public @Nullable Price price() {
        return protectionPrice;
    }

    @Override
    public @Nullable Price triggerPrice() {
        return null;
    }

    @Override
    public @Nullable TriggerType triggerType() {
        return null;
    }

    @Override
    public @Nullable Long expireTime() {
        return null;
    }

    @Override
    public boolean isPostOnly() {
        return false;
    }

    @Override
    public @Nullable Quantity displayQty() {
        return null;
    }

    @Override
    public @Nullable InstrumentId triggerInstrumentId() {
        return null;
    }

    /** Whether a protection price is set. */
    @Override
    public boolean hasPrice() {
        return protectionPrice != null;
    }

    @Override
    public @Nullable Boolean isTriggered() {
        return null;
    }

    /** Upstream's {@code Display}. */
    @Override
    public String toString() {
        return "MarketOrder(" + orderSide() + " " + quantity().toFormattedString() + " "
            + instrumentId() + " @ " + orderType() + " " + timeInForce()
            + ", status=" + status()
            + ", client_order_id=" + clientOrderId()
            + ", venue_order_id=" + optionString(venueOrderId())
            + ", position_id=" + optionString(positionId())
            + ", exec_algorithm_id=" + optionString(execAlgorithmId())
            + ", exec_spawn_id=" + optionString(execSpawnId())
            + ", tags=" + RustDebug.optionUstrList(tags())
            + ")";
    }

    /** Builds a {@link MarketOrder}. */
    public static final class Builder extends OrderBase.Builder<Builder, MarketOrder> {

        private Builder() {}

        @Override
        Builder self() {
            return this;
        }

        @Override
        public MarketOrder build() {
            check(requiredQuantity(), requiredTimeInForce());
            return new MarketOrder(init(OrderType.MARKET, false, null, null, null, null, null,
                    null, null));
        }
    }
}
