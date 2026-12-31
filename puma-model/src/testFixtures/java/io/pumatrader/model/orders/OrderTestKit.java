// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/stubs.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEmulated;
import io.pumatrader.model.events.order.OrderExpired;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderModifyDenied;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderReleased;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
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
 * Upstream's order test fixtures: {@code OrderTestBuilder}, {@code TestOrderEventStubs},
 * {@code OrderFilledTestBuilder} and {@code TestOrderStubs}, with the event specs' defaults.
 */
public final class OrderTestKit {

    private OrderTestKit() {}

    public static final TraderId TRADER_ID = new TraderId("TRADER-001");
    public static final StrategyId STRATEGY_ID = new StrategyId("S-001");
    public static final InstrumentId AUDUSD_SIM = InstrumentId.parse("AUD/USD.SIM");
    public static final ClientOrderId CLIENT_ORDER_ID = new ClientOrderId("O-19700101-000000-001-001-1");
    public static final VenueOrderId VENUE_ORDER_ID = new VenueOrderId("001");
    public static final AccountId ACCOUNT_ID = new AccountId("SIM-001");
    public static final UUID4 TEST_UUID = UUID4.parse("16578139-a945-4b65-b46c-bc131a15d8e7");

    public static Quantity qty(String value) {
        return Quantity.parse(value);
    }

    public static Price px(String value) {
        return Price.parse(value);
    }

    public static UUID4 uuid(int n) {
        return UUID4.parse(String.format("00000000-0000-4000-8000-%012d", n));
    }

    // --- Orders ------------------------------------------------------------------------------

    public static OrderBuilder order(OrderType kind) {
        return new OrderBuilder(kind);
    }

    public static OrderBuilder market() {
        return order(OrderType.MARKET).quantity(qty("100000"));
    }

    public static OrderBuilder limit() {
        return order(OrderType.LIMIT).quantity(qty("100000")).price(px("1.00000"));
    }

    /** Upstream's {@code OrderTestBuilder}: AUD/USD.SIM, BUY, GTC and test IDs by default. */
    public static final class OrderBuilder {
        OrderType kind;
        TraderId traderId = TRADER_ID;
        StrategyId strategyId = STRATEGY_ID;
        InstrumentId instrumentId = AUDUSD_SIM;
        ClientOrderId clientOrderId = CLIENT_ORDER_ID;
        OrderSide side = OrderSide.BUY;
        @Nullable Quantity quantity;
        @Nullable Price price;
        @Nullable Price triggerPrice;
        TriggerType triggerType = TriggerType.DEFAULT;
        TimeInForce timeInForce = TimeInForce.GTC;
        @Nullable Long expireTime;
        boolean reduceOnly;
        boolean postOnly;
        boolean quoteQuantity;
        @Nullable Quantity displayQty;
        @Nullable TriggerType emulationTrigger;
        @Nullable InstrumentId triggerInstrumentId;
        @Nullable ContingencyType contingencyType;
        @Nullable OrderListId orderListId;
        @Nullable List<ClientOrderId> linkedOrderIds;
        @Nullable ClientOrderId parentOrderId;
        @Nullable ExecAlgorithmId execAlgorithmId;
        @Nullable Map<String, String> execAlgorithmParams;
        @Nullable ClientOrderId execSpawnId;
        @Nullable List<String> tags;
        UUID4 initId = TEST_UUID;
        long tsInit;
        boolean submit;
        boolean reconciliation;

        OrderBuilder(OrderType kind) {
            this.kind = kind;
        }

        public OrderBuilder kind(OrderType value) {
            kind = value;
            return this;
        }

        public OrderBuilder traderId(TraderId value) {
            traderId = value;
            return this;
        }

        public OrderBuilder strategyId(StrategyId value) {
            strategyId = value;
            return this;
        }

        public OrderBuilder instrumentId(InstrumentId value) {
            instrumentId = value;
            return this;
        }

        public OrderBuilder clientOrderId(ClientOrderId value) {
            clientOrderId = value;
            return this;
        }

