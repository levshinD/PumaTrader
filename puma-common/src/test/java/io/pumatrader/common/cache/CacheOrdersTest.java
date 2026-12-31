// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.common.cache.CacheOrderStubs.SIM_001;
import static io.pumatrader.common.cache.CacheOrderStubs.accept;
import static io.pumatrader.common.cache.CacheOrderStubs.assertOrdersApisConsistent;
import static io.pumatrader.common.cache.CacheOrderStubs.audusdSim;
import static io.pumatrader.common.cache.CacheOrderStubs.closedOrderInCache;
import static io.pumatrader.common.cache.CacheOrderStubs.filled;
import static io.pumatrader.common.cache.CacheOrderStubs.filterOrder;
import static io.pumatrader.common.cache.CacheOrderStubs.generateOrders;
import static io.pumatrader.common.cache.CacheOrderStubs.orderIds;
import static io.pumatrader.common.cache.CacheOrderStubs.populateOrdersUniverse;
import static io.pumatrader.common.cache.CacheOrderStubs.promoteToOpen;
import static io.pumatrader.common.cache.CacheOrderStubs.snapshotTestPosition;
import static io.pumatrader.common.cache.CacheOrderStubs.submit;
import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.replay;
import static io.pumatrader.model.orders.OrderTestKit.state;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderException;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.types.Quantity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's cache tests for orders, venue order IDs, replacing orders and exec algorithms (the
 * list is in {@code docs/specs/cache.md}), then tests of what Java adds.
 *
 * <p>Where an upstream test ends in {@code check_integrity} or rebuilds the index with
 * {@code build_index} (phase 6), the Java test checks {@link IndexInvariants} and keeps the part
 * before the rebuild.
 */
class CacheOrdersTest {

    private static final InstrumentId AUDUSD = audusdSim().id();
    private static final InstrumentId EURUSD_OTHER = InstrumentId.parse("EUR/USD.OTHER");

    private final Cache cache = new Cache();

    private static MutableOrder limit(String clientOrderId) {
        return OrderTestKit.limit().instrumentId(AUDUSD).clientOrderId(clientOrderId)
                .side(OrderSide.BUY).price("1.00000").quantity("100000").build();
    }

    private static MutableOrder limit() {
        return OrderTestKit.limit().instrumentId(AUDUSD).side(OrderSide.BUY).price("1.00000")
                .quantity("100000").build();
    }

    private static MutableOrder market(String clientOrderId) {
        return OrderTestKit.market().instrumentId(AUDUSD).clientOrderId(clientOrderId)
                .side(OrderSide.BUY).quantity("100000").build();
    }

    private static MutableOrder emulatedStop() {
        return OrderTestKit.order(OrderType.STOP_MARKET).instrumentId(AUDUSD).side(OrderSide.BUY)
                .quantity("100000").triggerPrice("1.00010")
                .emulationTrigger(TriggerType.LAST_PRICE).build();
    }

    private void assertIndexConsistent() {
        assertThat(IndexInvariants.violations(cache)).isEmpty();
    }

    // -- Adding orders ---------------------------------------------------------------------------

    @Test
    void addEmulatedOrderIndexesInOrdersEmulated() {
        MutableOrder order = emulatedStop();

        cache.addOrder(order, null, null, false);

        assertThat(cache.index.ordersEmulated).contains(order.clientOrderId());
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isEqualTo(1);
    }

    @Test
    void addNonEmulatedOrderNotInOrdersEmulated() {
        MutableOrder order = limit();

        cache.addOrder(order, null, null, false);

        assertThat(cache.index.ordersEmulated).doesNotContain(order.clientOrderId());
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
    }

    @Test
    void addOrderIndexesAcceptedSnapshot() {
        VenueOrderId venueOrderId = new VenueOrderId("V-INSERT-ACCEPTED");
        AccountId accountId = new AccountId("SIM-ACCEPTED");
        MutableOrder order = limit("O-INSERT-ACCEPTED");
        ClientOrderId clientOrderId = order.clientOrderId();
        accept(order, accountId, venueOrderId);

        cache.addOrder(order, null, null, false);

        assertThat(cache.venueOrderId(clientOrderId)).isEqualTo(venueOrderId);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(clientOrderId);
        assertThat(cache.clientOrderIdsOpen(QueryFilter.account(accountId)))
                .containsExactly(clientOrderId);
    }

    @Test
    void addOrderRejectsConflictingSnapshotVenueIdHistory() {
        ClientOrderId ownerId = new ClientOrderId("O-OWNER");
        ClientOrderId claimantId = new ClientOrderId("O-CLAIMANT");
        VenueOrderId historicalId = new VenueOrderId("V-OWNED");
        VenueOrderId currentId = new VenueOrderId("V-CURRENT");
        cache.addVenueOrderId(ownerId, historicalId, false);
        MutableOrder order = limit("O-CLAIMANT");
        accept(order, SIM_001, historicalId);
        order.apply(event(order).venueOrderId(currentId).account(SIM_001)
                .quantity(order.quantity()).price(order.price()).updated());

        VenueOrderIdOwnershipException error = catchThrowableOfType(
                VenueOrderIdOwnershipException.class,
                () -> cache.addOrder(order, null, null, false));

        assertThat(error.venueOrderId()).isEqualTo(historicalId);
        assertThat(error.existingClientOrderId()).isEqualTo(ownerId);
        assertThat(error.claimantClientOrderId()).isEqualTo(claimantId);
        assertThat(cache.orderExists(claimantId)).isFalse();
        assertThat(cache.clientOrderIdsOpen(QueryFilter.ALL)).isEmpty();
        assertThat(cache.venueOrderId(claimantId)).isNull();
        assertThat(cache.clientOrderId(currentId)).isNull();
        assertThat(cache.clientOrderId(historicalId)).isEqualTo(ownerId);
    }

    @Test
    void addOrderReplaceExistingOverwritesValue() {
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        cache.updateOrderPendingCancelLocal(order);

        MutableOrder replacement = replay(order);
        replacement.setPositionId(new PositionId("P-NEW"));
        cache.addOrder(replacement, null, null, true);

        // Upstream checks the cell is reused; the Java cache holds the new instance.
        assertThat(cache.order(clientOrderId)).isSameAs(replacement);
        assertThat(cache.order(clientOrderId).positionId()).isEqualTo(new PositionId("P-NEW"));
        assertThat(cache.clientOrderIds(QueryFilter.instrument(AUDUSD)))
                .containsExactly(clientOrderId);
        assertThat(cache.isOrderPendingCancelLocal(clientOrderId)).isTrue();
    }

    @Test
    void addOrderRefusesADuplicateWithoutReplaceExisting() {
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);

        assertThatThrownBy(() -> cache.addOrder(replay(order), null, null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("the 'client_order_id' key " + order.clientOrderId()
                        + " was already in the 'orders' map");
        assertThat(cache.order(order.clientOrderId())).isSameAs(order);
    }

    @Test
    void addOrderWithAccountIdPopulatesAccountIndex() {
        AccountId accountId = new AccountId("SIM-001");
        MutableOrder order = OrderTestKit.market().instrumentId(AUDUSD).side(OrderSide.BUY)
                .quantity("100000").build();
        submit(order, accountId);
        ClientOrderId clientOrderId = order.clientOrderId();

        cache.addOrder(order, null, null, false);

        assertThat(cache.index.accountOrders.get(accountId)).contains(clientOrderId);
        assertThat(cache.orders(QueryFilter.account(accountId), null)).containsExactly(order);
    }

    // -- Replacing orders through addOrder -------------------------------------------------------

    @Test
    void addOrderReplacementClearsClosedLifecycle() {
        Order old = closedOrderInCache(cache, audusdSim(), "O-REPLACE-CLOSED");
        ClientOrderId clientOrderId = old.clientOrderId();
        MutableOrder replacement = OrderTestKit.market().instrumentId(AUDUSD)
                .clientOrderId(clientOrderId).side(OrderSide.BUY).quantity("200000").build();

        cache.addOrder(replacement, null, null, true);

        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.clientOrderIdsActiveLocal(QueryFilter.ALL))
                .containsExactly(clientOrderId);
    }

