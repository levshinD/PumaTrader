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

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The state and behaviour the four order types share: an {@link OrderCore} behind upstream's
 * {@code Order} accessors. Each type adds its own prices and how an update changes them.
 */
abstract sealed class OrderBase implements MutableOrder
        permits MarketOrder, LimitOrder, StopMarketOrder, StopLimitOrder {

    final OrderCore core;

    OrderBase(OrderInitialized init) {
        this.core = new OrderCore(init);
    }

    @Override
    public final void apply(OrderEvent event) {
        core.apply(event);
        afterApply(event);
    }

    /** The type's own handling once the core has applied {@code event}. */
    abstract void afterApply(OrderEvent event);

    // --- Construction checks, from each type's new_checked -----------------------------------

    static void checkQuantity(Quantity quantity) {
        Quantity.checkPositive(quantity, "quantity");
    }

    static void checkDisplayQty(@Nullable Quantity displayQty, Quantity quantity) {
        Check.predicateFalse(displayQty != null && displayQty.compareTo(quantity) > 0,
                "`display_qty` may not exceed `quantity`");
    }

    static void checkTimeInForce(TimeInForce timeInForce, @Nullable Long expireTime) {
        Check.predicateFalse(
                timeInForce == TimeInForce.GTD && (expireTime == null || expireTime == 0),
                "`expire_time` is required for `GTD` order");
    }

    static <T> T required(@Nullable T value, String message) {
        Check.predicateTrue(value != null, message);
        return java.util.Objects.requireNonNull(value);
    }

    /**
     * {@code init} with only the fields the order type keeps, as upstream's {@code TryFrom}
     * rebuilds it through the type's constructor: the order type is the type's own, and the
     * fields the type has no use for are cleared.
     */
    static OrderInitialized normalized(OrderInitialized init, OrderType type, boolean postOnly,
            @Nullable Price price, @Nullable Price triggerPrice, @Nullable TriggerType triggerType,
            @Nullable Long expireTime, @Nullable Quantity displayQty,
            @Nullable TriggerType emulationTrigger, @Nullable InstrumentId triggerInstrumentId) {
        return new OrderInitialized(init.traderId(), init.strategyId(), init.instrumentId(),
                init.clientOrderId(), init.orderSide(), type, init.quantity(), init.timeInForce(),
                postOnly, init.reduceOnly(), init.quoteQuantity(), init.reconciliation(),
                init.eventId(), init.tsEvent(), init.tsInit(), price, null, triggerPrice,
                triggerType, null, null, null, expireTime, displayQty, emulationTrigger,
                triggerInstrumentId, init.contingencyType(), init.orderListId(),
                init.linkedOrderIds(), init.parentOrderId(), init.execAlgorithmId(),
                init.execAlgorithmParams(), init.execSpawnId(), init.tags(), init.causationId());
    }

    // --- Accessors ---------------------------------------------------------------------------

    @Override
    public OrderStatus status() {
        return core.status();
    }

    @Override
    public @Nullable OrderStatus previousStatus() {
        return core.previousStatus();
    }

    @Override
    public TraderId traderId() {
        return core.traderId();
    }

    @Override
    public StrategyId strategyId() {
        return core.strategyId();
    }

    @Override
    public InstrumentId instrumentId() {
        return core.instrumentId();
    }

    @Override
    public ClientOrderId clientOrderId() {
        return core.clientOrderId();
    }

    @Override
    public @Nullable VenueOrderId venueOrderId() {
        return core.venueOrderId();
    }

    @Override
    public @Nullable PositionId positionId() {
        return core.positionId();
    }

    @Override
    public @Nullable AccountId accountId() {
        return core.accountId();
    }

    @Override
    public @Nullable TradeId lastTradeId() {
        return core.lastTradeId();
    }

    @Override
    public OrderSide orderSide() {
        return core.side();
    }

    @Override
    public OrderType orderType() {
        return core.orderType();
    }

    @Override
    public Quantity quantity() {
        return core.quantity();
    }

    @Override
    public TimeInForce timeInForce() {
        return core.timeInForce();
    }

    @Override
    public @Nullable LiquiditySide liquiditySide() {
        return core.liquiditySide();
    }

    @Override
    public boolean isReduceOnly() {
        return core.isReduceOnly();
    }

    @Override
    public boolean isQuoteQuantity() {
        return core.isQuoteQuantity();
    }

    @Override
    public @Nullable TriggerType emulationTrigger() {
        return core.emulationTrigger();
    }

    @Override
    public @Nullable ContingencyType contingencyType() {
        return core.contingencyType();
    }

    @Override
    public final void setOrderListId(OrderListId id) {
        core.setOrderListId(java.util.Objects.requireNonNull(id, "id"));
    }

    @Override
    public @Nullable OrderListId orderListId() {
        return core.orderListId();
    }

    @Override
    public @Nullable List<ClientOrderId> linkedOrderIds() {
        return core.linkedOrderIds();
    }

    @Override
    public @Nullable ClientOrderId parentOrderId() {
        return core.parentOrderId();
    }

    @Override
    public @Nullable ExecAlgorithmId execAlgorithmId() {
        return core.execAlgorithmId();
    }

    @Override
    public @Nullable Map<String, String> execAlgorithmParams() {
        return core.execAlgorithmParams();
    }

    @Override
    public @Nullable ClientOrderId execSpawnId() {
        return core.execSpawnId();
    }

    @Override
    public @Nullable List<String> tags() {
        return core.tags();
    }

    @Override
    public Quantity filledQty() {
        return core.filledQty();
    }

    @Override
    public Quantity voidedQty() {
        return core.voidedQty();
    }

    @Override
    public Quantity nonReopenedVoidedQty() {
        return core.nonReopenedVoidedQty();
    }

    @Override
    public Quantity leavesQty() {
        return core.leavesQty();
    }

    @Override
    public Quantity overfillQty() {
        return core.overfillQty();
    }

    @Override
    public @Nullable Decimal avgPx() {
        return core.avgPx();
    }

    @Override
    public FillTotalsThrough fillTotalsThrough(long ts) {
        return core.fillTotalsThrough(ts);
    }

    @Override
    public @Nullable Decimal slippage() {
        return core.slippage();
    }

    @Override
    public UUID4 initId() {
        return core.initId();
    }

    @Override
    public long tsInit() {
        return core.tsInit();
    }

    @Override
    public @Nullable Long tsSubmitted() {
        return core.tsSubmitted();
    }

    @Override
    public @Nullable Long tsAccepted() {
        return core.tsAccepted();
    }

    @Override
    public @Nullable Long tsClosed() {
        return core.tsClosed();
    }

    @Override
    public long tsLast() {
        return core.tsLast();
    }

    @Override
    public Map<Currency, Money> commissions() {
        return core.commissions();
    }

    @Override
    public List<OrderEvent> events() {
        return core.events();
    }

    @Override
    public OrderInitialized toInitEvent() {
        return new OrderInitialized(traderId(), strategyId(), instrumentId(), clientOrderId(),
                orderSide(), orderType(), quantity(), timeInForce(), isPostOnly(),
                isReduceOnly(), isQuoteQuantity(), false, initId(), tsInit(), tsInit(), price(),
                null, triggerPrice(), triggerType(), null, null, null, expireTime(), displayQty(),
                emulationTrigger(), triggerInstrumentId(), contingencyType(), orderListId(),
                linkedOrderIds(), parentOrderId(), execAlgorithmId(), execAlgorithmParams(),
                execSpawnId(), tags(), null);
    }

    @Override
    public List<VenueOrderId> venueOrderIds() {
        return core.venueOrderIds();
    }

    @Override
    public List<TradeId> tradeIds() {
        return core.tradeIds();
    }

    @Override
    public boolean hasPendingUpdateCommand() {
        return core.hasPendingUpdateCommand();
    }

    @Override
    public boolean hasPendingCancelCommand() {
        return core.hasPendingCancelCommand();
    }

    @Override
    public void setPositionId(@Nullable PositionId positionId) {
        core.setPositionId(positionId);
    }

    @Override
    public void setQuantity(Quantity quantity) {
        core.setQuantity(quantity);
    }

    @Override
    public void setLeavesQty(Quantity leavesQty) {
        core.setLeavesQty(leavesQty);
    }

    @Override
    public void setEmulationTrigger(@Nullable TriggerType emulationTrigger) {
        core.setEmulationTrigger(emulationTrigger);
    }

    @Override
    public void setIsQuoteQuantity(boolean isQuoteQuantity) {
        core.setQuoteQuantity(isQuoteQuantity);
    }

    @Override
    public void setLiquiditySide(LiquiditySide liquiditySide) {
        core.setLiquiditySide(liquiditySide);
    }

    /**
     * The liquidity side the simulated matching engine set, or else the last fill's. A fill
     * clears the matching engine's value.
     */
    public @Nullable LiquiditySide matchingLiquiditySide() {
        return core.matchingLiquiditySide();
    }

    /** Sets the in-memory liquidity side for simulated matching. */
    public void setMatchingLiquiditySide(LiquiditySide liquiditySide) {
        core.setMatchingLiquiditySide(liquiditySide);
    }

    @Override
    public boolean wouldReduceOnly(PositionSide side, Quantity positionQty) {
        return core.wouldReduceOnly(side, positionQty);
    }

    @Override
    public Quantity pendingFillQuantityLimit() {
        return core.pendingFillQuantityLimit();
    }

    @Override
    public boolean isFillReportOrder() {
        return core.isFillReportOrder();
    }

    /** The causation IDs of the pending modifies an uncorrelated update would resolve. */
    public List<@Nullable UUID4> resolvedPendingUpdateCommandIds(Quantity updateQty) {
        return core.resolvedPendingUpdateCommandIds(updateQty);
    }

    /** The causation ID of the oldest pending modify, or null. */
    public @Nullable UUID4 oldestPendingUpdateCommandId() {
        return core.oldestPendingUpdateCommandId();
    }

    /** The causation IDs of the commands in flight, of {@code kind} if it is not null. */
    public List<UUID4> pendingCommandIds(@Nullable OrderStatus kind) {
        return core.pendingCommandIds(kind);
    }

    /** Whether timed-out or superseded upsizes still wait for the venue's answer. */
    public boolean hasPendingQuantityUpsizes() {
        return core.hasPendingQuantityUpsizes();
    }

    // Upstream's OrderAny PartialEq: orders are equal when their client order IDs are, whatever
    // their types.
    @Override
    public final boolean equals(@Nullable Object other) {
        return other instanceof OrderBase order && order.clientOrderId().equals(clientOrderId());
    }

    @Override
    public final int hashCode() {
        return clientOrderId().hashCode();
    }

    String optionString(@Nullable Object value) {
        return value == null ? "None" : value.toString();
    }

    /**
     * The fields every order builder has. Optional setters accept null; {@code build()} checks
     * the required ones and the type's rules.
     */
    abstract static class Builder<B extends Builder<B, T>, T extends Order> {
        @Nullable TraderId traderId;
        @Nullable StrategyId strategyId;
        @Nullable InstrumentId instrumentId;
        @Nullable ClientOrderId clientOrderId;
        @Nullable OrderSide orderSide;
        @Nullable Quantity quantity;
        @Nullable TimeInForce timeInForce;
        boolean reduceOnly;
        boolean quoteQuantity;
        @Nullable ContingencyType contingencyType;
        @Nullable OrderListId orderListId;
        @Nullable List<ClientOrderId> linkedOrderIds;
        @Nullable ClientOrderId parentOrderId;
        @Nullable ExecAlgorithmId execAlgorithmId;
        @Nullable Map<String, String> execAlgorithmParams;
        @Nullable ClientOrderId execSpawnId;
        @Nullable List<String> tags;
        @Nullable UUID4 initId;
        @Nullable Long tsInit;

        abstract B self();

        /** Checks the fields and builds the order. */
        public abstract T build();

        public B traderId(TraderId value) {
            traderId = value;
            return self();
        }

        public B strategyId(StrategyId value) {
            strategyId = value;
            return self();
        }

        public B instrumentId(InstrumentId value) {
            instrumentId = value;
            return self();
        }

        public B clientOrderId(ClientOrderId value) {
            clientOrderId = value;
            return self();
        }

        public B orderSide(OrderSide value) {
            orderSide = value;
            return self();
        }

        public B quantity(Quantity value) {
            quantity = value;
            return self();
        }

        public B timeInForce(TimeInForce value) {
            timeInForce = value;
            return self();
        }

        public B reduceOnly(boolean value) {
            reduceOnly = value;
            return self();
        }

        public B quoteQuantity(boolean value) {
            quoteQuantity = value;
            return self();
        }

        public B contingencyType(@Nullable ContingencyType value) {
            contingencyType = value;
            return self();
        }

        public B orderListId(@Nullable OrderListId value) {
            orderListId = value;
            return self();
        }

        public B linkedOrderIds(@Nullable List<ClientOrderId> value) {
            linkedOrderIds = value;
            return self();
        }

        public B parentOrderId(@Nullable ClientOrderId value) {
            parentOrderId = value;
            return self();
        }

        public B execAlgorithmId(@Nullable ExecAlgorithmId value) {
            execAlgorithmId = value;
            return self();
        }

        public B execAlgorithmParams(@Nullable Map<String, String> value) {
            execAlgorithmParams = value;
            return self();
        }

        public B execSpawnId(@Nullable ClientOrderId value) {
            execSpawnId = value;
            return self();
        }

        public B tags(@Nullable List<String> value) {
            tags = value;
            return self();
        }

        /** The ID for the order's {@link OrderInitialized} event. */
        public B initId(UUID4 value) {
            initId = value;
            return self();
        }

        /** UNIX timestamp (nanoseconds) of the order's creation. */
        public B tsInit(long value) {
            tsInit = value;
            return self();
        }

        Quantity requiredQuantity() {
            return required(quantity, "`quantity` is required");
        }

        TimeInForce requiredTimeInForce() {
            return required(timeInForce, "`time_in_force` is required");
        }

        /** The order's {@link OrderInitialized}, with {@code tsEvent} equal to {@code tsInit}. */
        OrderInitialized init(OrderType type, boolean postOnly, @Nullable Price price,
                @Nullable Price triggerPrice, @Nullable TriggerType triggerType,
                @Nullable Long expireTime, @Nullable Quantity displayQty,
                @Nullable TriggerType emulationTrigger,
                @Nullable InstrumentId triggerInstrumentId) {
            long ts = required(tsInit, "`ts_init` is required");
            return new OrderInitialized(required(traderId, "`trader_id` is required"),
                    required(strategyId, "`strategy_id` is required"),
                    required(instrumentId, "`instrument_id` is required"),
                    required(clientOrderId, "`client_order_id` is required"),
                    required(orderSide, "`order_side` is required"), type, requiredQuantity(),
                    requiredTimeInForce(), postOnly, reduceOnly, quoteQuantity, false,
                    required(initId, "`init_id` is required"), ts, ts, price, null, triggerPrice,
                    triggerType, null, null, null, expireTime, displayQty, emulationTrigger,
                    triggerInstrumentId, contingencyType, orderListId, linkedOrderIds,
                    parentOrderId, execAlgorithmId, execAlgorithmParams, execSpawnId, tags, null);
        }
    }

    /** The fields every order type but market orders adds. */
    abstract static class RestingBuilder<B extends RestingBuilder<B, T>, T extends Order>
            extends Builder<B, T> {
        @Nullable Long expireTime;
        @Nullable Quantity displayQty;
        @Nullable TriggerType emulationTrigger;
        @Nullable InstrumentId triggerInstrumentId;

        /** UNIX timestamp (nanoseconds) when the order expires; required for GTD. */
        public B expireTime(@Nullable Long value) {
            expireTime = value;
            return self();
        }

        public B displayQty(@Nullable Quantity value) {
            displayQty = value;
            return self();
        }

        public B emulationTrigger(@Nullable TriggerType value) {
            emulationTrigger = value;
            return self();
        }

        public B triggerInstrumentId(@Nullable InstrumentId value) {
            triggerInstrumentId = value;
            return self();
        }

        /** Runs the checks every resting order type shares, from upstream's new_checked. */
        void checkResting() {
            Quantity qty = requiredQuantity();
            checkQuantity(qty);
            checkDisplayQty(displayQty, qty);
            checkTimeInForce(requiredTimeInForce(), expireTime);
        }
    }
}
