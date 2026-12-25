// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/stop_limit.rs @ 3bc9d273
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
 * An order that becomes a limit order when its trigger price is reached, as upstream's
 * {@code StopLimitOrder}.
 */
public final class StopLimitOrder extends OrderBase {

    private Price price;
    private Price triggerPrice;
    private final TriggerType triggerType;

    private final @Nullable Long expireTime;
    private final boolean postOnly;
    private final @Nullable Quantity displayQty;
    private final @Nullable InstrumentId triggerInstrumentId;

    private boolean triggered;
    private @Nullable Long tsTriggered;

    private StopLimitOrder(OrderInitialized init) {
        super(init);
        this.price = java.util.Objects.requireNonNull(init.price());
        this.triggerPrice = java.util.Objects.requireNonNull(init.triggerPrice());
        this.triggerType = java.util.Objects.requireNonNull(init.triggerType());
        this.expireTime = init.expireTime();
        this.postOnly = init.postOnly();
        this.displayQty = init.displayQty();
        this.triggerInstrumentId = init.triggerInstrumentId();
    }

    /** A builder for a new stop-limit order. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The order {@code init} describes, as upstream's {@code TryFrom<OrderInitialized>}.
     *
     * @throws IllegalArgumentException if a required price is missing or the fields fail the
     *     order checks
     */
    public static StopLimitOrder fromInit(OrderInitialized init) {
        Price price = required(init.price(), "`price` is required for `StopLimitOrder` initialization");
        Price triggerPrice = required(init.triggerPrice(),
                "`trigger_price` is required for `StopLimitOrder` initialization");
        TriggerType triggerType = required(init.triggerType(),
                "`trigger_type` is required for `StopLimitOrder` initialization");
        checkQuantity(init.quantity());
        checkDisplayQty(init.displayQty(), init.quantity());
        checkTimeInForce(init.timeInForce(), init.expireTime());
        return new StopLimitOrder(normalized(init, OrderType.STOP_LIMIT, init.postOnly(), price, triggerPrice, triggerType,
                init.expireTime(), init.displayQty(), init.emulationTrigger(),
                init.triggerInstrumentId()));
    }

    @Override
    void afterApply(OrderEvent event) {
        if (event instanceof OrderUpdated update) {
            Price newPrice = update.price();
            if (newPrice != null) {
                price = newPrice;
            }
            Price newTrigger = update.triggerPrice();
            if (newTrigger != null) {
                triggerPrice = newTrigger;
            }
            core.applyUpdatedQuantity(update.quantity());
        }
        if (event instanceof OrderTriggered) {
            triggered = true;
            tsTriggered = event.tsEvent();
        }
        if (event instanceof OrderFilled || event instanceof OrderFillVoided) {
            core.setSlippage(price);
        }
    }

    @Override
    public Price price() {
        return price;
    }

    @Override
    public Price triggerPrice() {
        return triggerPrice;
    }

    @Override
    public TriggerType triggerType() {
        return triggerType;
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
        return triggered;
    }

    /** UNIX timestamp (nanoseconds) when the order triggered, or null. */
    public @Nullable Long tsTriggered() {
        return tsTriggered;
    }

    /** Upstream's {@code Display}. */
    @Override
    public String toString() {
        return "StopLimitOrder(" + orderSide() + " " + quantity().toFormattedString() + " "
            + instrumentId() + " " + orderType() + " @ " + triggerPrice + "-STOP[" + triggerType
            + "] " + price + "-LIMIT " + timeInForce()
            + ", status=" + status()
            + ", client_order_id=" + clientOrderId()
            + ", venue_order_id=" + optionString(venueOrderId())
            + ", position_id=" + optionString(positionId())
            + ", tags=" + (tags() == null ? "None" : String.join(", ", tags()))
            + ")";
    }

    /** Builds a {@link StopLimitOrder}. */
    public static final class Builder extends OrderBase.RestingBuilder<Builder, StopLimitOrder> {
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

        private @Nullable Price triggerPrice;
        private @Nullable TriggerType triggerType;

        public Builder triggerPrice(Price value) {
            triggerPrice = value;
            return this;
        }

        public Builder triggerType(TriggerType value) {
            triggerType = value;
            return this;
        }

        private Builder() {}

        @Override
        Builder self() {
            return this;
        }

        @Override
        public StopLimitOrder build() {
            checkResting();
            return new StopLimitOrder(init(OrderType.STOP_LIMIT, postOnly, required(price, "`price` is required"),
                    required(triggerPrice, "`trigger_price` is required"),
                    required(triggerType, "`trigger_type` is required"),
                    expireTime, displayQty, emulationTrigger, triggerInstrumentId));
        }
    }
}
