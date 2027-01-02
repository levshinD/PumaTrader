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

import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.orders.LimitOrder;
import io.pumatrader.model.orders.MarketOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.StopLimitOrder;
import io.pumatrader.model.orders.StopMarketOrder;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Builds a bracket from an {@link OrderFactory} ({@code bracket}): an entry, and a stop-loss and a
 * take-profit at the opposite side with the same quantity.
 *
 * <p>The entry triggers both others (OTO) and is never reduce-only. The other two have it as
 * their parent, are linked to each other, and do not take its expire time. Upstream also takes
 * if-touched and trailing stop orders, which are not supported yet.
 */
public final class BracketBuilder {

    private final OrderFactory factory;
    private final InstrumentId instrumentId;
    private final OrderSide side;
    private final Quantity quantity;

    private boolean quoteQuantity;
    private @Nullable TriggerType emulationTrigger;
    private @Nullable InstrumentId triggerInstrumentId;
    private ContingencyType contingencyType = ContingencyType.OUO;
    private OrderType entryOrderType = OrderType.MARKET;
    private @Nullable Price entryPrice;
    private @Nullable Price entryTriggerPrice;
    private @Nullable Long expireTime;
    private TimeInForce timeInForce = TimeInForce.GTC;
    private boolean entryPostOnly;
    private @Nullable ExecAlgorithmId entryExecAlgorithmId;
    private @Nullable Map<String, String> entryExecAlgorithmParams;
    private List<String> entryTags = List.of("ENTRY");
    private @Nullable ClientOrderId entryClientOrderId;
    private OrderType tpOrderType = OrderType.LIMIT;
    private @Nullable Price tpPrice;
    private TimeInForce tpTimeInForce = TimeInForce.GTC;
    private boolean tpPostOnly = true;
    private boolean tpReduceOnly = true;
    private @Nullable ExecAlgorithmId tpExecAlgorithmId;
    private @Nullable Map<String, String> tpExecAlgorithmParams;
    private List<String> tpTags = List.of("TAKE_PROFIT");
    private @Nullable ClientOrderId tpClientOrderId;
    private OrderType slOrderType = OrderType.STOP_MARKET;
    private @Nullable Price slTriggerPrice;
    private TriggerType slTriggerType = TriggerType.DEFAULT;
    private TimeInForce slTimeInForce = TimeInForce.GTC;
    private boolean slReduceOnly = true;
    private @Nullable ExecAlgorithmId slExecAlgorithmId;
    private @Nullable Map<String, String> slExecAlgorithmParams;
    private List<String> slTags = List.of("STOP_LOSS");
    private @Nullable ClientOrderId slClientOrderId;

    BracketBuilder(OrderFactory factory, InstrumentId instrumentId, OrderSide side,
            Quantity quantity) {
        this.factory = factory;
        this.instrumentId = instrumentId;
        this.side = side;
        this.quantity = quantity;
    }

    /** Whether the quantity is in the quote currency, for all three orders. */
    public BracketBuilder quoteQuantity(boolean value) {
        quoteQuantity = value;
        return this;
    }

    /** The price that releases the orders if they are emulated. A market entry ignores it. */
    public BracketBuilder emulationTrigger(@Nullable TriggerType value) {
        emulationTrigger = value;
        return this;
    }

    /** The instrument whose price triggers the orders, if not their own. */
    public BracketBuilder triggerInstrumentId(@Nullable InstrumentId value) {
        triggerInstrumentId = value;
        return this;
    }

    /** How the stop-loss and take-profit affect each other; OUO by default. */
    public BracketBuilder contingencyType(ContingencyType value) {
        contingencyType = Objects.requireNonNull(value, "contingencyType");
        return this;
    }

    /** The entry's type: market (the default), limit or stop-limit. */
    public BracketBuilder entryOrderType(OrderType value) {
        entryOrderType = Objects.requireNonNull(value, "entryOrderType");
        return this;
    }

