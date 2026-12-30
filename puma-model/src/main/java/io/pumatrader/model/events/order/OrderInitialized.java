// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/order/initialized.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TrailingOffsetType;
import io.pumatrader.model.enums.TriggerType;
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

/**
 * An order was initialized: the first event of every order, holding its full definition.
 *
 * @param traderId the trader ID associated with the event
 * @param strategyId the strategy ID associated with the event
 * @param instrumentId the instrument ID associated with the event
 * @param clientOrderId the client order ID associated with the event
 * @param orderSide the order side
 * @param orderType the order type
 * @param quantity the order quantity
 * @param timeInForce the order time in force
 * @param postOnly if the order will only provide liquidity (make a market)
 * @param reduceOnly if the order carries the 'reduce-only' execution instruction
 * @param quoteQuantity if the order quantity is denominated in the quote currency
 * @param reconciliation if the event was generated during reconciliation
 * @param eventId the unique identifier for the event
 * @param tsEvent UNIX timestamp (nanoseconds) when the event occurred
 * @param tsInit UNIX timestamp (nanoseconds) when the event was initialized
 * @param price the order price (LIMIT), or null
 * @param activationPrice the trailing stop activation price, or null
 * @param triggerPrice the order trigger price (STOP), or null
 * @param triggerType the trigger type for the order, or null
 * @param limitOffset the trailing offset for the order's limit price, or null
 * @param trailingOffset the trailing offset for the trigger price (STOP), or null
 * @param trailingOffsetType the trailing offset type, or null
 * @param expireTime UNIX timestamp (nanoseconds) when the order expires (GTD), or null
 * @param displayQty the quantity of the order to display on the public book (iceberg), or null
 * @param emulationTrigger the type of market price trigger to use for local order emulation, or
 *     null
 * @param triggerInstrumentId the price trigger instrument ID, or null
 * @param contingencyType the order's contingency type, or null
 * @param orderListId the order list ID associated with the order, or null
 * @param linkedOrderIds the order's linked client order IDs, or null; required when there is a
 *     contingency type
 * @param parentOrderId the order's parent client order ID, or null
 * @param execAlgorithmId the execution algorithm ID for the order, or null
 * @param execAlgorithmParams the execution algorithm parameters in insertion order, or null
 * @param execSpawnId the execution algorithm spawning primary client order ID, or null; required
 *     when there is an execution algorithm
 * @param tags the custom user tags for the order, or null
 * @param causationId the ID of the command or event that caused this event, or null
 */