        public OrderBuilder clientOrderId(String value) {
            return clientOrderId(new ClientOrderId(value));
        }

        public OrderBuilder side(OrderSide value) {
            side = value;
            return this;
        }

        public OrderBuilder quantity(Quantity value) {
            quantity = value;
            return this;
        }

        public OrderBuilder quantity(String value) {
            return quantity(qty(value));
        }

        public OrderBuilder price(Price value) {
            price = value;
            return this;
        }

        public OrderBuilder price(String value) {
            return price(px(value));
        }

        public OrderBuilder triggerPrice(Price value) {
            triggerPrice = value;
            return this;
        }

        public OrderBuilder triggerPrice(String value) {
            return triggerPrice(px(value));
        }

        public OrderBuilder triggerType(TriggerType value) {
            triggerType = value;
            return this;
        }

        public OrderBuilder timeInForce(TimeInForce value) {
            timeInForce = value;
            return this;
        }

        public OrderBuilder expireTime(@Nullable Long value) {
            expireTime = value;
            return this;
        }

        public OrderBuilder reduceOnly(boolean value) {
            reduceOnly = value;
            return this;
        }

        public OrderBuilder postOnly(boolean value) {
            postOnly = value;
            return this;
        }

        public OrderBuilder quoteQuantity(boolean value) {
            quoteQuantity = value;
            return this;
        }

        public OrderBuilder displayQty(@Nullable Quantity value) {
            displayQty = value;
            return this;
        }

        public OrderBuilder emulationTrigger(@Nullable TriggerType value) {
            emulationTrigger = value;
            return this;
        }

        public OrderBuilder triggerInstrumentId(@Nullable InstrumentId value) {
            triggerInstrumentId = value;
            return this;
        }

        public OrderBuilder contingencyType(@Nullable ContingencyType value) {
            contingencyType = value;
            return this;
        }

        public OrderBuilder orderListId(@Nullable OrderListId value) {
            orderListId = value;
            return this;
        }

        public OrderBuilder linkedOrderIds(@Nullable List<ClientOrderId> value) {
            linkedOrderIds = value;
            return this;
        }

        public OrderBuilder parentOrderId(@Nullable ClientOrderId value) {
            parentOrderId = value;
            return this;
        }

        public OrderBuilder execAlgorithmId(@Nullable ExecAlgorithmId value) {
            execAlgorithmId = value;
            return this;
        }

        public OrderBuilder execAlgorithmParams(@Nullable Map<String, String> value) {
            execAlgorithmParams = value;
            return this;
        }

        public OrderBuilder execSpawnId(@Nullable ClientOrderId value) {
            execSpawnId = value;
            return this;
        }

        public OrderBuilder tags(@Nullable List<String> value) {
            tags = value;
            return this;
        }

        public OrderBuilder initId(UUID4 value) {
            initId = value;
            return this;
        }

        public OrderBuilder tsInit(long value) {
            tsInit = value;
            return this;
        }

        /** Marks the order's {@code OrderInitialized} as created by reconciliation. */
        public OrderBuilder reconciliation(boolean value) {
            reconciliation = value;
            return this;
        }

        /** Applies an {@code OrderSubmitted} for account ACCOUNT-001 after building. */
        public OrderBuilder submit(boolean value) {
            submit = value;
            return this;
        }

        public <B extends OrderBase.Builder<B, ?>> B common(B builder) {
            builder.traderId(traderId).strategyId(strategyId).instrumentId(instrumentId)
                    .clientOrderId(clientOrderId).orderSide(side)
                    .quantity(java.util.Objects.requireNonNull(quantity, "quantity not set"))
                    .timeInForce(timeInForce).reduceOnly(reduceOnly).quoteQuantity(quoteQuantity)
                    .contingencyType(contingencyType).orderListId(orderListId)
                    .linkedOrderIds(linkedOrderIds).parentOrderId(parentOrderId)
                    .execAlgorithmId(execAlgorithmId).execAlgorithmParams(execAlgorithmParams)
                    .execSpawnId(execSpawnId).tags(tags).initId(initId).tsInit(tsInit);
            return builder;
        }