    /** The entry's limit price; required for a limit or stop-limit entry. */
    public BracketBuilder entryPrice(@Nullable Price value) {
        entryPrice = value;
        return this;
    }

    /** The entry's trigger price; required for a stop-limit entry. */
    public BracketBuilder entryTriggerPrice(@Nullable Price value) {
        entryTriggerPrice = value;
        return this;
    }

    /** UNIX timestamp (nanoseconds) when the entry expires; required for GTD. */
    public BracketBuilder expireTime(@Nullable Long value) {
        expireTime = value;
        return this;
    }

    /** The entry's time in force; good till cancelled by default. */
    public BracketBuilder timeInForce(TimeInForce value) {
        timeInForce = Objects.requireNonNull(value, "timeInForce");
        return this;
    }

    /** Whether the entry may only add liquidity. */
    public BracketBuilder entryPostOnly(boolean value) {
        entryPostOnly = value;
        return this;
    }

    /** The execution algorithm to work the entry. */
    public BracketBuilder entryExecAlgorithmId(@Nullable ExecAlgorithmId value) {
        entryExecAlgorithmId = value;
        return this;
    }

    /** The parameters of the entry's execution algorithm. */
    public BracketBuilder entryExecAlgorithmParams(@Nullable Map<String, String> value) {
        entryExecAlgorithmParams = value;
        return this;
    }

    /** The entry's tags; {@code ENTRY} by default. */
    public BracketBuilder entryTags(List<String> value) {
        entryTags = List.copyOf(value);
        return this;
    }

    /** The entry's client order ID, or {@code null} for the factory's next. */
    public BracketBuilder entryClientOrderId(@Nullable ClientOrderId value) {
        entryClientOrderId = value;
        return this;
    }

    /** The take-profit's type: limit, the default. */
    public BracketBuilder tpOrderType(OrderType value) {
        tpOrderType = Objects.requireNonNull(value, "tpOrderType");
        return this;
    }

    /** The take-profit's limit price; required. */
    public BracketBuilder tpPrice(@Nullable Price value) {
        tpPrice = value;
        return this;
    }

    /** The take-profit's time in force; good till cancelled by default. */
    public BracketBuilder tpTimeInForce(TimeInForce value) {
        tpTimeInForce = Objects.requireNonNull(value, "tpTimeInForce");
        return this;
    }

    /** Whether the take-profit may only add liquidity; true by default. */
    public BracketBuilder tpPostOnly(boolean value) {
        tpPostOnly = value;
        return this;
    }

    /**
     * Whether the take-profit may only reduce a position; true by default. If false and the
     * position is closed another way, the order can still fill and open one the other way.
     */
    public BracketBuilder tpReduceOnly(boolean value) {
        tpReduceOnly = value;
        return this;
    }

    /** The execution algorithm to work the take-profit. */
    public BracketBuilder tpExecAlgorithmId(@Nullable ExecAlgorithmId value) {
        tpExecAlgorithmId = value;
        return this;
    }

    /** The parameters of the take-profit's execution algorithm. */
    public BracketBuilder tpExecAlgorithmParams(@Nullable Map<String, String> value) {
        tpExecAlgorithmParams = value;
        return this;
    }

    /** The take-profit's tags; {@code TAKE_PROFIT} by default. */
    public BracketBuilder tpTags(List<String> value) {
        tpTags = List.copyOf(value);
        return this;
    }

    /** The take-profit's client order ID, or {@code null} for the factory's next. */
    public BracketBuilder tpClientOrderId(@Nullable ClientOrderId value) {
        tpClientOrderId = value;
        return this;
    }

    /** The stop-loss's type: stop-market, the default. */
    public BracketBuilder slOrderType(OrderType value) {
        slOrderType = Objects.requireNonNull(value, "slOrderType");
        return this;
    }

