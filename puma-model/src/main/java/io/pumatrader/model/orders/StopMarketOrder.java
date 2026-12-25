// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/stop_market.rs @ 3bc9d273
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
 * An order that becomes a market order when its trigger price is reached, as upstream's
 * {@code StopMarketOrder}.
 */
public final class StopMarketOrder extends OrderBase {

    private Price triggerPrice;
    private final TriggerType triggerType;
    private @Nullable Price protectionPrice;

    private final @Nullable Long expireTime;
    private final boolean postOnly;
    private final @Nullable Quantity displayQty;
    private final @Nullable InstrumentId triggerInstrumentId;

    private boolean triggered;
    private @Nullable Long tsTriggered;

    private StopMarketOrder(OrderInitialized init) {
        super(init);
        this.triggerPrice = java.util.Objects.requireNonNull(init.triggerPrice());
        this.triggerType = java.util.Objects.requireNonNull(init.triggerType());
        this.expireTime = init.expireTime();
        this.postOnly = init.postOnly();
        this.displayQty = init.displayQty();
        this.triggerInstrumentId = init.triggerInstrumentId();
    }

    /** A builder for a new stop-market order. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The order {@code init} describes, as upstream's {@code TryFrom<OrderInitialized>}.
     *
     * @throws IllegalArgumentException if a required price is missing or the fields fail the
     *     order checks
     */
    public static StopMarketOrder fromInit(OrderInitialized init) {
        Price triggerPrice = required(init.triggerPrice(),
                "`trigger_price` is required for `StopMarketOrder` initialization");
        TriggerType triggerType = required(init.triggerType(),
                "`trigger_type` is required for `StopMarketOrder` initialization");
        checkQuantity(init.quantity());
        checkDisplayQty(init.displayQty(), init.quantity());
        checkTimeInForce(init.timeInForce(), init.expireTime());
        return new StopMarketOrder(normalized(init, OrderType.STOP_MARKET, false, null, triggerPrice, triggerType,
                init.expireTime(), init.displayQty(), init.emulationTrigger(),
                init.triggerInstrumentId()));
    }

    @Override
    void afterApply(OrderEvent event) {
        if (event instanceof OrderUpdated update) {
            Price newTrigger = update.triggerPrice();
            if (newTrigger != null) {
                triggerPrice = newTrigger;
            }
            Price newProtection = update.protectionPrice();
            if (newProtection != null) {
                protectionPrice = newProtection;
            }
            core.applyUpdatedQuantity(update.quantity());
        }
        if (event instanceof OrderTriggered) {
            triggered = true;
            tsTriggered = event.tsEvent();
        }
        if (event instanceof OrderFilled || event instanceof OrderFillVoided) {
            core.setSlippage(triggerPrice);
        }
    }

    @Override
    public @Nullable Price price() {
        return protectionPrice;
    }

    /** The protection price, or null. */
    public @Nullable Price protectionPrice() {
        return protectionPrice;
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

    /** Whether a protection price is set. */
    @Override
    public boolean hasPrice() {
        return protectionPrice != null;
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
        return "StopMarketOrder(" + orderSide() + " " + quantity().toFormattedString() + " "
            + instrumentId() + " " + orderType() + " " + timeInForce()
            + ", status=" + status()
            + ", client_order_id=" + clientOrderId()
            + ", venue_order_id=" + optionString(venueOrderId())
            + ", position_id=" + optionString(positionId())
            + ", exec_algorithm_id=" + optionString(execAlgorithmId())
            + ", exec_spawn_id=" + optionString(execSpawnId())
            + ", tags=" + RustDebug.optionUstrList(tags())
            + ")";
    }

    /** Builds a {@link StopMarketOrder}. */
    public static final class Builder extends OrderBase.RestingBuilder<Builder, StopMarketOrder> {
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
        public StopMarketOrder build() {
            checkResting();
            return new StopMarketOrder(init(OrderType.STOP_MARKET, false, null, required(triggerPrice, "`trigger_price` is required"),
                    required(triggerType, "`trigger_type` is required"),
                    expireTime, displayQty, emulationTrigger, triggerInstrumentId));
        }
    }
}
