// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/limit.rs @ 3bc9d273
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

/** An order to buy or sell at a given price or better, as upstream's {@code LimitOrder}. */
public final class LimitOrder extends OrderBase {

    private Price price;

    private final @Nullable Long expireTime;
    private final boolean postOnly;
    private final @Nullable Quantity displayQty;
    private final @Nullable InstrumentId triggerInstrumentId;

    private LimitOrder(OrderInitialized init) {
        super(init);
        this.price = java.util.Objects.requireNonNull(init.price());

        this.expireTime = init.expireTime();
        this.postOnly = init.postOnly();
        this.displayQty = init.displayQty();
        this.triggerInstrumentId = init.triggerInstrumentId();
    }

    /** A builder for a new limit order. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The order {@code init} describes, as upstream's {@code TryFrom<OrderInitialized>}.
     *
     * @throws IllegalArgumentException if a required price is missing or the fields fail the
     *     order checks
     */
    public static LimitOrder fromInit(OrderInitialized init) {
        Price price = required(init.price(), "`price` is required for `LimitOrder` initialization");
        checkQuantity(init.quantity());
        checkDisplayQty(init.displayQty(), init.quantity());
        checkTimeInForce(init.timeInForce(), init.expireTime());
        return new LimitOrder(normalized(init, OrderType.LIMIT, init.postOnly(), price, null, null,
                init.expireTime(), init.displayQty(), init.emulationTrigger(),
                init.triggerInstrumentId()));
    }

    @Override
    void afterApply(OrderEvent event) {
        if (event instanceof OrderUpdated update) {
            Price newPrice = update.price();
            if (newPrice != null) {
                price = newPrice;
                core.removeTag(OrderCore.RECONCILIATION_PRICE_UNKNOWN_TAG);
            }
            core.applyUpdatedQuantity(update.quantity());
        }
        if (event instanceof OrderFilled || event instanceof OrderFillVoided) {
            java.util.List<String> current = tags();
            if (current != null && current.contains(OrderCore.RECONCILIATION_PRICE_UNKNOWN_TAG)) {
                core.clearSlippage();
            } else {
                core.setSlippage(price);
            }
        }
    }

    @Override
    public Price price() {
        return price;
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
        return expireTime;
    }

    @Override
    public boolean isPostOnly() {
        return postOnly;
    }

    @Override
    public @Nullable Quantity displayQty() {
        return displayQty;
    }

    @Override
    public @Nullable InstrumentId triggerInstrumentId() {
        return triggerInstrumentId;
    }

    @Override
    public boolean hasPrice() {
        return true;
    }

    @Override
    public @Nullable Boolean isTriggered() {
        return null;
    }

    /** Upstream's {@code Display}. */
    @Override
    public String toString() {
        return "LimitOrder(" + orderSide() + " " + quantity().toFormattedString() + " "
            + instrumentId() + " " + orderType() + " @ " + price + " " + timeInForce()
            + ", status=" + status()
            + ", client_order_id=" + clientOrderId()
            + ", venue_order_id=" + optionString(venueOrderId())
            + ", position_id=" + optionString(positionId())
            + ", exec_algorithm_id=" + optionString(execAlgorithmId())
            + ", exec_spawn_id=" + optionString(execSpawnId())
            + ", tags=" + RustDebug.optionUstrList(tags())
            + ")";
    }

    /** Builds a {@link LimitOrder}. */
    public static final class Builder extends OrderBase.RestingBuilder<Builder, LimitOrder> {
        private @Nullable Price price;

        public Builder price(Price value) {
            price = value;
            return this;
        }

        private boolean postOnly;

        public Builder postOnly(boolean value) {
            postOnly = value;
            return this;
        }

        private Builder() {}

        @Override
        Builder self() {
            return this;
        }

        @Override
        public LimitOrder build() {
            checkResting();
            return new LimitOrder(init(OrderType.LIMIT, postOnly, required(price, "`price` is required"), null, null,
                    expireTime, displayQty, emulationTrigger, triggerInstrumentId));
        }
    }
}