    @Test
    void addOrderReplacementClearsPendingCancelWhenClosed() {
        VenueOrderId venueOrderId = new VenueOrderId("V-PENDING-CANCEL");
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        promoteToOpen(cache, order, SIM_001, "V-PENDING-CANCEL");
        cache.updateOrderPendingCancelLocal(order);
        MutableOrder canceled = replay(order);
        canceled.apply(event(canceled).venueOrderId(venueOrderId).account(SIM_001).canceled());

        cache.addOrder(canceled, null, null, true);

        assertThat(cache.isOrderPendingCancelLocal(clientOrderId)).isFalse();
        assertThat(cache.clientOrderIdsClosed(QueryFilter.ALL)).containsExactly(clientOrderId);
        assertThat(cache.clientOrderIdsOpen(QueryFilter.ALL)).isEmpty();
    }

    @Test
    void addOrderReplacementIndexesNewVenueOrderId() {
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACE-VENUE-ID");
        VenueOrderId venueOrderId = new VenueOrderId("V-NEW");
        AccountId accountId = new AccountId("SIM-NEW");
        MutableOrder order = limit("O-REPLACE-VENUE-ID");
        cache.addOrder(order, null, null, false);
        MutableOrder replacement = replay(order);
        submit(replacement, accountId);
        replacement.apply(fill(replacement).venueOrderId("V-NEW").account("SIM-NEW")
                .tradeId("T-NEW").lastQty("1").lastPx("1.00000").withoutPositionId()
                .withoutCommission().build());
        assertThat(replacement.venueOrderIds()).isEmpty();

        cache.addOrder(replacement, null, null, true);

        assertThat(cache.venueOrderId(clientOrderId)).isEqualTo(venueOrderId);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(clientOrderId);
        assertThat(cache.clientOrderIdsOpen(QueryFilter.ALL)).containsExactly(clientOrderId);
    }

    @Test
    void addOrderReplacementMovesPositionAndClientMappings() {
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACED-MAPPINGS");
        PositionId oldPositionId = new PositionId("P-OLD");
        PositionId newPositionId = new PositionId("P-NEW");
        ClientId newClientId = new ClientId("CLIENT-NEW");
        MutableOrder order = market("O-REPLACED-MAPPINGS");
        cache.addOrder(order, oldPositionId, new ClientId("CLIENT-OLD"), false);

        cache.addOrder(order, newPositionId, newClientId, true);
        cache.addOrder(order, null, null, true);

        assertThat(cache.positionId(clientOrderId)).isEqualTo(newPositionId);
        assertThat(cache.ordersForPosition(oldPositionId)).isEmpty();
        assertThat(cache.index.positionOrders).doesNotContainKey(oldPositionId);
        assertThat(cache.index.positionStrategy).doesNotContainKey(oldPositionId);
        assertThat(cache.ordersForPosition(newPositionId)).hasSize(1);
        assertThat(cache.clientId(clientOrderId)).isEqualTo(newClientId);
    }

    @Test
    void addOrderReplacementPreservesOtherOrdersInOldBuckets() {
        StrategyId oldStrategyId = new StrategyId("S-OLD");
        ExecAlgorithmId oldExecAlgorithmId = new ExecAlgorithmId("TWAP");
        ClientOrderId oldSpawnId = new ClientOrderId("O-SPAWN-OLD");
        PositionId oldPositionId = new PositionId("P-OLD");
        PositionId newPositionId = new PositionId("P-NEW");
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACED");
        ClientOrderId siblingId = new ClientOrderId("O-SIBLING");
        for (ClientOrderId orderId : List.of(clientOrderId, siblingId)) {
            cache.addOrder(OrderTestKit.market().instrumentId(AUDUSD).strategyId(oldStrategyId)
                    .clientOrderId(orderId).side(OrderSide.BUY).quantity("100000")
                    .execAlgorithmId(oldExecAlgorithmId).execSpawnId(oldSpawnId).build(),
                    oldPositionId, null, false);
        }
        MutableOrder replacement = OrderTestKit.market().instrumentId(EURUSD_OTHER)
                .strategyId(new StrategyId("S-NEW")).clientOrderId(clientOrderId)
                .side(OrderSide.SELL).quantity("200000").build();

        cache.addOrder(replacement, newPositionId, null, true);

        assertThat(cache.clientOrderIds(QueryFilter.venue(AUDUSD.venue()).andInstrument(AUDUSD)
                .andStrategy(oldStrategyId))).containsExactly(siblingId);
        assertThat(orderIds(cache.ordersForExecAlgorithm(oldExecAlgorithmId, QueryFilter.ALL,
                null))).containsExactly(siblingId);
        assertThat(orderIds(cache.ordersForExecSpawn(oldSpawnId))).containsExactly(siblingId);
        assertThat(orderIds(cache.ordersForPosition(oldPositionId))).containsExactly(siblingId);
        assertThat(cache.positionId(clientOrderId)).isEqualTo(newPositionId);
    }

    @Test
    void addOrderReplacementRejectsVenueIdConflictBeforeCommit() {
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACE-CONFLICT");
        VenueOrderId venueOrderId = new VenueOrderId("V-OWNED");
        ClientOrderId ownerId = new ClientOrderId("O-OWNER");
        MutableOrder old = limit("O-REPLACE-CONFLICT");
        cache.addOrder(old, null, null, false);
        cache.addVenueOrderId(ownerId, venueOrderId, false);
        MutableOrder replacement = OrderTestKit.limit().instrumentId(EURUSD_OTHER)
                .clientOrderId(clientOrderId).side(OrderSide.SELL).price("2.00000")
                .quantity("200000").build();
        submit(replacement, new AccountId("SIM-NEW"));
        replacement.apply(fill(replacement).venueOrderId("V-OWNED").account("SIM-NEW")
                .tradeId("T-CONFLICT").lastQty("1").lastPx("2.00000").withoutPositionId()
                .withoutCommission().build());
        assertThat(replacement.venueOrderIds()).isEmpty();

        assertThatThrownBy(() -> cache.addOrder(replacement, null, null, true))
                .isInstanceOf(VenueOrderIdOwnershipException.class);

        assertThat(cache.order(clientOrderId).instrumentId()).isEqualTo(AUDUSD);
        assertThat(cache.orders(QueryFilter.instrument(AUDUSD), null)).hasSize(1);
        assertThat(cache.orders(QueryFilter.instrument(EURUSD_OTHER), null)).isEmpty();
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(ownerId);
        assertThat(cache.order(clientOrderId).status()).isEqualTo(OrderStatus.INITIALIZED);
    }