    /** The stop-loss's trigger price; required. */
    public BracketBuilder slTriggerPrice(@Nullable Price value) {
        slTriggerPrice = value;
        return this;
    }

    /** The price that triggers the stop-loss. */
    public BracketBuilder slTriggerType(TriggerType value) {
        slTriggerType = Objects.requireNonNull(value, "slTriggerType");
        return this;
    }

    /** The stop-loss's time in force; good till cancelled by default. */
    public BracketBuilder slTimeInForce(TimeInForce value) {
        slTimeInForce = Objects.requireNonNull(value, "slTimeInForce");
        return this;
    }

    /**
     * Whether the stop-loss may only reduce a position; true by default. If false and the
     * position is closed another way, the order can still fill and open one the other way.
     */
    public BracketBuilder slReduceOnly(boolean value) {
        slReduceOnly = value;
        return this;
    }

    /** The execution algorithm to work the stop-loss. */
    public BracketBuilder slExecAlgorithmId(@Nullable ExecAlgorithmId value) {
        slExecAlgorithmId = value;
        return this;
    }

    /** The parameters of the stop-loss's execution algorithm. */
    public BracketBuilder slExecAlgorithmParams(@Nullable Map<String, String> value) {
        slExecAlgorithmParams = value;
        return this;
    }

    /** The stop-loss's tags; {@code STOP_LOSS} by default. */
    public BracketBuilder slTags(List<String> value) {
        slTags = List.copyOf(value);
        return this;
    }

    /** The stop-loss's client order ID, or {@code null} for the factory's next. */
    public BracketBuilder slClientOrderId(@Nullable ClientOrderId value) {
        slClientOrderId = value;
        return this;
    }

    /**
     * Builds the orders: the entry, the stop-loss and the take-profit, in that order. The IDs are
     * drawn before the orders are checked, so a refused bracket uses them up, as upstream.
     *
     * @throws IllegalArgumentException if an order type is not supported, a price it needs is
     *     missing, or an order fails its type's checks
     */
    public List<Order> build() {
        OrderListId listId = factory.generateOrderListId();
        ClientOrderId entryId = idOrNext(entryClientOrderId);
        ClientOrderId slId = idOrNext(slClientOrderId);
        ClientOrderId tpId = idOrNext(tpClientOrderId);

        Order entry = entry(listId, entryId, List.of(slId, tpId));
        Order takeProfit = takeProfit(listId, tpId, entryId, slId);
        Order stopLoss = stopLoss(listId, slId, entryId, tpId);
        return List.of(entry, stopLoss, takeProfit);
    }

    private ClientOrderId idOrNext(@Nullable ClientOrderId id) {
        return id == null ? factory.generateClientOrderId() : id;
    }

    private Order entry(OrderListId listId, ClientOrderId id, List<ClientOrderId> legs) {
        OrderDraft draft = draft(side, listId, legs);
        draft.contingencyType = ContingencyType.OTO;
        draft.timeInForce = timeInForce;
        draft.expireTime = expireTime;
        draft.postOnly = entryPostOnly;
        draft.execAlgorithmId = entryExecAlgorithmId;
        draft.execAlgorithmParams = entryExecAlgorithmParams;
        draft.tags = entryTags;
        return switch (entryOrderType) {
            case MARKET -> MarketOrder.fromInit(factory.init(draft, entryOrderType, id));
            case LIMIT -> {
                draft.price = required(entryPrice, "`entry_price` is required for a LIMIT entry");
                yield LimitOrder.fromInit(factory.init(draft, entryOrderType, id));
            }
            case STOP_LIMIT -> {
                draft.price =
                        required(entryPrice, "`entry_price` is required for a STOP_LIMIT entry");
                draft.triggerPrice = required(entryTriggerPrice,
                        "`entry_trigger_price` is required for a STOP_LIMIT entry");
                draft.triggerType = TriggerType.DEFAULT;
                yield StopLimitOrder.fromInit(factory.init(draft, entryOrderType, id));
            }
            case MARKET_IF_TOUCHED, LIMIT_IF_TOUCHED ->
                    throw notSupported("entry_order_type", entryOrderType);
            case STOP_MARKET, MARKET_TO_LIMIT, TRAILING_STOP_MARKET, TRAILING_STOP_LIMIT ->
                    throw invalid("entry_order_type", entryOrderType);
        };
    }

