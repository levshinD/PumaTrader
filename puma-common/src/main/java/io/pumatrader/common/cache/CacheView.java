// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/api.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/cache/view.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The cache as components read it: every query, and nothing that changes it. The kernel hands
 * components this view of the {@link Cache} it owns ({@code CacheApi}, {@code CacheView}).
 *
 * <p>Lookups return null when there is nothing cached. Lists are unmodifiable copies; histories
 * are newest first, and every other list is sorted.
 *
 * <p>Orders and positions are read-only views of the cached instances, not copies: one that a
 * component keeps shows later events. Only the cache changes them (through
 * {@link Cache#updateOrder} and {@link Cache#updatePositionFromFill}). Never cast one to its
 * mutable type: a change made directly leaves the cache's index out of step.
 */
public interface CacheView {

    // -- General -------------------------------------------------------------------------------

    /**
     * A copy of the bytes stored under {@code key}, or null.
     *
     * @throws IllegalArgumentException if the key is not a valid string
     */
    byte @Nullable [] get(String key);

    /** The general store's keys, sorted. */
    List<String> generalKeys();

    // -- External data clients -----------------------------------------------------------------

    /** Whether {@code clientId} is an external data client. */
    boolean isExternalDataClient(ClientId clientId);

    /** Whether any external data client is registered. */
    boolean hasExternalDataClients();

    /** The external data clients, sorted. */
    List<ClientId> externalDataClients();

    // -- Currencies and instruments ------------------------------------------------------------

    @Nullable Currency currency(String code);

    /**
     * The currency for {@code code}.
     *
     * @throws IllegalStateException "currency not found in cache: {code}" if absent
     */
    Currency tryCurrency(String code);

    /** Every cached currency, sorted by code. */
    List<Currency> currencies();

    @Nullable Instrument instrument(InstrumentId instrumentId);

    /**
     * The instrument for {@code instrumentId}.
     *
     * @throws IllegalStateException "instrument not found in cache: {id}" if absent
     */
    Instrument tryInstrument(InstrumentId instrumentId);

    /** The cached instrument IDs, for {@code venue} or all when null, sorted. */
    List<InstrumentId> instrumentIds(@Nullable Venue venue);

    /** The instruments of {@code venue}, with {@code underlying} when not null, sorted by ID. */
    List<Instrument> instruments(Venue venue, @Nullable String underlying);

    /**
     * The instruments of {@code venue} whose underlying is {@code root} and whose class is
     * {@code instrumentClass}, sorted by ID: the leaves of a parent-symbol subscription.
     */
    List<Instrument> instrumentsByParent(Venue venue, String root,
            InstrumentClass instrumentClass);

    // -- Market data -----------------------------------------------------------------------------

    /**
     * The price of {@code priceType}: the latest quote's bid, ask or mid, the latest trade's
     * price ({@code LAST}), or the latest mark or index price; null when nothing is cached. A mid
     * of a quote with a sentinel side is null. See {@code docs/specs/cache.md} for the midpoint's
     * precision.
     */
    @Nullable Price price(InstrumentId instrumentId, PriceType priceType);

    @Nullable QuoteTick quote(InstrumentId instrumentId);

    /** The quote {@code index} places from the newest (0 is the latest), or null. */
    @Nullable QuoteTick quoteAtIndex(InstrumentId instrumentId, int index);

    /** The quote history, newest first, or null when none is cached. */
    @Nullable List<QuoteTick> quotes(InstrumentId instrumentId);

    int quoteCount(InstrumentId instrumentId);

    boolean hasQuotes(InstrumentId instrumentId);

    @Nullable TradeTick trade(InstrumentId instrumentId);

    @Nullable TradeTick tradeAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<TradeTick> trades(InstrumentId instrumentId);

    int tradeCount(InstrumentId instrumentId);

    boolean hasTrades(InstrumentId instrumentId);

    @Nullable Bar bar(BarType barType);

    /** The bar {@code index} places from the newest by {@code ts_event}, or null. */
    @Nullable Bar barAtIndex(BarType barType, int index);

    @Nullable List<Bar> bars(BarType barType);

    int barCount(BarType barType);

    boolean hasBars(BarType barType);

    /**
     * The cached bar types with {@code aggregationSource}, for {@code instrumentId} and
     * {@code priceType} when not null, sorted.
     */
    List<BarType> barTypes(@Nullable InstrumentId instrumentId, @Nullable PriceType priceType,
            AggregationSource aggregationSource);

    @Nullable MarkPriceUpdate markPrice(InstrumentId instrumentId);

    @Nullable MarkPriceUpdate markPriceAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<MarkPriceUpdate> markPrices(InstrumentId instrumentId);

    int markPriceCount(InstrumentId instrumentId);

    boolean hasMarkPrices(InstrumentId instrumentId);

    @Nullable IndexPriceUpdate indexPrice(InstrumentId instrumentId);

    @Nullable IndexPriceUpdate indexPriceAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<IndexPriceUpdate> indexPrices(InstrumentId instrumentId);

    int indexPriceCount(InstrumentId instrumentId);

    boolean hasIndexPrices(InstrumentId instrumentId);

    @Nullable FundingRateUpdate fundingRate(InstrumentId instrumentId);

    @Nullable FundingRateUpdate fundingRateAtIndex(InstrumentId instrumentId, int index);

    @Nullable List<FundingRateUpdate> fundingRates(InstrumentId instrumentId);

    int fundingRateCount(InstrumentId instrumentId);

    boolean hasFundingRates(InstrumentId instrumentId);

    /**
     * The instruments with any market data cached, with or without an instrument definition,
     * sorted.
     */
    List<InstrumentId> marketDataInstrumentIds();

    // -- Orders ----------------------------------------------------------------------------------

    /** The cached order with this client order ID, or null. */
    @Nullable Order order(ClientOrderId clientOrderId);

    /**
     * The cached order with this client order ID.
     *
     * @throws IllegalStateException "order not found in cache: {id}" if there is none
     */
    Order tryOrder(ClientOrderId clientOrderId);

    boolean orderExists(ClientOrderId clientOrderId);

    /** The client order that owns this venue order ID, current or historical, or null. */
    @Nullable ClientOrderId clientOrderId(VenueOrderId venueOrderId);

    /** The order's current venue order ID, or null. */
    @Nullable VenueOrderId venueOrderId(ClientOrderId clientOrderId);

    /** The execution client the order was added with, or null. */
    @Nullable ClientId clientId(ClientOrderId clientOrderId);

    @Nullable StrategyId strategyIdForOrder(ClientOrderId clientOrderId);

    /** The strategies with orders or positions cached, sorted. */
    List<StrategyId> strategyIds();

    /** The exec algorithms with orders cached, sorted. */
    List<ExecAlgorithmId> execAlgorithmIds();

    /** The client order IDs that pass the filter, sorted. */
    List<ClientOrderId> clientOrderIds(QueryFilter filter);

    List<ClientOrderId> clientOrderIdsOpen(QueryFilter filter);

    List<ClientOrderId> clientOrderIdsClosed(QueryFilter filter);

    List<ClientOrderId> clientOrderIdsActiveLocal(QueryFilter filter);

    List<ClientOrderId> clientOrderIdsEmulated(QueryFilter filter);

    List<ClientOrderId> clientOrderIdsInflight(QueryFilter filter);

    /** The orders that pass the filter, on {@code side} if given, sorted by client order ID. */
    List<Order> orders(QueryFilter filter, @Nullable OrderSide side);

    List<Order> ordersOpen(QueryFilter filter, @Nullable OrderSide side);

    List<Order> ordersClosed(QueryFilter filter, @Nullable OrderSide side);

    List<Order> ordersActiveLocal(QueryFilter filter, @Nullable OrderSide side);

    List<Order> ordersEmulated(QueryFilter filter, @Nullable OrderSide side);

    List<Order> ordersInflight(QueryFilter filter, @Nullable OrderSide side);

    /** The orders linked to the position, sorted by client order ID. */
    List<Order> ordersForPosition(PositionId positionId);

    int ordersTotalCount(QueryFilter filter, @Nullable OrderSide side);

    int ordersOpenCount(QueryFilter filter, @Nullable OrderSide side);

    int ordersClosedCount(QueryFilter filter, @Nullable OrderSide side);

    int ordersActiveLocalCount(QueryFilter filter, @Nullable OrderSide side);

    int ordersEmulatedCount(QueryFilter filter, @Nullable OrderSide side);

    int ordersInflightCount(QueryFilter filter, @Nullable OrderSide side);

    default boolean hasOrders(QueryFilter filter, @Nullable OrderSide side) {
        return ordersTotalCount(filter, side) > 0;
    }

    default boolean hasOrdersOpen(QueryFilter filter, @Nullable OrderSide side) {
        return ordersOpenCount(filter, side) > 0;
    }

    default boolean hasOrdersClosed(QueryFilter filter, @Nullable OrderSide side) {
        return ordersClosedCount(filter, side) > 0;
    }

    default boolean hasOrdersActiveLocal(QueryFilter filter, @Nullable OrderSide side) {
        return ordersActiveLocalCount(filter, side) > 0;
    }

    default boolean hasOrdersEmulated(QueryFilter filter, @Nullable OrderSide side) {
        return ordersEmulatedCount(filter, side) > 0;
    }

    default boolean hasOrdersInflight(QueryFilter filter, @Nullable OrderSide side) {
        return ordersInflightCount(filter, side) > 0;
    }

    boolean isOrderOpen(ClientOrderId clientOrderId);

    boolean isOrderClosed(ClientOrderId clientOrderId);

    boolean isOrderActiveLocal(ClientOrderId clientOrderId);

    boolean isOrderEmulated(ClientOrderId clientOrderId);

    boolean isOrderInflight(ClientOrderId clientOrderId);

    /** Whether the order was marked pending cancel locally and the mark has not cleared. */
    boolean isOrderPendingCancelLocal(ClientOrderId clientOrderId);

    /** The exec algorithm's orders that pass the filter and side, sorted by client order ID. */
    List<Order> ordersForExecAlgorithm(ExecAlgorithmId execAlgorithmId, QueryFilter filter,
            @Nullable OrderSide side);

    /** The orders spawned from {@code execSpawnId}, the primary included, sorted. */
    List<Order> ordersForExecSpawn(ClientOrderId execSpawnId);

    /**
     * The total quantity of the spawn's orders, open ones only with {@code activeOnly}, or null
     * when no order counts.
     */
    @Nullable Quantity execSpawnTotalQuantity(ClientOrderId execSpawnId, boolean activeOnly);

    @Nullable Quantity execSpawnTotalFilledQty(ClientOrderId execSpawnId, boolean activeOnly);

    @Nullable Quantity execSpawnTotalLeavesQty(ClientOrderId execSpawnId, boolean activeOnly);

    // -- Order lists ------------------------------------------------------------------------------

    /** The cached order list with this ID, or null. */
    @Nullable OrderList orderList(OrderListId orderListId);

    /**
     * The cached order list with this ID.
     *
     * @throws IllegalStateException "order list not found in cache: {id}" if there is none
     */
    OrderList tryOrderList(OrderListId orderListId);

    boolean orderListExists(OrderListId orderListId);

    /**
     * The order lists that pass the filter, sorted by ID. The instrument is the one that stands
     * for the list; an account matches when one of the list's cached orders has it.
     */
    List<OrderList> orderLists(QueryFilter filter);

    // -- Positions -------------------------------------------------------------------------------

    /** The cached position with this ID, or null. */
    @Nullable Position position(PositionId positionId);

    /**
     * The cached position with this ID.
     *
     * @throws IllegalStateException "position not found in cache: {id}" if there is none
     */
    Position tryPosition(PositionId positionId);

    boolean positionExists(PositionId positionId);

    /** The position the order is linked to, or null. */
    @Nullable PositionId positionId(ClientOrderId clientOrderId);

    /** The cached position the order is linked to, or null. */
    @Nullable Position positionForOrder(ClientOrderId clientOrderId);

    @Nullable StrategyId strategyIdForPosition(PositionId positionId);

    /** The OMS type the position was added with, resolved, or null. */
    @Nullable OmsType omsType(PositionId positionId);

    boolean isPositionOpen(PositionId positionId);

    boolean isPositionClosed(PositionId positionId);

    /** The position IDs that pass the filter, sorted. */
    List<PositionId> positionIds(QueryFilter filter);

    List<PositionId> positionOpenIds(QueryFilter filter);

    List<PositionId> positionClosedIds(QueryFilter filter);

    /** The positions that pass the filter, on {@code side} if given, sorted by position ID. */
    List<Position> positions(QueryFilter filter, @Nullable PositionSide side);

    List<Position> positionsOpen(QueryFilter filter, @Nullable PositionSide side);

    List<Position> positionsClosed(QueryFilter filter, @Nullable PositionSide side);

    int positionsTotalCount(QueryFilter filter, @Nullable PositionSide side);

    int positionsOpenCount(QueryFilter filter, @Nullable PositionSide side);

    int positionsClosedCount(QueryFilter filter, @Nullable PositionSide side);

    default boolean hasPositions(QueryFilter filter, @Nullable PositionSide side) {
        return positionsTotalCount(filter, side) > 0;
    }

    default boolean hasPositionsOpen(QueryFilter filter, @Nullable PositionSide side) {
        return positionsOpenCount(filter, side) > 0;
    }

    default boolean hasPositionsClosed(QueryFilter filter, @Nullable PositionSide side) {
        return positionsClosedCount(filter, side) > 0;
    }

    /**
     * The position's unrealized PnL at its exit price, or null when no cached price is valid
     * ({@code calculate_unrealized_pnl}).
     */
    @Nullable Money calculateUnrealizedPnl(Position position);
}