    @Test
    void addOrderReplacementRemovesOldFilters() {
        InstrumentId newInstrumentId = EURUSD_OTHER;
        StrategyId oldStrategyId = new StrategyId("S-OLD");
        StrategyId newStrategyId = new StrategyId("S-NEW");
        AccountId oldAccountId = new AccountId("SIM-OLD");
        AccountId newAccountId = new AccountId("SIM-NEW");
        ExecAlgorithmId oldExecAlgorithmId = new ExecAlgorithmId("TWAP");
        ExecAlgorithmId newExecAlgorithmId = new ExecAlgorithmId("VWAP");
        ClientOrderId oldSpawnId = new ClientOrderId("O-SPAWN-OLD");
        ClientOrderId newSpawnId = new ClientOrderId("O-SPAWN-NEW");
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACED");
        MutableOrder old = OrderTestKit.limit().instrumentId(AUDUSD).strategyId(oldStrategyId)
                .clientOrderId(clientOrderId).side(OrderSide.BUY).price("1.00000")
                .quantity("100000").execAlgorithmId(oldExecAlgorithmId).execSpawnId(oldSpawnId)
                .build();
        cache.addOrder(old, null, null, false);
        promoteToOpen(cache, old, oldAccountId, "V-OLD");
        MutableOrder replacement = OrderTestKit.limit().instrumentId(newInstrumentId)
                .strategyId(newStrategyId).clientOrderId(clientOrderId).side(OrderSide.SELL)
                .price("2.00000").quantity("200000").execAlgorithmId(newExecAlgorithmId)
                .execSpawnId(newSpawnId).build();
        submit(replacement, newAccountId);

        cache.addOrder(replacement, null, null, true);

        assertThat(cache.orders(QueryFilter.venue(AUDUSD.venue()), null)).isEmpty();
        assertThat(cache.orders(QueryFilter.instrument(AUDUSD), null)).isEmpty();
        assertThat(cache.orders(QueryFilter.strategy(oldStrategyId), null)).isEmpty();
        assertThat(cache.orders(QueryFilter.account(oldAccountId), null)).isEmpty();
        assertThat(cache.ordersForExecAlgorithm(oldExecAlgorithmId, QueryFilter.ALL, null))
                .isEmpty();
        assertThat(cache.ordersForExecSpawn(oldSpawnId)).isEmpty();
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.venueOrderId(clientOrderId)).isNull();
        assertThat(cache.clientOrderId(new VenueOrderId("V-OLD"))).isEqualTo(clientOrderId);
        assertThat(cache.clientOrderIds(QueryFilter.venue(newInstrumentId.venue())
                .andInstrument(newInstrumentId).andStrategy(newStrategyId)
                .andAccount(newAccountId))).containsExactly(clientOrderId);
        assertThat(cache.ordersForExecAlgorithm(newExecAlgorithmId, QueryFilter.ALL, null))
                .hasSize(1);
        assertThat(cache.ordersForExecSpawn(newSpawnId)).hasSize(1);
        assertThat(cache.clientOrderIdsInflight(QueryFilter.ALL)).containsExactly(clientOrderId);
        assertIndexConsistent();
    }

    @Test
    void addOrderReplacementRemovesUnbackedPositionAndStrategy() {
        ClientOrderId clientOrderId = new ClientOrderId("O-REPLACED-STRATEGY");
        StrategyId oldStrategyId = new StrategyId("S-OLD");
        StrategyId newStrategyId = new StrategyId("S-NEW");
        PositionId oldPositionId = new PositionId("P-OLD");
        PositionId newPositionId = new PositionId("P-NEW");
        cache.addOrder(OrderTestKit.market().instrumentId(AUDUSD).strategyId(oldStrategyId)
                .clientOrderId(clientOrderId).side(OrderSide.BUY).quantity("100000").build(),
                oldPositionId, null, false);
        MutableOrder replacement =
                OrderTestKit.market().instrumentId(AUDUSD).strategyId(newStrategyId)
                .clientOrderId(clientOrderId).side(OrderSide.SELL).quantity("200000").build();

        cache.addOrder(replacement, newPositionId, null, true);

        assertThat(cache.strategyIds()).doesNotContain(oldStrategyId);
        assertThat(cache.index.strategyOrders).doesNotContainKey(oldStrategyId);
        assertThat(cache.index.strategyPositions).doesNotContainKey(oldStrategyId);
        assertThat(cache.index.positionStrategy).doesNotContainKey(oldPositionId);
        assertThat(cache.positionId(clientOrderId)).isEqualTo(newPositionId);
        assertThat(cache.strategyIds()).contains(newStrategyId);
    }

    // -- Venue order IDs -------------------------------------------------------------------------

    @Test
    void addVenueOrderIdRejectsCrossOrderClaimAndRetainsHistoricalAlias() {
        ClientOrderId clientOrderId1 = new ClientOrderId("O-1");
        ClientOrderId clientOrderId2 = new ClientOrderId("O-2");
        VenueOrderId venueOrderId1 = new VenueOrderId("V-1");
        VenueOrderId venueOrderId2 = new VenueOrderId("V-2");
        cache.addVenueOrderId(clientOrderId1, venueOrderId1, false);
        cache.addVenueOrderId(clientOrderId1, venueOrderId2, true);
        Map<ClientOrderId, VenueOrderId> clientOrderIds = new HashMap<>(cache.index.clientOrderIds);
        Map<VenueOrderId, ClientOrderId> venueOrderIds = new HashMap<>(cache.index.venueOrderIds);

        VenueOrderIdOwnershipException error = catchThrowableOfType(
                VenueOrderIdOwnershipException.class,
                () -> cache.addVenueOrderId(clientOrderId2, venueOrderId2, false));

        assertThat(error.venueOrderId()).isEqualTo(venueOrderId2);
        assertThat(error.existingClientOrderId()).isEqualTo(clientOrderId1);
        assertThat(error.claimantClientOrderId()).isEqualTo(clientOrderId2);
        assertThat(error).hasMessage("Venue order ID V-2 is already owned by client order O-1 "
                + "and cannot be claimed by O-2");
        assertThat(cache.index.clientOrderIds).isEqualTo(clientOrderIds);
        assertThat(cache.index.venueOrderIds).isEqualTo(venueOrderIds);
        assertThat(cache.clientOrderId(venueOrderId1)).isEqualTo(clientOrderId1);
        assertThat(cache.clientOrderId(venueOrderId2)).isEqualTo(clientOrderId1);
        assertThat(cache.venueOrderId(clientOrderId1)).isEqualTo(venueOrderId2);
        assertThat(cache.venueOrderId(clientOrderId2)).isNull();
    }

    @Test
    void addVenueOrderIdRefusesToMoveWithoutOverwrite() {
        ClientOrderId clientOrderId = new ClientOrderId("O-1");
        cache.addVenueOrderId(clientOrderId, new VenueOrderId("V-1"), false);

        assertThatThrownBy(() -> cache.addVenueOrderId(clientOrderId, new VenueOrderId("V-2"),
                false)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Existing V-1 for O-1 did not match the given V-2");
        assertThat(cache.venueOrderId(clientOrderId)).isEqualTo(new VenueOrderId("V-1"));
        assertThat(cache.clientOrderId(new VenueOrderId("V-2"))).isNull();
    }

    @Test
    void indexVenueOrderIdEstablishesForwardMappingWhenUnmapped() {
        ClientOrderId clientOrderId = new ClientOrderId("O-1");
        VenueOrderId venueOrderId = new VenueOrderId("V-1");

        cache.indexVenueOrderId(clientOrderId, venueOrderId);

        assertThat(cache.venueOrderId(clientOrderId)).isEqualTo(venueOrderId);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(clientOrderId);
    }

    @Test
    void indexVenueOrderIdRegistersSupersededGenerationWithoutMovingCurrentMapping() {
        ClientOrderId clientOrderId = new ClientOrderId("O-1");
        VenueOrderId superseded = new VenueOrderId("V-SUPERSEDED");
        VenueOrderId current = new VenueOrderId("V-CURRENT");
        cache.addVenueOrderId(clientOrderId, superseded, false);
        cache.addVenueOrderId(clientOrderId, current, true);

        cache.indexVenueOrderId(clientOrderId, superseded);

        assertThat(cache.venueOrderId(clientOrderId)).isEqualTo(current);
        assertThat(cache.clientOrderId(superseded)).isEqualTo(clientOrderId);
        assertThat(cache.clientOrderId(current)).isEqualTo(clientOrderId);
    }

    @Test
    void indexVenueOrderIdRejectsCrossOrderClaim() {
        ClientOrderId clientOrderId1 = new ClientOrderId("O-1");
        ClientOrderId clientOrderId2 = new ClientOrderId("O-2");
        VenueOrderId venueOrderId2 = new VenueOrderId("V-2");
        cache.addVenueOrderId(clientOrderId1, new VenueOrderId("V-1"), false);
        cache.addVenueOrderId(clientOrderId1, venueOrderId2, true);

        VenueOrderIdOwnershipException error = catchThrowableOfType(
                VenueOrderIdOwnershipException.class,
                () -> cache.indexVenueOrderId(clientOrderId2, venueOrderId2));

        assertThat(error.venueOrderId()).isEqualTo(venueOrderId2);
        assertThat(error.existingClientOrderId()).isEqualTo(clientOrderId1);
        assertThat(error.claimantClientOrderId()).isEqualTo(clientOrderId2);
        assertThat(cache.venueOrderId(clientOrderId1)).isEqualTo(venueOrderId2);
        assertThat(cache.venueOrderId(clientOrderId2)).isNull();
        assertThat(cache.clientOrderId(venueOrderId2)).isEqualTo(clientOrderId1);
    }

    // -- Updating orders -------------------------------------------------------------------------

    @Test
    void emulatedOrderIndexesInOrdersActiveLocal() {
        MutableOrder order = emulatedStop();
        cache.addOrder(order, null, null, false);

        cache.updateOrder(event(order).emulated());

        assertThat(cache.index.ordersActiveLocal).contains(order.clientOrderId());
        assertThat(cache.isOrderActiveLocal(order.clientOrderId())).isTrue();
        assertThat(cache.ordersActiveLocalCount(QueryFilter.ALL, null)).isEqualTo(1);
    }

    @Test
    void releasedOrderIndexesInOrdersActiveLocal() {
        MutableOrder order = emulatedStop();
        cache.addOrder(order, null, null, false);

        cache.updateOrder(event(order).releasedPrice(px("1.00010")).released());

        assertThat(cache.index.ordersActiveLocal).contains(order.clientOrderId());
        assertThat(cache.isOrderActiveLocal(order.clientOrderId())).isTrue();
        assertThat(cache.ordersActiveLocalCount(QueryFilter.ALL, null)).isEqualTo(1);
    }

    @Test
    void initializedOrderIndexesInOrdersActiveLocal() {
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);

        assertThat(cache.index.ordersActiveLocal).contains(order.clientOrderId());
        assertThat(cache.ordersActiveLocalCount(QueryFilter.ALL, null)).isEqualTo(1);

        cache.updateOrder(event(order).submitted());

        assertThat(cache.index.ordersActiveLocal).doesNotContain(order.clientOrderId());
        assertThat(cache.ordersActiveLocalCount(QueryFilter.ALL, null)).isZero();
    }

    @Test
    void updateClosedEmulatedOrderRemovesFromOrdersEmulated() {
        MutableOrder order = emulatedStop();
        cache.addOrder(order, null, null, false);
        assertThat(cache.index.ordersEmulated).contains(order.clientOrderId());

        cache.updateOrder(event(order).emulated());
        assertThat(cache.index.ordersEmulated).contains(order.clientOrderId());

        cache.updateOrder(event(order).canceled());

        assertThat(cache.index.ordersEmulated).doesNotContain(order.clientOrderId());
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
    }

    @Test
    void updateReleasedOrderRemovesFromOrdersEmulated() {
        MutableOrder order = emulatedStop();
        cache.addOrder(order, null, null, false);
        assertThat(cache.index.ordersEmulated).contains(order.clientOrderId());

        cache.updateOrder(event(order).releasedPrice(px("1.00010")).released());

        assertThat(cache.index.ordersEmulated).doesNotContain(order.clientOrderId());
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
    }

    @Test
    void orderCancelRejectedClearsPendingCancelLocal() {
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).submitted());
        cache.updateOrder(event(order).accepted());
        cache.updateOrder(event(order).pendingCancel());
        cache.updateOrderPendingCancelLocal(order);
        assertThat(cache.isOrderPendingCancelLocal(order.clientOrderId())).isTrue();

        cache.updateOrder(event(order).cancelRejected());

        assertThat(order.isOpen()).isTrue();
        assertThat(cache.isOrderPendingCancelLocal(order.clientOrderId())).isFalse();
    }

    @Test
    void updateOrderAllowsVenueIdChangeForOrderUpdated() {
        cache.addInstrument(audusdSim());
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).account(SIM_001).submitted());
        VenueOrderId original = new VenueOrderId("V-ORIGINAL");
        cache.updateOrder(event(order).account(SIM_001).venueOrderId(original).accepted());
        VenueOrderId updated = new VenueOrderId("V-UPDATED");

        cache.updateOrder(event(order).quantity(order.quantity()).venueOrderId(updated)
                .account(SIM_001).price(order.price()).updated());

        assertThat(order.venueOrderId()).isEqualTo(updated);
        assertThat(cache.venueOrderId(order.clientOrderId())).isEqualTo(updated);
        assertThat(cache.clientOrderId(updated)).isEqualTo(order.clientOrderId());
        assertThat(cache.clientOrderId(original)).isEqualTo(order.clientOrderId());
    }

    @Test
    void updateOrderAppliesEventToCachedOrder() {
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);

        Order applied = cache.updateOrder(event(order).submitted());

        assertThat(applied.status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(cache.order(clientOrderId).status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(cache.ordersActiveLocal(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).hasSize(1);
        assertThat(cache.isOrderInflight(clientOrderId)).isTrue();
    }

    @Test
    void updateOrderRejectsCrossOrderVenueIdClaimAtomically() {
        VenueOrderId venueOrderId = new VenueOrderId("V-SHARED");
        ClientOrderId ownerId = new ClientOrderId("O-OWNER");
        cache.addVenueOrderId(ownerId, venueOrderId, false);
        MutableOrder order = limit("O-CLAIMANT");
        cache.addOrder(order, null, null, false);
        Order submitted = cache.updateOrder(event(order).account(SIM_001).submitted());
        OrderTestKit.State before = state(replay(submitted));

        assertThatThrownBy(() -> cache.updateOrder(event(submitted).account(SIM_001)
                .venueOrderId(venueOrderId).accepted()))
                .isInstanceOf(VenueOrderIdOwnershipException.class)
                .hasMessageContaining("already owned");

        assertThat(state(replay(cache.order(submitted.clientOrderId())))).isEqualTo(before);
        assertThat(cache.order(submitted.clientOrderId()).eventCount()).isEqualTo(2);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(ownerId);
        assertThat(cache.venueOrderId(submitted.clientOrderId())).isNull();
    }

    @Test
    void updateOrderRejectsFillWithVenueIdOwnedByAnotherOrderAtomically() {
        ClientOrderId ownerId = new ClientOrderId("O-OWNER");
        VenueOrderId owned = new VenueOrderId("V-OWNED");
        cache.addVenueOrderId(ownerId, owned, false);
        MutableOrder order = limit("O-CLAIMANT");
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).account(SIM_001).submitted());
        Order accepted = cache.updateOrder(event(order).account(SIM_001)
                .venueOrderId(new VenueOrderId("V-ACCEPTED")).accepted());
        OrderTestKit.State before = state(replay(accepted));
        OrderFilled conflicting = fill(accepted).venueOrderId("V-OWNED").account("SIM-001")
                .tradeId("T-CONFLICT").lastPx("1.00000").positionId("P-CONFLICT")
                .commission("0 USD").build();

        assertThatThrownBy(() -> cache.updateOrder(conflicting))
                .isInstanceOf(VenueOrderIdOwnershipException.class);

        assertThat(state(replay(cache.order(accepted.clientOrderId())))).isEqualTo(before);
        assertThat(cache.order(accepted.clientOrderId()).eventCount()).isEqualTo(3);
        assertThat(cache.venueOrderId(accepted.clientOrderId()))
                .isEqualTo(new VenueOrderId("V-ACCEPTED"));
        assertThat(cache.clientOrderId(owned)).isEqualTo(ownerId);
    }

    @Test
    void updateOrderRejectsInvalidTransitionWithoutMutating() {
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        OrderSubmitted submitted = event(order).submitted();
        cache.updateOrder(submitted);
        int eventCount = cache.order(clientOrderId).eventCount();

        OrderException error = catchThrowableOfType(OrderException.class,
                () -> cache.updateOrder(submitted));

        assertThat(error.kind()).isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION);
        Order cached = cache.order(clientOrderId);
        assertThat(cached.status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(cached.previousStatus()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(cached.eventCount()).isEqualTo(eventCount);
        assertThat(cache.isOrderInflight(clientOrderId)).isTrue();
    }

    @Test
    void updateOrderRejectsVenueFallbackWhenEventClientIdDiffers() {
        VenueOrderId venueOrderId = new VenueOrderId("V-001");
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).account(SIM_001).submitted());
        cache.updateOrder(event(order).account(SIM_001).venueOrderId(venueOrderId).accepted());
        int eventCount = cache.order(clientOrderId).eventCount();
        Order unknown = OrderTestKit.limit().instrumentId(AUDUSD).clientOrderId("UNKNOWN")
                .price("1.00000").quantity("100000").build();

        OrderException error = catchThrowableOfType(OrderException.class,
                () -> cache.updateOrder(event(unknown).venueOrderId(venueOrderId)
                        .account(SIM_001).canceled()));

        assertThat(error.kind()).isEqualTo(OrderException.Kind.INVARIANT);
        Order cached = cache.order(clientOrderId);
        assertThat(cached.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(cached.eventCount()).isEqualTo(eventCount);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(clientOrderId);
    }

    @Test
    void updateOrderFindsTheOrderByVenueOrderIdWhenTheClientIdIsUnknown() {
        VenueOrderId venueOrderId = new VenueOrderId("V-001");
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);
        promoteToOpen(cache, order, SIM_001, "V-001");
        Order unknown = OrderTestKit.limit().instrumentId(AUDUSD).clientOrderId("UNKNOWN")
                .price("1.00000").quantity("100000").build();

        // The order refuses an event for another client order ID, so the fallback only finds it.
        assertThatThrownBy(() -> cache.updateOrder(event(unknown).venueOrderId(venueOrderId)
                .account(SIM_001).canceled())).isInstanceOf(OrderException.class);
        assertThatThrownBy(() -> cache.updateOrder(event(unknown).account(SIM_001).canceled()))
                .isInstanceOf(OrderException.class)
                .hasMessage("Order not found: UNKNOWN");
    }

    @Test
    void updateOrderReturnsNotFoundForMissingOrder() {
        OrderSubmitted event = event(limit()).submitted();

        OrderException error = catchThrowableOfType(OrderException.class,
                () -> cache.updateOrder(event));

        assertThat(error.kind()).isEqualTo(OrderException.Kind.NOT_FOUND);
        assertThat(error).hasMessage("Order not found: " + event.clientOrderId());
    }

    // -- Order lifecycle queries -----------------------------------------------------------------

    @Test
    void orderWhenEmpty() {
        assertThat(cache.order(OrderTestKit.CLIENT_ORDER_ID)).isNull();
    }

    @Test
    void tryOrderWhenEmpty() {
        // Upstream's OrderLookupError, apart from OrderError: "{ORDER_NOT_FOUND}: {id}".
        assertThatThrownBy(() -> cache.tryOrder(OrderTestKit.CLIENT_ORDER_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("order not found in cache: " + OrderTestKit.CLIENT_ORDER_ID);
    }

    @Test
    void tryOrderWhenInitialized() {
        MutableOrder order = limit();
        cache.addOrder(order, null, null, false);

        assertThat(cache.tryOrder(order.clientOrderId())).isSameAs(order);
    }

    @Test
    void orderWhenInitialized() {
        MutableOrder order = limit();
        ClientOrderId id = order.clientOrderId();

        cache.addOrder(order, null, null, false);

        assertThat(cache.order(id)).isSameAs(order);
        assertThat(cache.orders(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersActiveLocal(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersEmulated(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).isEmpty();
        assertStatus(id, false, false, true, false, false);
        assertCounts(0, 0, 1, 0, 0, 1);
        assertThat(cache.venueOrderId(id)).isNull();
    }

    @Test
    void orderWhenSubmitted() {
        MutableOrder order = limit();
        ClientOrderId id = order.clientOrderId();
        cache.addOrder(order, null, null, false);

        cache.updateOrder(event(order).submitted());

        assertThat(cache.order(id).status()).isEqualTo(OrderStatus.SUBMITTED);
        assertThat(cache.orders(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersActiveLocal(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersEmulated(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).containsExactly(order);
        assertStatus(id, false, false, false, false, true);
        assertCounts(0, 0, 0, 0, 1, 1);
        assertThat(cache.venueOrderId(id)).isNull();
    }

    @Test
    void orderWhenAccepted() {
        MutableOrder order = limit();
        ClientOrderId id = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).submitted());

        cache.updateOrder(event(order).accepted());

        assertThat(order.isOpen()).isTrue();
        assertThat(cache.order(id)).isSameAs(order);
        assertThat(cache.orders(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersEmulated(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.orderExists(id)).isTrue();
        assertStatus(id, true, false, false, false, false);
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.ordersClosedCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersInflightCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersTotalCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.clientOrderId(order.venueOrderId())).isEqualTo(id);
        assertThat(cache.venueOrderId(id)).isEqualTo(order.venueOrderId());
    }

    @Test
    void orderWhenFilled() {
        MutableOrder order = OrderTestKit.market().instrumentId(AUDUSD).side(OrderSide.BUY)
                .quantity("100000").build();
        ClientOrderId id = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).submitted());
        cache.updateOrder(event(order).accepted());

        cache.updateOrder(filled(order, audusdSim()).build());

        assertThat(cache.order(id).status()).isEqualTo(OrderStatus.FILLED);
        assertThat(order.isClosed()).isTrue();
        assertThat(cache.orders(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersEmulated(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.orderExists(id)).isTrue();
        assertStatus(id, false, true, false, false, false);
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersClosedCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersInflightCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersTotalCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.clientOrderId(order.venueOrderId())).isEqualTo(id);
        assertThat(cache.venueOrderId(id)).isEqualTo(order.venueOrderId());
    }

    @Test
    void orderWhenRejected() {
        MutableOrder order = OrderTestKit.market().instrumentId(AUDUSD).side(OrderSide.BUY)
                .quantity("100000").build();
        ClientOrderId id = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).submitted());

        cache.updateOrder(event(order).rejected());

        assertThat(cache.order(id).status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(order.isClosed()).isTrue();
        assertThat(cache.orders(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersOpen(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersClosed(QueryFilter.ALL, null)).containsExactly(order);
        assertThat(cache.ordersEmulated(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.ordersInflight(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.orderExists(id)).isTrue();
        assertStatus(id, false, true, false, false, false);
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersClosedCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersInflightCount(QueryFilter.ALL, null)).isZero();
        assertThat(cache.ordersTotalCount(QueryFilter.ALL, null)).isEqualTo(1);
    }

    private void assertStatus(ClientOrderId id, boolean open, boolean closed,
            boolean activeLocal, boolean emulated, boolean inflight) {
        assertThat(cache.orderExists(id)).isTrue();
        assertThat(cache.isOrderOpen(id)).as("open").isEqualTo(open);
        assertThat(cache.isOrderClosed(id)).as("closed").isEqualTo(closed);
        assertThat(cache.isOrderActiveLocal(id)).as("active local").isEqualTo(activeLocal);
        assertThat(cache.isOrderEmulated(id)).as("emulated").isEqualTo(emulated);
        assertThat(cache.isOrderInflight(id)).as("inflight").isEqualTo(inflight);
        assertThat(cache.isOrderPendingCancelLocal(id)).as("pending cancel").isFalse();
    }

    private void assertCounts(int open, int closed, int activeLocal, int emulated, int inflight,
            int total) {
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, null)).isEqualTo(open);
        assertThat(cache.ordersClosedCount(QueryFilter.ALL, null)).isEqualTo(closed);
        assertThat(cache.ordersActiveLocalCount(QueryFilter.ALL, null)).isEqualTo(activeLocal);
        assertThat(cache.ordersEmulatedCount(QueryFilter.ALL, null)).isEqualTo(emulated);
        assertThat(cache.ordersInflightCount(QueryFilter.ALL, null)).isEqualTo(inflight);
        assertThat(cache.ordersTotalCount(QueryFilter.ALL, null)).isEqualTo(total);
    }

    // -- Filters ---------------------------------------------------------------------------------

    @Test
    void clientOrderIdsFiltering() {
        Venue venueA = new Venue("VENUE-A");
        List<MutableOrder> orders = generateOrders(List.of(venueA, new Venue("VENUE-B")), 3, 2);
        assertThat(orders).hasSize(12);
        for (MutableOrder order : orders) {
            cache.addOrder(order, null, null, false);
        }
        InstrumentId instrumentA0 = InstrumentId.parse("SYMBOL-0.VENUE-A");

        assertThat(cache.clientOrderIds(QueryFilter.ALL)).hasSize(orders.size());
        assertThat(cache.clientOrderIds(QueryFilter.venue(venueA))).hasSize((int) orders.stream()
                .filter(o -> o.instrumentId().venue().equals(venueA)).count());
        assertThat(cache.clientOrderIds(QueryFilter.venue(venueA).andInstrument(instrumentA0)))
                .hasSize((int) orders.stream()
                        .filter(o -> o.instrumentId().equals(instrumentA0)).count());
    }

    @Test
    void clientOrderIdsStateBucketsWithFilters() {
        Venue venueA = new Venue("VENUE-A");
        Venue venueB = new Venue("VENUE-B");
        InstrumentId instA = InstrumentId.parse("SYMBOL-1.VENUE-A");
        InstrumentId instB = InstrumentId.parse("SYMBOL-1.VENUE-B");
        MutableOrder aOpen = filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-A-OPEN", null, null);
        MutableOrder bOpen =
                filterOrder("SYMBOL-1.VENUE-B", OrderSide.SELL, "O-B-OPEN", null, null);
        MutableOrder aInit = filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-A-INIT", null, null);
        MutableOrder bInit =
                filterOrder("SYMBOL-1.VENUE-B", OrderSide.SELL, "O-B-INIT", null, null);
        for (MutableOrder order : List.of(aOpen, bOpen, aInit, bInit)) {
            cache.addOrder(order, null, null, false);
        }
        promoteToOpen(cache, aOpen, SIM_001, "V-A-1");
        promoteToOpen(cache, bOpen, SIM_001, "V-B-1");

        assertThat(cache.clientOrderIdsOpen(QueryFilter.ALL))
                .containsExactly(aOpen.clientOrderId(), bOpen.clientOrderId());
        assertThat(cache.clientOrderIdsActiveLocal(QueryFilter.ALL))
                .containsExactly(aInit.clientOrderId(), bInit.clientOrderId());
        assertThat(cache.clientOrderIdsOpen(QueryFilter.venue(venueA)))
                .containsExactly(aOpen.clientOrderId());
        assertThat(cache.clientOrderIdsActiveLocal(QueryFilter.venue(venueB)))
                .containsExactly(bInit.clientOrderId());
        assertThat(cache.clientOrderIdsOpen(QueryFilter.venue(venueA).andInstrument(instA)))
                .containsExactly(aOpen.clientOrderId());
        assertThat(cache.clientOrderIdsOpen(QueryFilter.venue(venueA).andInstrument(instB)))
                .isEmpty();
        assertThat(cache.clientOrderIdsClosed(QueryFilter.ALL)).isEmpty();
        assertThat(cache.clientOrderIdsClosed(QueryFilter.venue(venueA))).isEmpty();
    }

    @Test
    void correctOrderIndexing() {
        Venue binance = new Venue("BINANCE");
        Venue bybit = new Venue("BYBIT");
        List<MutableOrder> orders = generateOrders(List.of(bybit, binance), 10, 2);
        assertThat(orders).hasSize(40);
        for (MutableOrder order : orders) {
            cache.addOrder(order, null, null, false);
        }

        assertThat(cache.orders(QueryFilter.ALL, null)).hasSize(40);
        assertThat(cache.orders(QueryFilter.venue(bybit), null)).hasSize(20);
        assertThat(cache.orders(QueryFilter.venue(binance), null)).hasSize(20);
        assertThat(cache.orders(QueryFilter.venue(bybit)
                .andInstrument(InstrumentId.parse("SYMBOL-0.BYBIT")), null)).hasSize(2);
        assertThat(cache.orders(QueryFilter.venue(binance)
                .andInstrument(InstrumentId.parse("SYMBOL-0.BINANCE")), null)).hasSize(2);
    }

    @Test
    void hasOrdersWithSideFilter() {
        Venue venueA = new Venue("VENUE-A");
        StrategyId strategy = new StrategyId("S-SIDE-001");
        MutableOrder buy = filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-BUY", strategy, null);
        MutableOrder sell =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.SELL, "O-SELL", strategy, null);
        cache.addOrder(buy, null, null, false);
        cache.addOrder(sell, null, null, false);
        promoteToOpen(cache, buy, SIM_001, "V-1");
        promoteToOpen(cache, sell, SIM_001, "V-2");

        record Case(QueryFilter filter, @Nullable OrderSide side, boolean expected) { }
        for (Case c : List.of(
                new Case(QueryFilter.ALL, null, true),
                new Case(QueryFilter.ALL, OrderSide.BUY, true),
                new Case(QueryFilter.ALL, OrderSide.SELL, true),
                new Case(QueryFilter.venue(venueA), OrderSide.BUY, true),
                new Case(QueryFilter.venue(new Venue("OTHER")), OrderSide.BUY, false))) {
            assertThat(cache.hasOrdersOpen(c.filter(), c.side())).as(c.toString())
                    .isEqualTo(c.expected());
            assertThat(cache.hasOrdersOpen(c.filter(), c.side())).as(c.toString())
                    .isEqualTo(cache.ordersOpenCount(c.filter(), c.side()) > 0);
            assertThat(cache.hasOrdersActiveLocal(c.filter(), c.side())).as(c.toString())
                    .isEqualTo(cache.ordersActiveLocalCount(c.filter(), c.side()) > 0);
        }
    }

    @Test
    void ordersCountWithFiltersAndSide() {
        Venue venueA = new Venue("VENUE-A");
        Venue venueB = new Venue("VENUE-B");
        InstrumentId instA = InstrumentId.parse("SYMBOL-1.VENUE-A");
        StrategyId strategy = new StrategyId("S-FILTER-001");
        MutableOrder buyA =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-BUY-A", strategy, null);
        MutableOrder sellA =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.SELL, "O-SELL-A", strategy, null);
        MutableOrder buyB =
                filterOrder("SYMBOL-1.VENUE-B", OrderSide.BUY, "O-BUY-B", strategy, null);
        for (MutableOrder order : List.of(buyA, sellA, buyB)) {
            cache.addOrder(order, null, null, false);
        }
        promoteToOpen(cache, buyA, SIM_001, "V-1");
        promoteToOpen(cache, sellA, SIM_001, "V-2");
        promoteToOpen(cache, buyB, SIM_001, "V-3");

        assertThat(cache.ordersOpenCount(QueryFilter.ALL, null)).isEqualTo(3);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueA), null)).isEqualTo(2);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueB), null)).isEqualTo(1);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueA).andInstrument(instA), null))
                .isEqualTo(2);
        assertThat(cache.ordersOpenCount(QueryFilter.strategy(strategy), null)).isEqualTo(3);
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, OrderSide.BUY)).isEqualTo(2);
        assertThat(cache.ordersOpenCount(QueryFilter.ALL, OrderSide.SELL)).isEqualTo(1);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueA), OrderSide.BUY)).isEqualTo(1);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueA), OrderSide.SELL)).isEqualTo(1);
        assertThat(cache.ordersOpenCount(QueryFilter.venue(venueB), OrderSide.SELL)).isZero();
        assertThat(cache.ordersTotalCount(QueryFilter.ALL, OrderSide.BUY)).isEqualTo(2);
        Venue unknown = new Venue("OTHER");
        assertThat(cache.ordersOpenCount(QueryFilter.venue(unknown), null)).isZero();
        assertThat(cache.ordersOpenCount(QueryFilter.venue(unknown).andInstrument(instA), null))
                .isZero();
    }

    @Test
    void ordersQueryApisAreConsistent() {
        CacheOrderStubs.Universe u = populateOrdersUniverse(cache);

        for (QueryFilter filter : List.of(
                QueryFilter.ALL,
                QueryFilter.venue(u.venueA()),
                QueryFilter.venue(u.venueB()),
                QueryFilter.instrument(u.instA()),
                QueryFilter.venue(u.venueA()).andInstrument(u.instA()),
                QueryFilter.venue(u.venueA()).andInstrument(u.instB()),
                QueryFilter.strategy(u.strategy()))) {
            assertOrdersApisConsistent(cache, filter);
        }
    }

    @Test
    void unknownFilterConsistentAcrossApis() {
        cache.addOrder(filterOrder(AUDUSD.toString(), OrderSide.BUY, "O-1", null, null), null,
                null, false);
        Venue unknownVenue = new Venue("OTHER-VENUE");
        InstrumentId unknownInstrument = InstrumentId.parse("SYMBOL-NONE.NOWHERE");
        StrategyId unknownStrategy = new StrategyId("S-UNKNOWN");

        // Upstream also checks its borrowed views and iterators, which Java does not have.
        assertThat(cache.hasOrders(QueryFilter.venue(unknownVenue), null)).isFalse();
        assertThat(cache.hasOrdersActiveLocal(QueryFilter.venue(unknownVenue), null)).isFalse();
        assertThat(cache.hasOrdersActiveLocal(QueryFilter.instrument(unknownInstrument), null))
                .isFalse();
        assertThat(cache.hasOrdersActiveLocal(QueryFilter.strategy(unknownStrategy), null))
                .isFalse();
        assertThat(cache.clientOrderIds(QueryFilter.venue(unknownVenue))).isEmpty();
        assertThat(cache.clientOrderIdsActiveLocal(QueryFilter.venue(unknownVenue))).isEmpty();
    }

    @Test
    void unknownFilterReturnsEmptyAcrossQueryMethods() {
        cache.addOrder(filterOrder(AUDUSD.toString(), OrderSide.BUY, "O-1", null, null), null,
                null, false);
        Venue unknownVenue = new Venue("OTHER-VENUE");

        assertThat(cache.clientOrderIds(QueryFilter.venue(unknownVenue))).isEmpty();
        assertThat(cache.clientOrderIds(QueryFilter.instrument(
                InstrumentId.parse("SYMBOL-NONE.NOWHERE")))).isEmpty();
        assertThat(cache.clientOrderIds(QueryFilter.strategy(new StrategyId("S-UNKNOWN"))))
                .isEmpty();
        assertThat(cache.clientOrderIdsActiveLocal(QueryFilter.venue(unknownVenue))).isEmpty();
        assertThat(cache.ordersTotalCount(QueryFilter.venue(unknownVenue), null)).isZero();
        assertThat(cache.ordersActiveLocalCount(QueryFilter.venue(unknownVenue), null)).isZero();
    }

    // -- Exec algorithms and spawns --------------------------------------------------------------

    @Test
    void execSpawnTotalsExcludeClosedOrdersWhenActiveOnly() {
        CryptoPerpetual instrument = audusdSim();
        ExecAlgorithmId twap = new ExecAlgorithmId("TWAP");
        ClientOrderId spawnId = new ClientOrderId("O-SPAWN-ACTIVE");
        MutableOrder active = OrderTestKit.limit().instrumentId(AUDUSD)
                .clientOrderId("O-SPAWN-CHILD-ACTIVE").side(OrderSide.BUY).price("1.00000")
                .quantity("2").execAlgorithmId(twap).execSpawnId(spawnId).build();
        MutableOrder closed = OrderTestKit.limit().instrumentId(AUDUSD)
                .clientOrderId("O-SPAWN-CHILD-CLOSED").side(OrderSide.BUY).price("1.00000")
                .quantity("3").execAlgorithmId(twap).execSpawnId(spawnId).build();
        cache.addOrder(active, null, null, false);
        cache.addOrder(closed, null, null, false);
        promoteToOpen(cache, active, SIM_001, "V-SPAWN-ACTIVE");
        promoteToOpen(cache, closed, SIM_001, "V-SPAWN-CLOSED");

        cache.updateOrder(filled(closed, instrument).tradeId("T-SPAWN-CLOSED")
                .lastPx("1.00000").build());

        assertThat(active.isOpen()).isTrue();
        assertThat(closed.isClosed()).isTrue();
        assertThat(cache.execSpawnTotalQuantity(spawnId, false)).isEqualTo(Quantity.parse("5"));
        assertThat(cache.execSpawnTotalFilledQty(spawnId, false)).isEqualTo(Quantity.parse("3"));
        assertThat(cache.execSpawnTotalLeavesQty(spawnId, false)).isEqualTo(Quantity.parse("2"));
        assertThat(cache.execSpawnTotalQuantity(spawnId, true)).isEqualTo(Quantity.parse("2"));
        assertThat(cache.execSpawnTotalFilledQty(spawnId, true)).isEqualTo(Quantity.parse("0"));
        assertThat(cache.execSpawnTotalLeavesQty(spawnId, true)).isEqualTo(Quantity.parse("2"));

        cache.updateOrder(filled(active, instrument).tradeId("T-SPAWN-ACTIVE")
                .lastPx("1.00000").build());

        assertThat(active.isClosed()).isTrue();
        assertThat(cache.execSpawnTotalQuantity(spawnId, true)).isNull();
        assertThat(cache.execSpawnTotalFilledQty(spawnId, true)).isNull();
        assertThat(cache.execSpawnTotalLeavesQty(spawnId, true)).isNull();
    }

    @Test
    void ordersForExecAlgorithmAppliesFilters() {
        Venue venueA = new Venue("VENUE-A");
        InstrumentId instA1 = InstrumentId.parse("SYMBOL-1.VENUE-A");
        ExecAlgorithmId twap = new ExecAlgorithmId("TWAP");
        ExecAlgorithmId vwap = new ExecAlgorithmId("VWAP");
        MutableOrder twapA1Buy = filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-T-A1-BUY", null,
                twap);
        MutableOrder twapA2Sell =
                filterOrder("SYMBOL-2.VENUE-A", OrderSide.SELL, "O-T-A2-SELL", null,
                twap);
        MutableOrder twapB1Buy = filterOrder("SYMBOL-1.VENUE-B", OrderSide.BUY, "O-T-B1-BUY", null,
                twap);
        MutableOrder vwapA1Buy = filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-V-A1-BUY", null,
                vwap);
        MutableOrder untaggedA1 =
                filterOrder("SYMBOL-1.VENUE-A", OrderSide.BUY, "O-UN-A1", null, null);
        for (MutableOrder order :
                List.of(twapA1Buy, twapA2Sell, twapB1Buy, vwapA1Buy, untaggedA1)) {
            cache.addOrder(order, null, null, false);
        }

        assertThat(orderIds(cache.ordersForExecAlgorithm(twap, QueryFilter.ALL, null)))
                .containsExactlyInAnyOrder(twapA1Buy.clientOrderId(), twapA2Sell.clientOrderId(),
                        twapB1Buy.clientOrderId());
        assertThat(orderIds(cache.ordersForExecAlgorithm(twap, QueryFilter.venue(venueA), null)))
                .containsExactlyInAnyOrder(twapA1Buy.clientOrderId(),
                        twapA2Sell.clientOrderId());
        assertThat(orderIds(cache.ordersForExecAlgorithm(twap,
                QueryFilter.venue(venueA).andInstrument(instA1), null)))
                .containsExactly(twapA1Buy.clientOrderId());
        assertThat(orderIds(cache.ordersForExecAlgorithm(twap, QueryFilter.ALL, OrderSide.BUY)))
                .containsExactlyInAnyOrder(twapA1Buy.clientOrderId(), twapB1Buy.clientOrderId());
        assertThat(orderIds(cache.ordersForExecAlgorithm(vwap, QueryFilter.ALL, null)))
                .containsExactly(vwapA1Buy.clientOrderId());
    }

    @Test
    void ordersForExecAlgorithmUnknownIdReturnsEmpty() {
        cache.addOrder(filterOrder(AUDUSD.toString(), OrderSide.BUY, "O-1", null,
                new ExecAlgorithmId("TWAP")), null, null, false);

        assertThat(cache.ordersForExecAlgorithm(new ExecAlgorithmId("UNKNOWN"), QueryFilter.ALL,
                null)).isEmpty();
    }

    @Test
    void ordersForExecAlgorithmUnknownVenueReturnsEmpty() {
        ExecAlgorithmId twap = new ExecAlgorithmId("TWAP");
        cache.addOrder(filterOrder(AUDUSD.toString(), OrderSide.BUY, "O-1", null, twap), null,
                null, false);

        assertThat(cache.ordersForExecAlgorithm(twap,
                QueryFilter.venue(new Venue("OTHER-VENUE")), null)).isEmpty();
    }

    @Test
    void ordersForPosition() {
        MutableOrder order = limit();
        PositionId positionId = new PositionId("P-123456");

        cache.addOrder(order, positionId, null, false);

        assertThat(cache.order(order.clientOrderId())).isSameAs(order);
        assertThat(cache.ordersForPosition(positionId)).containsExactly(order);
    }

    // -- replaceOrder ----------------------------------------------------------------------------

    @Test
    void replaceOrderCleansUpOrphanedSourcePosition() {
        PositionId oldPositionId = new PositionId("P-UNCACHED");
        MutablePosition destination = snapshotTestPosition();
        MutableOrder order = market("O-MOVED");
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, oldPositionId, null, false);
        cache.addPositionWithoutOrder(destination, OmsType.NETTING);

        MutableOrder moved = replay(order);
        moved.setPositionId(destination.id());
        cache.replaceOrder(moved);

        assertThat(cache.positionId(clientOrderId)).isEqualTo(destination.id());
        assertThat(orderIds(cache.ordersForPosition(destination.id())))
                .containsExactly(clientOrderId);
        assertThat(cache.ordersForPosition(oldPositionId)).isEmpty();
        assertIndexConsistent();
    }

    @ParameterizedTest(name = "backedByFill = {0}")
    @ValueSource(booleans = {false, true})
    void replaceOrderMovesPositionIndexes(boolean backedByFill) {
        MutablePosition oldPosition = snapshotTestPosition();
        PositionId oldPositionId = oldPosition.id();
        PositionId newPositionId = new PositionId("P-DESTINATION");
        StrategyId destinationStrategyId = new StrategyId("DESTINATION-001");
        OrderFilled entry = oldPosition.events().getFirst();
        MutablePosition newPosition = new MutablePosition(audusdSim(), io.pumatrader.model.position
                .PositionTestKit.refill(entry).positionId(newPositionId)
                .clientOrderId("O-DESTINATION-ENTRY").tradeId("T-DESTINATION-ENTRY")
                .strategyId(destinationStrategyId.value()).build());
        ClientOrderId clientOrderId = backedByFill ? oldPosition.openingOrderId()
                : new ClientOrderId("O-MOVED");
        MutableOrder order = OrderTestKit.market().instrumentId(AUDUSD).clientOrderId(clientOrderId)
                .quantity("100000").build();
        order.setPositionId(oldPositionId);
        cache.addOrder(order, oldPositionId, null, false);
        cache.addPositionWithoutOrder(oldPosition, OmsType.NETTING);
        cache.addPositionWithoutOrder(newPosition, OmsType.NETTING);

        MutableOrder moved = replay(order);
        moved.setPositionId(newPositionId);
        cache.replaceOrder(moved);

        assertThat(cache.positionId(clientOrderId)).isEqualTo(newPositionId);
        assertThat(cache.positionForOrder(clientOrderId)).isSameAs(newPosition);
        assertThat(orderIds(cache.ordersForPosition(oldPositionId)))
                .isEqualTo(backedByFill ? Set.of(clientOrderId) : Set.of());
        assertThat(orderIds(cache.ordersForPosition(newPositionId)))
                .containsExactly(clientOrderId);
        assertThat(cache.strategyIdForPosition(newPositionId)).isEqualTo(destinationStrategyId);
        assertThat(cache.positionIds(QueryFilter.strategy(order.strategyId())))
                .containsExactly(oldPositionId);
    }

    @Test
    void replaceOrderOverwritesValue() {
        MutableOrder order = limit();
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);

        MutableOrder replacement = replay(order);
        replacement.setPositionId(new PositionId("P-REPLACED"));
        cache.replaceOrder(replacement);

        assertThat(cache.order(clientOrderId).positionId())
                .isEqualTo(new PositionId("P-REPLACED"));
    }

    @ParameterizedTest(name = "snapshotPositionId = {0}")
    @ValueSource(strings = {"", "P-SNAPSHOT"})
    void replaceOrderPreservesIndependentlyIndexedPosition(String snapshotPositionId) {
        MutableOrder order = market(OrderTestKit.CLIENT_ORDER_ID.value());
        order.setPositionId(snapshotPositionId.isEmpty() ? null
                : new PositionId(snapshotPositionId));
        ClientOrderId clientOrderId = order.clientOrderId();
        PositionId indexedPositionId = new PositionId("P-INDEXED");
        cache.addOrder(order, indexedPositionId, null, false);

        MutableOrder replacement = replay(order);
        replacement.setPositionId(order.positionId());
        cache.replaceOrder(replacement);

        assertThat(cache.positionId(clientOrderId)).isEqualTo(indexedPositionId);
        assertThat(orderIds(cache.ordersForPosition(indexedPositionId)))
                .containsExactly(clientOrderId);
    }

    @Test
    void replaceOrderRejectsReverseVenueIdConflictBeforeCommit() {
        MutableOrder order = limit("O-CLAIMANT");
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, null, null, false);
        ClientOrderId ownerId = new ClientOrderId("O-OWNER");
        VenueOrderId venueOrderId = new VenueOrderId("V-OWNED");
        cache.addVenueOrderId(ownerId, venueOrderId, false);
        MutableOrder replacement = replay(order);
        submit(replacement, SIM_001);
        accept(replacement, SIM_001, venueOrderId);

        assertThatThrownBy(() -> cache.replaceOrder(replacement))
                .isInstanceOf(VenueOrderIdOwnershipException.class);

        assertThat(cache.order(clientOrderId)).isSameAs(order);
        assertThat(order.status()).isEqualTo(OrderStatus.INITIALIZED);
        assertThat(cache.clientOrderId(venueOrderId)).isEqualTo(ownerId);
        assertThat(cache.venueOrderId(clientOrderId)).isNull();
    }

    @Test
    void replaceOrderWithTheCachedInstanceMovesItsPositionLink() {
        // The cache holds live instances, so a caller may change the cached order and pass it back.
        MutablePosition destination = snapshotTestPosition();
        MutableOrder order = market("O-MOVED");
        ClientOrderId clientOrderId = order.clientOrderId();
        cache.addOrder(order, new PositionId("P-UNCACHED"), null, false);
        cache.addPositionWithoutOrder(destination, OmsType.NETTING);

        order.setPositionId(destination.id());
        cache.replaceOrder(order);

        assertThat(cache.positionId(clientOrderId)).isEqualTo(destination.id());
        assertThat(cache.ordersForPosition(new PositionId("P-UNCACHED"))).isEmpty();
        assertIndexConsistent();
    }
}