    private Order takeProfit(OrderListId listId, ClientOrderId id, ClientOrderId entryId,
            ClientOrderId slId) {
        OrderDraft draft = draft(side.opposite(), listId, List.of(slId));
        draft.contingencyType = contingencyType;
        draft.parentOrderId = entryId;
        draft.timeInForce = tpTimeInForce;
        draft.postOnly = tpPostOnly;
        draft.reduceOnly = tpReduceOnly;
        draft.execAlgorithmId = tpExecAlgorithmId;
        draft.execAlgorithmParams = tpExecAlgorithmParams;
        draft.tags = tpTags;
        return switch (tpOrderType) {
            case LIMIT -> {
                draft.price = required(tpPrice, "`tp_price` is required for a LIMIT take-profit");
                yield LimitOrder.fromInit(factory.init(draft, tpOrderType, id));
            }
            case LIMIT_IF_TOUCHED, MARKET_IF_TOUCHED, TRAILING_STOP_MARKET, TRAILING_STOP_LIMIT ->
                    throw notSupported("tp_order_type", tpOrderType);
            case MARKET, STOP_MARKET, STOP_LIMIT, MARKET_TO_LIMIT ->
                    throw invalid("tp_order_type", tpOrderType);
        };
    }

    private Order stopLoss(OrderListId listId, ClientOrderId id, ClientOrderId entryId,
            ClientOrderId tpId) {
        OrderDraft draft = draft(side.opposite(), listId, List.of(tpId));
        draft.contingencyType = contingencyType;
        draft.parentOrderId = entryId;
        draft.timeInForce = slTimeInForce;
        draft.reduceOnly = slReduceOnly;
        draft.execAlgorithmId = slExecAlgorithmId;
        draft.execAlgorithmParams = slExecAlgorithmParams;
        draft.tags = slTags;
        return switch (slOrderType) {
            case STOP_MARKET -> {
                draft.triggerPrice = required(slTriggerPrice,
                        "`sl_trigger_price` is required for a STOP_MARKET stop-loss");
                draft.triggerType = slTriggerType;
                yield StopMarketOrder.fromInit(factory.init(draft, slOrderType, id));
            }
            case TRAILING_STOP_MARKET -> throw notSupported("sl_order_type", slOrderType);
            case MARKET, LIMIT, STOP_LIMIT, MARKET_TO_LIMIT, MARKET_IF_TOUCHED, LIMIT_IF_TOUCHED,
                    TRAILING_STOP_LIMIT ->
                    throw invalid("sl_order_type", slOrderType);
        };
    }

    /** The terms all three orders share. */
    private OrderDraft draft(OrderSide orderSide, OrderListId listId, List<ClientOrderId> linked) {
        OrderDraft draft = new OrderDraft(instrumentId, orderSide, quantity);
        draft.quoteQuantity = quoteQuantity;
        draft.emulationTrigger = emulationTrigger;
        draft.triggerInstrumentId = triggerInstrumentId;
        draft.orderListId = listId;
        draft.linkedOrderIds = linked;
        return draft;
    }

    private static Price required(@Nullable Price price, String message) {
        if (price == null) {
            throw new IllegalArgumentException(message);
        }
        return price;
    }

    private static IllegalArgumentException invalid(String param, OrderType type) {
        return new IllegalArgumentException("invalid `" + param + "`, was " + type);
    }

    private static IllegalArgumentException notSupported(String param, OrderType type) {
        return new IllegalArgumentException("`" + param + "` " + type + " is not supported yet");
    }
}
