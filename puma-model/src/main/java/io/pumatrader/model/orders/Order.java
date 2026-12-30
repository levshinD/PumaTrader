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
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * An order: {@link MarketOrder}, {@link LimitOrder}, {@link StopMarketOrder} or
 * {@link StopLimitOrder}, as upstream's {@code Order} trait and {@code OrderAny}.
 *
 * <p>An order changes only through {@link #apply}. Orders are mutable and owned by the engine
 * thread; never share one across threads (CLAUDE.md). Optional values are null when absent.
 */
public sealed interface Order permits OrderBase {

    /** Order types that have stop or trigger prices. */
    Set<OrderType> STOP_ORDER_TYPES = Set.copyOf(EnumSet.of(OrderType.STOP_MARKET,
            OrderType.STOP_LIMIT, OrderType.MARKET_IF_TOUCHED, OrderType.LIMIT_IF_TOUCHED));

    /** Order types that have limit prices. */
    Set<OrderType> LIMIT_ORDER_TYPES = Set.copyOf(EnumSet.of(OrderType.LIMIT,
            OrderType.STOP_LIMIT, OrderType.LIMIT_IF_TOUCHED, OrderType.TRAILING_STOP_LIMIT));

    /**
     * Order types that can reach {@code TRIGGERED}. Market-style stops execute on trigger and
     * have no triggered state.
     */
    Set<OrderType> TRIGGERABLE_ORDER_TYPES = Set.copyOf(EnumSet.of(OrderType.STOP_LIMIT,
            OrderType.TRAILING_STOP_LIMIT, OrderType.LIMIT_IF_TOUCHED));

    /** Statuses of orders still local to the system, before they reach a venue. */
    Set<OrderStatus> LOCAL_ACTIVE_ORDER_STATUSES = Set.copyOf(EnumSet.of(
            OrderStatus.INITIALIZED, OrderStatus.EMULATED, OrderStatus.RELEASED));

    /**
     * Applies {@code event} to the order.
     *
     * @throws OrderException if the order cannot apply it; the order is then unchanged
     */
    void apply(OrderEvent event);

    OrderStatus status();

    /** The status before the latest change, or null. */
    @Nullable OrderStatus previousStatus();

    TraderId traderId();

    StrategyId strategyId();

    InstrumentId instrumentId();

    default Symbol symbol() {
        return instrumentId().symbol();
    }

    default Venue venue() {
        return instrumentId().venue();
    }

    ClientOrderId clientOrderId();

    @Nullable VenueOrderId venueOrderId();

    @Nullable PositionId positionId();

    @Nullable AccountId accountId();

    @Nullable TradeId lastTradeId();

    OrderSide orderSide();

    OrderType orderType();

    Quantity quantity();

    TimeInForce timeInForce();

    /** UNIX timestamp (nanoseconds) when the order expires, or null. */
    @Nullable Long expireTime();

    /** The limit price, or for market and stop-market orders the protection price, or null. */
    @Nullable Price price();

    @Nullable Price triggerPrice();

    @Nullable TriggerType triggerType();

    @Nullable LiquiditySide liquiditySide();

    boolean isPostOnly();

    boolean isReduceOnly();

    boolean isQuoteQuantity();

    @Nullable Quantity displayQty();

    @Nullable TriggerType emulationTrigger();

    @Nullable InstrumentId triggerInstrumentId();

    @Nullable ContingencyType contingencyType();

    @Nullable OrderListId orderListId();

    /**
     * Puts the order in a list, and rewrites the list ID in its first event
     * ({@code set_order_list_id}). For the order factory: it changes the order itself, so nothing
     * else should call it.
     */
    void setOrderListId(OrderListId id);

    @Nullable List<ClientOrderId> linkedOrderIds();

    @Nullable ClientOrderId parentOrderId();

    @Nullable ExecAlgorithmId execAlgorithmId();

    @Nullable Map<String, String> execAlgorithmParams();

    @Nullable ClientOrderId execSpawnId();

    @Nullable List<String> tags();

    Quantity filledQty();

    /** The quantity removed by fill voids. */
    Quantity voidedQty();

    /**
     * The voided quantity that does not become working again: voids not marked reopened, which
     * {@code leavesQty} excludes.
     */
    Quantity nonReopenedVoidedQty();

    Quantity leavesQty();

    Quantity overfillQty();

    /** The quantity by which a fill of {@code fillQty} would pass the order quantity. */
    default Quantity calculateOverfill(Quantity fillQty) {
        Quantity potentialFilled = filledQty().add(fillQty);
        return potentialFilled.compareTo(quantity()) > 0
                ? potentialFilled.subtract(quantity())
                : Quantity.zero(fillQty.precision());
    }

    /** The average fill price, or null before the first fill. */
    @Nullable Decimal avgPx();

    /** The filled quantity and average price of the fills up to a time. */
    record FillTotalsThrough(Quantity filledQty, @Nullable Decimal avgPx) { }

    /**
     * The filled quantity and average price counting only fills with {@code tsEvent <= ts}, net
     * of the voids applied so far, as upstream's {@code OrderAny::fill_totals_through}. With no
     * later fill this is the order's own {@code filledQty} and {@code avgPx}.
     */
    FillTotalsThrough fillTotalsThrough(long ts);

    @Nullable Decimal slippage();

    /** The ID of the order's {@link OrderInitialized} event. */
    UUID4 initId();

    long tsInit();

    @Nullable Long tsSubmitted();

    @Nullable Long tsAccepted();

    @Nullable Long tsClosed();

    long tsLast();

    /** The commissions per currency, in the order each currency first appeared. */
    Map<Currency, Money> commissions();

    /** The commission in {@code currency}, or null. */
    default @Nullable Money commission(Currency currency) {
        return commissions().get(currency);
    }

    /** The applied events, oldest first; the first is always the {@link OrderInitialized}. */
    List<OrderEvent> events();

    default OrderEvent lastEvent() {
        return events().getLast();
    }

    default int eventCount() {
        return events().size();
    }

    /** The order's original {@link OrderInitialized} event. */
    default OrderInitialized initEvent() {
        return (OrderInitialized) events().getFirst();
    }

    /**
     * An {@link OrderInitialized} from the order's current fields, as upstream's
     * {@code From<&Order> for OrderInitialized}.
     */
    OrderInitialized toInitEvent();

    List<VenueOrderId> venueOrderIds();

    List<TradeId> tradeIds();

    boolean hasPrice();

    /** Whether the latest fill with this trade ID and side has the same quantity and price. */
    default boolean isDuplicateFill(OrderFilled fill) {
        OrderFilled latest = null;
        for (OrderEvent event : events()) {
            if (event instanceof OrderFilled existing
                    && existing.tradeId().equals(fill.tradeId())
                    && existing.orderSide() == fill.orderSide()) {
                latest = existing;
            }
        }
        return latest != null
                && latest.lastQty().equals(fill.lastQty())
                && latest.lastPx().equals(fill.lastPx());
    }

    default boolean isBuy() {
        return orderSide() == OrderSide.BUY;
    }

    default boolean isSell() {
        return orderSide() == OrderSide.SELL;
    }

    default boolean isPassive() {
        return orderType() != OrderType.MARKET;
    }

    default boolean isAggressive() {
        return orderType() == OrderType.MARKET;
    }

    default boolean isEmulated() {
        return status() == OrderStatus.EMULATED;
    }

    default boolean isActiveLocal() {
        return LOCAL_ACTIVE_ORDER_STATUSES.contains(status());
    }

    default boolean isPrimary() {
        ClientOrderId spawnId = execSpawnId();
        return execAlgorithmId() != null && spawnId != null && clientOrderId().equals(spawnId);
    }

    default boolean isSpawned() {
        ClientOrderId spawnId = execSpawnId();
        return execAlgorithmId() != null && spawnId != null && !clientOrderId().equals(spawnId);
    }

    default boolean isContingency() {
        return contingencyType() != null;
    }

    default boolean isParentOrder() {
        return contingencyType() == ContingencyType.OTO;
    }

    default boolean isChildOrder() {
        return parentOrderId() != null;
    }

    /** Whether the order is working at the venue; emulated orders are not open. */
    default boolean isOpen() {
        return emulationTrigger() == null && status().isOpen();
    }

    default boolean isCanceled() {
        return status() == OrderStatus.CANCELED;
    }

    default boolean isClosed() {
        return status().isClosed();
    }

    /** Whether the venue has not yet answered a command; emulated orders are not in flight. */
    default boolean isInflight() {
        return emulationTrigger() == null && status().isInflight();
    }

    default boolean isPendingUpdate() {
        return status() == OrderStatus.PENDING_UPDATE;
    }

    default boolean isPendingCancel() {
        return status() == OrderStatus.PENDING_CANCEL;
    }

    /** Whether recorded modify commands still wait for an answer. */
    boolean hasPendingUpdateCommand();

    /** Whether recorded cancel commands still wait for an answer. */
    boolean hasPendingCancelCommand();

    /**
     * Whether a stop order has triggered, or null for orders without a trigger. Market-style
     * stops can execute on trigger while this is false.
     */
    @Nullable Boolean isTriggered();

    void setPositionId(@Nullable PositionId positionId);

    void setQuantity(Quantity quantity);

    void setLeavesQty(Quantity leavesQty);

    void setEmulationTrigger(@Nullable TriggerType emulationTrigger);

    void setIsQuoteQuantity(boolean isQuoteQuantity);

    void setLiquiditySide(LiquiditySide liquiditySide);

    /** Whether the order would only reduce a position of {@code side} and {@code positionQty}. */
    boolean wouldReduceOnly(PositionSide side, Quantity positionQty);

    /** The quantity, negative for a sell. */
    default Decimal signedDecimalQty() {
        Decimal qty = quantity().asDecimal();
        return orderSide() == OrderSide.BUY ? qty : qty.negate();
    }

    /** The largest fill quantity the confirmed quantity and pending modify requests allow. */
    Quantity pendingFillQuantityLimit();

    /**
     * A modify request's quantity normalized for {@code OrderPendingUpdate}: kept when it
     * differs from the confirmed quantity or another modify is pending, otherwise null.
     */
    default @Nullable Quantity pendingUpdateQuantity(@Nullable Quantity requested) {
        return requested != null
                && (!requested.equals(quantity()) || hasPendingUpdateCommand())
                ? requested
                : null;
    }

    /** Whether this market order was built from a standalone fill report. */
    boolean isFillReportOrder();

    /**
     * The order {@code init} describes, of the type it names, as upstream's
     * {@code TryFrom<OrderInitialized> for OrderAny}.
     *
     * @throws IllegalArgumentException if the fields fail the type's checks, or the type is one
     *     phase 1 does not port (market-to-limit, if-touched and trailing-stop orders)
     */
    static Order fromInit(OrderInitialized init) {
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
    static Order fromEvents(List<OrderEvent> events) {
        if (events.isEmpty()) {
            throw new IllegalArgumentException("No order events provided to create OrderAny");
        }
        if (!(events.getFirst() instanceof OrderInitialized init)) {
            throw new IllegalArgumentException("First event must be `OrderInitialized`");
        }
        Order order;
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

    /** The side that closes a position of {@code side}, or null when flat. */
    static @Nullable OrderSide closingSide(PositionSide side) {
        return switch (side) {
            case LONG -> OrderSide.SELL;
            case SHORT -> OrderSide.BUY;
            case FLAT -> null;
        };
    }

    /** The opposite side. */
    static OrderSide oppositeSide(OrderSide side) {
        return side.opposite();
    }
}