        public <B extends OrderBase.RestingBuilder<B, ?>> B resting(B builder) {
            return common(builder).expireTime(expireTime).displayQty(displayQty)
                    .emulationTrigger(emulationTrigger).triggerInstrumentId(triggerInstrumentId);
        }

        public OrderBase build() {
            OrderBase order = switch (kind) {
                case MARKET -> common(MarketOrder.builder()).build();
                case LIMIT -> resting(LimitOrder.builder())
                        .price(java.util.Objects.requireNonNull(price, "price not set"))
                        .postOnly(postOnly).build();
                case STOP_MARKET -> resting(StopMarketOrder.builder())
                        .triggerPrice(java.util.Objects.requireNonNull(triggerPrice,
                                "trigger price not set"))
                        .triggerType(triggerType).build();
                case STOP_LIMIT -> resting(StopLimitOrder.builder())
                        .price(java.util.Objects.requireNonNull(price, "price not set"))
                        .triggerPrice(java.util.Objects.requireNonNull(triggerPrice,
                                "trigger price not set"))
                        .triggerType(triggerType).postOnly(postOnly).build();
                default -> throw new IllegalArgumentException("unsupported in 8a: " + kind);
            };
            if (reconciliation) {
                order = (OrderBase) MutableOrder.fromInit(withReconciliation(order.initEvent()));
            }
            if (submit) {
                order.apply(event(order).account(new AccountId("ACCOUNT-001")).submitted());
            }
            return order;
        }
    }

    /** The order's observable state, which two orders with the same history share. */
    public record State(String status, String quantities, String prices, String commissions,
            String timestamps, String ids, String pending, String flags, int events) {}

    public static State state(OrderBase order) {
        return new State(
                order.status() + " prev=" + order.previousStatus(),
                order.quantity() + " filled=" + order.filledQty() + " leaves=" + order.leavesQty()
                        + " over=" + order.overfillQty() + " voided=" + order.voidedQty(),
                order.price() + " trigger=" + order.triggerPrice() + " avg=" + order.avgPx()
                        + " slip=" + order.slippage(),
                order.commissions().toString(),
                order.tsSubmitted() + " " + order.tsAccepted() + " " + order.tsClosed() + " "
                        + order.tsLast(),
                order.venueOrderId() + " " + order.venueOrderIds() + " " + order.accountId()
                        + " " + order.positionId() + " " + order.tradeIds() + " "
                        + order.lastTradeId(),
                order.core.pendingState() + " limit=" + order.pendingFillQuantityLimit()
                        + " update=" + order.hasPendingUpdateCommand() + " cancel="
                        + order.hasPendingCancelCommand(),
                order.liquiditySide() + " " + order.isQuoteQuantity() + " "
                        + order.emulationTrigger() + " " + order.tags() + " "
                        + order.isTriggered(),
                order.eventCount());
    }

    /** The order rebuilt from its own history. */
    public static OrderBase replay(Order order) {
        return (OrderBase) MutableOrder.fromEvents(order.events());
    }

    /** {@code init} as reconciliation would have created it. */
    public static io.pumatrader.model.events.order.OrderInitialized withReconciliation(
            io.pumatrader.model.events.order.OrderInitialized init) {
        return new io.pumatrader.model.events.order.OrderInitialized(
                init.traderId(), init.strategyId(), init.instrumentId(), init.clientOrderId(),
                init.orderSide(), init.orderType(), init.quantity(), init.timeInForce(),
                init.postOnly(), init.reduceOnly(), init.quoteQuantity(), true, init.eventId(),
                init.tsEvent(), init.tsInit(), init.price(), init.activationPrice(),
                init.triggerPrice(), init.triggerType(), init.limitOffset(),
                init.trailingOffset(), init.trailingOffsetType(), init.expireTime(),
                init.displayQty(), init.emulationTrigger(), init.triggerInstrumentId(),
                init.contingencyType(), init.orderListId(), init.linkedOrderIds(),
                init.parentOrderId(), init.execAlgorithmId(), init.execAlgorithmParams(),
                init.execSpawnId(), init.tags(), init.causationId());
    }