public record OrderInitialized(
        TraderId traderId,
        StrategyId strategyId,
        InstrumentId instrumentId,
        ClientOrderId clientOrderId,
        OrderSide orderSide,
        OrderType orderType,
        Quantity quantity,
        TimeInForce timeInForce,
        boolean postOnly,
        boolean reduceOnly,
        boolean quoteQuantity,
        boolean reconciliation,
        UUID4 eventId,
        long tsEvent,
        long tsInit,
        @Nullable Price price,
        @Nullable Price activationPrice,
        @Nullable Price triggerPrice,
        @Nullable TriggerType triggerType,
        @Nullable Decimal limitOffset,
        @Nullable Decimal trailingOffset,
        @Nullable TrailingOffsetType trailingOffsetType,
        @Nullable Long expireTime,
        @Nullable Quantity displayQty,
        @Nullable TriggerType emulationTrigger,
        @Nullable InstrumentId triggerInstrumentId,
        @Nullable ContingencyType contingencyType,
        @Nullable OrderListId orderListId,
        @Nullable List<ClientOrderId> linkedOrderIds,
        @Nullable ClientOrderId parentOrderId,
        @Nullable ExecAlgorithmId execAlgorithmId,
        @Nullable Map<String, String> execAlgorithmParams,
        @Nullable ClientOrderId execSpawnId,
        @Nullable List<String> tags,
        @Nullable UUID4 causationId)
        implements OrderEvent {

    /**
     * Validates as upstream's {@code new_checked}, and copies the lists and maps.
     *
     * @throws IllegalArgumentException if a contingent order has no linked order IDs, or an
     *     execution algorithm has no spawn ID
     */
    public OrderInitialized {
        Check.predicateFalse(
                contingencyType != null && (linkedOrderIds == null || linkedOrderIds.isEmpty()),
                "`linked_order_ids` is required for contingent orders");
        Check.predicateFalse(execAlgorithmId != null && execSpawnId == null,
                "`exec_spawn_id` is required when `exec_algorithm_id` is set");
        linkedOrderIds = EventStrings.copy(linkedOrderIds);
        execAlgorithmParams = EventStrings.copy(execAlgorithmParams);
        tags = EventStrings.copy(tags);
    }

    /** This event with another order list ID. */
    public OrderInitialized withOrderListId(@Nullable OrderListId newOrderListId) {
        return new OrderInitialized(traderId, strategyId, instrumentId, clientOrderId, orderSide,
                orderType, quantity, timeInForce, postOnly, reduceOnly, quoteQuantity,
                reconciliation, eventId, tsEvent, tsInit, price, activationPrice, triggerPrice,
                triggerType, limitOffset, trailingOffset, trailingOffsetType, expireTime,
                displayQty, emulationTrigger, triggerInstrumentId, contingencyType,
                newOrderListId, linkedOrderIds, parentOrderId, execAlgorithmId,
                execAlgorithmParams, execSpawnId, tags, causationId);
    }

    @Override
    public OrderEventType kind() {
        return OrderEventType.INITIALIZED;
    }

    /** Upstream's {@code Display} form. */
    @Override
    public String toString() {
        return "OrderInitialized(instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", side=" + orderSide
                + ", type=" + orderType
                + ", quantity=" + quantity
                + ", time_in_force=" + timeInForce
                + ", post_only=" + postOnly
                + ", reduce_only=" + reduceOnly
                + ", quote_quantity=" + quoteQuantity
                + ", price=" + EventStrings.option(price)
                + ", emulation_trigger=" + EventStrings.option(emulationTrigger)
                + ", trigger_instrument_id=" + EventStrings.option(triggerInstrumentId)
                + ", contingency_type=" + EventStrings.option(contingencyType)
                + ", order_list_id=" + EventStrings.option(orderListId)
                + ", linked_order_ids=" + "[" + EventStrings.joined(linkedOrderIds) + "]"
                + ", parent_order_id=" + EventStrings.option(parentOrderId)
                + ", exec_algorithm_id=" + EventStrings.option(execAlgorithmId)
                + ", exec_algorithm_params=" + EventStrings.debugMap(execAlgorithmParams)
                + ", exec_spawn_id=" + EventStrings.option(execSpawnId)
                + ", tags=" + EventStrings.joined(tags)
                + ")";
    }

    /** Upstream's {@code Debug} form. */
    @Override
    public String toDebugString() {
        return "OrderInitialized(trader_id=" + traderId
                + ", strategy_id=" + strategyId
                + ", instrument_id=" + instrumentId
                + ", client_order_id=" + clientOrderId
                + ", side=" + orderSide
                + ", type=" + orderType
                + ", quantity=" + quantity
                + ", time_in_force=" + timeInForce
                + ", post_only=" + postOnly
                + ", reduce_only=" + reduceOnly
                + ", quote_quantity=" + quoteQuantity
                + ", price=" + EventStrings.option(price)
                + ", emulation_trigger=" + EventStrings.option(emulationTrigger)
                + ", trigger_instrument_id=" + EventStrings.option(triggerInstrumentId)
                + ", contingency_type=" + EventStrings.option(contingencyType)
                + ", order_list_id=" + EventStrings.option(orderListId)
                + ", linked_order_ids=" + "[" + EventStrings.joined(linkedOrderIds) + "]"
                + ", parent_order_id=" + EventStrings.option(parentOrderId)
                + ", exec_algorithm_id=" + EventStrings.option(execAlgorithmId)
                + ", exec_algorithm_params=" + EventStrings.debugMap(execAlgorithmParams)
                + ", exec_spawn_id=" + EventStrings.option(execSpawnId)
                + ", tags=" + EventStrings.joined(tags)
                + ", event_id=" + eventId
                + ", ts_init=" + tsInit
                + ")";
    }
}