    // --- Events ------------------------------------------------------------------------------

    /** An event builder with the order's IDs and upstream's spec defaults. */
    public static EventBuilder event(Order order) {
        return new EventBuilder(order);
    }

    /** Upstream's {@code TestOrderStubs::make_accepted_order}. */
    public static <T extends MutableOrder> T accepted(T order) {
        order.apply(event(order).account(ACCOUNT_ID).venueOrderId("V-001").accepted());
        return order;
    }

    /** Upstream's {@code TestOrderStubs::make_filled_order}. */
    public static <T extends MutableOrder> T filled(T order, LiquiditySide liquiditySide) {
        accepted(order);
        order.apply(fill(order).liquiditySide(liquiditySide).build());
        return order;
    }

    /** Upstream's {@code OrderFilledTestBuilder}. */
    public static FillBuilder fill(Order order) {
        return new FillBuilder(order);
    }

    public static final class EventBuilder {
        final Order order;
        @Nullable AccountId accountId;
        @Nullable VenueOrderId venueOrderId;
        @Nullable UUID4 causationId;
        @Nullable Quantity quantity;
        @Nullable Price price;
        @Nullable Price triggerPrice;
        @Nullable Price protectionPrice;
        @Nullable String reason;
        UUID4 eventId = TEST_UUID;
        long tsEvent;
        long tsInit;
        boolean reconciliation;
        boolean isQuoteQuantity;
        boolean duePostOnly;
        Price releasedPrice = px("1.00000");

        EventBuilder(Order order) {
            this.order = order;
        }

        public EventBuilder account(AccountId value) {
            accountId = value;
            return this;
        }

        public EventBuilder account(String value) {
            return account(new AccountId(value));
        }

        public EventBuilder venueOrderId(@Nullable VenueOrderId value) {
            venueOrderId = value;
            return this;
        }

        public EventBuilder venueOrderId(String value) {
            return venueOrderId(new VenueOrderId(value));
        }

        public EventBuilder causation(@Nullable UUID4 value) {
            causationId = value;
            return this;
        }

        public EventBuilder quantity(@Nullable Quantity value) {
            quantity = value;
            return this;
        }

        public EventBuilder quantity(String value) {
            return quantity(qty(value));
        }

        public EventBuilder price(@Nullable Price value) {
            price = value;
            return this;
        }

        public EventBuilder price(String value) {
            return price(px(value));
        }

        public EventBuilder triggerPrice(@Nullable Price value) {
            triggerPrice = value;
            return this;
        }

        public EventBuilder triggerPrice(String value) {
            return triggerPrice(px(value));
        }

        public EventBuilder protectionPrice(@Nullable Price value) {
            protectionPrice = value;
            return this;
        }

        public EventBuilder reason(String value) {
            reason = value;
            return this;
        }

        public EventBuilder eventId(UUID4 value) {
            eventId = value;
            return this;
        }

        public EventBuilder ts(long value) {
            tsEvent = value;
            return this;
        }

        public EventBuilder tsInit(long value) {
            tsInit = value;
            return this;
        }

        public EventBuilder reconciliation(boolean value) {
            reconciliation = value;
            return this;
        }

        public EventBuilder isQuoteQuantity(boolean value) {
            isQuoteQuantity = value;
            return this;
        }

        public EventBuilder duePostOnly(boolean value) {
            duePostOnly = value;
            return this;
        }

        public EventBuilder releasedPrice(Price value) {
            releasedPrice = value;
            return this;
        }

        private AccountId accountOrDefault() {
            return accountId != null ? accountId : ACCOUNT_ID;
        }

        private String reasonOrDefault() {
            return reason != null ? reason : "TEST";
        }

        public OrderSubmitted submitted() {
            return new OrderSubmitted(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), accountOrDefault(), eventId, tsEvent, tsInit,
                    causationId);
        }

        public OrderAccepted accepted() {
            return new OrderAccepted(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), venueOrderId != null ? venueOrderId : VENUE_ORDER_ID,
                    accountOrDefault(), eventId, tsEvent, tsInit, reconciliation, causationId);
        }

        public OrderRejected rejected() {
            return new OrderRejected(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), accountOrDefault(), reasonOrDefault(), eventId, tsEvent,
                    tsInit, reconciliation, duePostOnly, causationId);
        }

        public OrderDenied denied() {
            return new OrderDenied(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), reasonOrDefault(), eventId, tsEvent, tsInit,
                    causationId);
        }

        public OrderEmulated emulated() {
            return new OrderEmulated(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), eventId, tsEvent, tsInit, causationId);
        }

        public OrderReleased released() {
            return new OrderReleased(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), releasedPrice, eventId, tsEvent, tsInit, causationId);
        }

        public OrderCanceled canceled() {
            return new OrderCanceled(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), eventId, tsEvent, tsInit, reconciliation, venueOrderId,
                    accountId, reason, causationId);
        }

        public OrderExpired expired() {
            return new OrderExpired(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), eventId, tsEvent, tsInit, reconciliation, venueOrderId,
                    accountId, causationId);
        }

        public OrderTriggered triggered() {
            return new OrderTriggered(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), eventId, tsEvent, tsInit, reconciliation, venueOrderId,
                    accountId, causationId);
        }

        public OrderPendingUpdate pendingUpdate() {
            return new OrderPendingUpdate(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), accountId, eventId, tsEvent,
                    tsInit, reconciliation, venueOrderId, causationId, quantity);
        }

        public OrderPendingCancel pendingCancel() {
            return new OrderPendingCancel(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), accountId, eventId, tsEvent,
                    tsInit, reconciliation, venueOrderId, causationId);
        }

        public OrderModifyRejected modifyRejected() {
            return new OrderModifyRejected(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), reasonOrDefault(), eventId,
                    tsEvent, tsInit, reconciliation, venueOrderId, accountId, causationId);
        }

        public OrderCancelRejected cancelRejected() {
            return new OrderCancelRejected(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), reasonOrDefault(), eventId,
                    tsEvent, tsInit, reconciliation, venueOrderId, accountId, causationId);
        }

        public OrderModifyDenied modifyDenied() {
            return new OrderModifyDenied(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), reasonOrDefault(), eventId,
                    tsEvent, tsInit, venueOrderId, accountId, causationId);
        }

        public OrderCancelDenied cancelDenied() {
            return new OrderCancelDenied(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), reasonOrDefault(), eventId,
                    tsEvent, tsInit, venueOrderId, accountId, causationId);
        }

        /** An {@code OrderUpdated}; the quantity defaults to the spec's 100,000. */
        public OrderUpdated updated() {
            return new OrderUpdated(order.traderId(), order.strategyId(), order.instrumentId(),
                    order.clientOrderId(), venueOrderId, accountId,
                    quantity != null ? quantity : qty("100000"), price, triggerPrice,
                    protectionPrice, isQuoteQuantity, eventId, tsEvent, tsInit, reconciliation,
                    causationId);
        }
    }

    /**
     * Upstream's {@code OrderFilledTestBuilder}: the trade ID is the client order ID with O
     * replaced by E, the quantity the order's, the price 1.0, MAKER, and 2 USD commission.
     */
    public static final class FillBuilder {
        final Order order;
        @Nullable TradeId tradeId;
        @Nullable PositionId positionId;
        boolean withoutPositionId;
        @Nullable Price lastPx;
        @Nullable Quantity lastQty;
        LiquiditySide liquiditySide = LiquiditySide.MAKER;
        @Nullable Money commission;
        boolean withoutCommission;
        long tsEvent;
        @Nullable AccountId accountId;
        @Nullable VenueOrderId venueOrderId;
        Currency currency = Currency.USD;
        boolean reconciliation;
        @Nullable UUID4 causationId;
        @Nullable InstrumentId instrumentId;
        @Nullable OrderSide side;
        UUID4 eventId = TEST_UUID;

        FillBuilder(Order order) {
            this.order = order;
        }

        public FillBuilder tradeId(String value) {
            tradeId = new TradeId(value);
            return this;
        }

        public FillBuilder positionId(String value) {
            positionId = new PositionId(value);
            withoutPositionId = false;
            return this;
        }

        public FillBuilder withoutPositionId() {
            withoutPositionId = true;
            return this;
        }

        public FillBuilder lastPx(Price value) {
            lastPx = value;
            return this;
        }

        public FillBuilder lastPx(String value) {
            return lastPx(px(value));
        }

        public FillBuilder lastQty(Quantity value) {
            lastQty = value;
            return this;
        }

        public FillBuilder lastQty(String value) {
            return lastQty(qty(value));
        }

        public FillBuilder liquiditySide(LiquiditySide value) {
            liquiditySide = value;
            return this;
        }

        public FillBuilder commission(Money value) {
            commission = value;
            withoutCommission = false;
            return this;
        }

        public FillBuilder commission(String value) {
            return commission(Money.parse(value));
        }

        public FillBuilder withoutCommission() {
            withoutCommission = true;
            return this;
        }

        public FillBuilder ts(long value) {
            tsEvent = value;
            return this;
        }

        public FillBuilder account(String value) {
            accountId = new AccountId(value);
            return this;
        }

        public FillBuilder venueOrderId(String value) {
            venueOrderId = new VenueOrderId(value);
            return this;
        }

        public FillBuilder currency(Currency value) {
            currency = value;
            return this;
        }

        public FillBuilder reconciliation(boolean value) {
            reconciliation = value;
            return this;
        }

        public FillBuilder causation(@Nullable UUID4 value) {
            causationId = value;
            return this;
        }

        public FillBuilder instrumentId(InstrumentId value) {
            instrumentId = value;
            return this;
        }

        public FillBuilder eventId(UUID4 value) {
            eventId = value;
            return this;
        }

        public FillBuilder side(OrderSide value) {
            side = value;
            return this;
        }

        public OrderFilled build() {
            VenueOrderId venue = venueOrderId != null ? venueOrderId
                    : order.venueOrderId() != null ? order.venueOrderId() : VENUE_ORDER_ID;
            AccountId account = accountId != null ? accountId
                    : order.accountId() != null ? order.accountId() : ACCOUNT_ID;
            TradeId trade = tradeId != null ? tradeId
                    : new TradeId(order.clientOrderId().value().replace('O', 'E'));
            PositionId position = withoutPositionId ? null
                    : positionId != null ? positionId
                    : order.positionId() != null ? order.positionId() : new PositionId("1");
            Money fee = withoutCommission ? null
                    : commission != null ? commission : Money.parse("2 USD");
            return new OrderFilled(order.traderId(), order.strategyId(),
                    instrumentId != null ? instrumentId : order.instrumentId(),
                    order.clientOrderId(), venue, account, trade,
                    side != null ? side : order.orderSide(), order.orderType(),
                    lastQty != null ? lastQty : order.quantity(),
                    lastPx != null ? lastPx : px("1.0"), currency, liquiditySide, eventId,
                    tsEvent, 0, reconciliation, position, fee, null, causationId);
        }
    }

    /** A fill void with upstream's {@code OrderFillVoidedSpec} defaults, for {@code order}. */
    public static VoidBuilder specVoid(Order order) {
        return new VoidBuilder(order.traderId(), order.strategyId(), order.instrumentId(),
                order.clientOrderId());
    }

    /**
     * A void that matches {@code fill} in every identity field, reopened, as upstream's
     * {@code matching_fill_void}.
     */
    public static VoidBuilder matchingVoid(OrderFilled fill, String voidedQty) {
        VoidBuilder builder = new VoidBuilder(fill.traderId(), fill.strategyId(),
                fill.instrumentId(), fill.clientOrderId());
        builder.venueOrderId = fill.venueOrderId();
        builder.accountId = fill.accountId();
        builder.tradeId = fill.tradeId();
        builder.voidedQty = qty(voidedQty);
        builder.side = fill.orderSide();
        builder.orderType = fill.orderType();
        builder.lastPx = fill.lastPx();
        builder.currency = fill.currency();
        builder.liquiditySide = fill.liquiditySide();
        builder.positionId = fill.positionId();
        builder.reopened = true;
        return builder;
    }

    public static final class VoidBuilder {
        TraderId traderId;
        StrategyId strategyId;
        InstrumentId instrumentId;
        ClientOrderId clientOrderId;
        VenueOrderId venueOrderId = VENUE_ORDER_ID;
        AccountId accountId = ACCOUNT_ID;
        TradeId tradeId = new TradeId("1");
        Quantity voidedQty = qty("100000");
        @Nullable Money commission;
        OrderSide side = OrderSide.BUY;
        OrderType orderType = OrderType.MARKET;
        Price lastPx = px("1.00000");
        Currency currency = Currency.USD;
        LiquiditySide liquiditySide = LiquiditySide.TAKER;
        @Nullable PositionId positionId;
        long tsEvent;
        boolean reconciliation;
        boolean reopened;

        VoidBuilder(TraderId traderId, StrategyId strategyId, InstrumentId instrumentId,
                ClientOrderId clientOrderId) {
            this.traderId = traderId;
            this.strategyId = strategyId;
            this.instrumentId = instrumentId;
            this.clientOrderId = clientOrderId;
        }

        public VoidBuilder tradeId(String value) {
            tradeId = new TradeId(value);
            return this;
        }

        public VoidBuilder voidedQty(String value) {
            voidedQty = qty(value);
            return this;
        }

        public VoidBuilder voidedQty(Quantity value) {
            voidedQty = value;
            return this;
        }

        public VoidBuilder commission(@Nullable String value) {
            commission = value == null ? null : Money.parse(value);
            return this;
        }

        public VoidBuilder commission(@Nullable Money value) {
            commission = value;
            return this;
        }

        public VoidBuilder lastPx(String value) {
            lastPx = px(value);
            return this;
        }

        public VoidBuilder side(OrderSide value) {
            side = value;
            return this;
        }

        public VoidBuilder orderType(OrderType value) {
            orderType = value;
            return this;
        }

        public VoidBuilder instrumentId(InstrumentId value) {
            instrumentId = value;
            return this;
        }

        public VoidBuilder venueOrderId(VenueOrderId value) {
            venueOrderId = value;
            return this;
        }

        public VoidBuilder accountId(AccountId value) {
            accountId = value;
            return this;
        }

        public VoidBuilder currency(Currency value) {
            currency = value;
            return this;
        }

        public VoidBuilder liquiditySide(LiquiditySide value) {
            liquiditySide = value;
            return this;
        }

        public VoidBuilder positionId(@Nullable PositionId value) {
            positionId = value;
            return this;
        }

        public VoidBuilder ts(long value) {
            tsEvent = value;
            return this;
        }

        public VoidBuilder reconciliation(boolean value) {
            reconciliation = value;
            return this;
        }

        public VoidBuilder reopened(boolean value) {
            reopened = value;
            return this;
        }

        public OrderFillVoided build() {
            return new OrderFillVoided(traderId, strategyId, instrumentId, clientOrderId,
                    venueOrderId, accountId, "CORRECTION-001", tradeId, voidedQty, commission,
                    side, orderType, lastPx, currency, liquiditySide, positionId, null, null,
                    TEST_UUID, tsEvent, 0, reconciliation, reopened, null);
        }
    }
}
