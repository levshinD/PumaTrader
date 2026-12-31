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

import static io.pumatrader.common.cache.CacheOrderStubs.assertPositionsApisConsistent;
import static io.pumatrader.common.cache.CacheOrderStubs.audusdSim;
import static io.pumatrader.common.cache.CacheOrderStubs.closedPositionInCache;
import static io.pumatrader.common.cache.CacheOrderStubs.filled;
import static io.pumatrader.common.cache.CacheOrderStubs.market;
import static io.pumatrader.common.cache.CacheOrderStubs.pair;
import static io.pumatrader.common.cache.CacheOrderStubs.position;
import static io.pumatrader.common.cache.CacheOrderStubs.snapshotTestPosition;
import static io.pumatrader.model.position.PositionTestKit.spec;
import static io.pumatrader.model.position.PositionTestKit.state;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.position.PositionTestKit;
import io.pumatrader.model.types.Quantity;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's cache tests for positions (the list is in {@code docs/specs/cache.md}).
 *
 * <p>Upstream builds closed positions by setting {@code position.side = Flat} on a clone; a Java
 * position's side follows its fills, so these tests close the position with an opposite fill.
 */
class CachePositionsTest {

    private final Cache cache = new Cache();

    /** A position opened and then flattened by two one-lot fills. */
    private static MutablePosition closedPosition(Instrument instrument, String positionId) {
        MutablePosition position =
                position(instrument, OrderSide.BUY, "1", "T-" + positionId + "-1",
                positionId, "1.00");
        Order close = market(instrument, OrderSide.SELL, "1");
        position.apply(filled(close, instrument).tradeId("T-" + positionId + "-2")
                .positionId(positionId).lastPx("1.00").build());
        assertThat(position.isClosed()).isTrue();
        return position;
    }

    @ParameterizedTest(name = "{0}, netting ID {1}, orderless {3}")
    @CsvSource({
        "UNSPECIFIED, true, NETTING, false",
        "UNSPECIFIED, true, NETTING, true",
        "HEDGING, true, HEDGING, false",
        "HEDGING, true, HEDGING, true",
        "UNSPECIFIED, false, UNSPECIFIED, false",
        "UNSPECIFIED, false, UNSPECIFIED, true",
    })
    void addPositionResolvesUnspecifiedOms(OmsType omsType, boolean canonicalId,
            OmsType expected, boolean orderless) {
        MutablePosition position = snapshotTestPosition();
        if (canonicalId) {
            CryptoPerpetual instrument = audusdSim();
            String id = instrument.id() + "-" + OrderTestKit.STRATEGY_ID;
            position = position(instrument, OrderSide.BUY, "100000", "T-1", id, "1.00000");
        }

        if (orderless) {
            cache.addPositionWithoutOrder(position, omsType);
        } else {
            cache.addPosition(position, omsType);
        }

        assertThat(cache.omsType(position.id())).isEqualTo(expected);
        assertThat(cache.get("position_oms:" + position.id()))
                .isEqualTo(("\"" + expected.name() + "\"").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void addPositionWithNonAsciiSymbol() {
        InstrumentId id = InstrumentId.parse("\u9f99\u867eUSDT-PERP.BINANCE");
        CryptoPerpetual instrument = PositionTestKit.cryptoPerpetualEthusdt().toBuilder()
                .instrumentId(id).rawSymbol(new Symbol(id.symbol().value())).build();
        cache.addInstrument(instrument);
        PositionId positionId = new PositionId(id + "-S-001");
        MutablePosition position =
                new MutablePosition(instrument, filled(market(instrument, OrderSide.BUY,
                "1"), instrument).tradeId("T-OPEN-1").positionId(positionId.value())
                .lastPx("1.00").ts(1_000_000_000L).build());

        cache.addPosition(position, OmsType.NETTING);

        assertThat(cache.position(positionId)).isSameAs(position);
    }

    @Test
    void omsTypeReturnsActualPositionOms() {
        MutablePosition position = snapshotTestPosition();

        cache.addPosition(position, OmsType.HEDGING);

        assertThat(cache.omsType(position.id())).isEqualTo(OmsType.HEDGING);
    }

    @Test
    void positionFiltersWithStateAndSide() {
        Venue venueA = new Venue("VENUE-A");
        Venue venueB = new Venue("VENUE-B");
        CryptoPerpetual instrA = pair("PAIR-1.VENUE-A");
        CryptoPerpetual instrB = pair("PAIR-1.VENUE-B");
        MutablePosition posALong =
                new MutablePosition(instrA, filled(market(instrA, OrderSide.BUY, "1"),
                instrA).positionId("POS-A").commission("0 EUR").build());
        assertThat(posALong.side()).isEqualTo(PositionSide.LONG);
        MutablePosition posBShort =
                new MutablePosition(instrB, filled(market(instrB, OrderSide.SELL, "1"),
                instrB).positionId("POS-B").commission("0 EUR").build());
        assertThat(posBShort.side()).isEqualTo(PositionSide.SHORT);
        MutablePosition posAClosed = closedPosition(instrA, "POS-A-CLOSED");

        cache.addPosition(posALong, OmsType.NETTING);
        cache.addPosition(posBShort, OmsType.NETTING);
        cache.addPosition(posAClosed, OmsType.NETTING);

        QueryFilter a = QueryFilter.venue(venueA);
        assertThat(cache.positionOpenIds(a)).containsExactly(posALong.id());
        assertThat(cache.positionOpenIds(QueryFilter.venue(venueB)))
                .containsExactly(posBShort.id());
        assertThat(cache.positionClosedIds(QueryFilter.ALL)).containsExactly(posAClosed.id());
        assertThat(cache.positionClosedIds(a)).containsExactly(posAClosed.id());
        assertThat(cache.positionClosedIds(QueryFilter.venue(venueB))).isEmpty();
        assertThat(cache.position(posALong.id()).side()).isEqualTo(PositionSide.LONG);
        assertThat(cache.position(posBShort.id()).side()).isEqualTo(PositionSide.SHORT);
        assertThat(cache.position(posAClosed.id()).side()).isEqualTo(PositionSide.FLAT);

        assertThat(cache.positionsOpenCount(QueryFilter.ALL, null)).isEqualTo(2);
        assertThat(cache.positionsOpenCount(a, null)).isEqualTo(1);
        assertThat(cache.positionsTotalCount(QueryFilter.ALL, null)).isEqualTo(3);
        assertThat(cache.positionsClosedCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.positionsOpenCount(QueryFilter.ALL, PositionSide.LONG)).isEqualTo(1);
        assertThat(cache.positionsOpenCount(QueryFilter.ALL, PositionSide.SHORT)).isEqualTo(1);
        assertThat(cache.positionsOpenCount(QueryFilter.ALL, PositionSide.FLAT)).isZero();
        assertThat(cache.positionsClosedCount(QueryFilter.ALL, PositionSide.FLAT)).isEqualTo(1);
        assertThat(cache.positionsTotalCount(QueryFilter.ALL, PositionSide.LONG)).isEqualTo(1);
        assertThat(cache.positionsTotalCount(QueryFilter.ALL, PositionSide.SHORT)).isEqualTo(1);
        assertThat(cache.positionsTotalCount(QueryFilter.ALL, PositionSide.FLAT)).isEqualTo(1);
        assertThat(cache.hasPositionsOpen(QueryFilter.ALL, PositionSide.LONG)).isTrue();
        assertThat(cache.hasPositionsOpen(QueryFilter.ALL, PositionSide.SHORT)).isTrue();
        assertThat(cache.hasPositionsOpen(QueryFilter.ALL, PositionSide.FLAT)).isFalse();
        assertThat(cache.hasPositionsClosed(QueryFilter.ALL, PositionSide.FLAT)).isTrue();
        assertThat(cache.hasPositions(QueryFilter.ALL, PositionSide.LONG)).isTrue();
        assertThat(cache.hasPositions(QueryFilter.ALL, PositionSide.SHORT)).isTrue();
        assertThat(cache.hasPositions(QueryFilter.ALL, PositionSide.FLAT)).isTrue();
        assertThat(cache.positionsOpenCount(a, PositionSide.LONG)).isEqualTo(1);
        assertThat(cache.positionsOpenCount(a, PositionSide.SHORT)).isZero();
        assertThat(cache.hasPositionsOpen(a, PositionSide.LONG)).isTrue();
        assertThat(cache.hasPositionsOpen(a, PositionSide.SHORT)).isFalse();

        QueryFilter unknown = QueryFilter.venue(new Venue("OTHER"));
        assertThat(cache.positionOpenIds(unknown)).isEmpty();
        assertThat(cache.positionsOpenCount(unknown, null)).isZero();
    }

    @Test
    void positionFlipNettingModeCleansUpClosedIndex() {
        CryptoPerpetual instrument = audusdSim();
        Order order1 = market(instrument, OrderSide.BUY, "100000");
        MutablePosition position =
                new MutablePosition(instrument, filled(order1, instrument).tradeId("T-1")
                .positionId("P-1").lastPx("1.00000").ts(1_000_000_000L).build());
        PositionId positionId = position.id();
        cache.addPosition(position, OmsType.NETTING);
        assertThat(position.isLong()).isTrue();
        assertThat(cache.isPositionOpen(positionId)).isTrue();
        assertThat(cache.isPositionClosed(positionId)).isFalse();

        Order order2 = market(instrument, OrderSide.SELL, "100000");
        position.apply(filled(order2, instrument).tradeId("T-2").positionId("P-1")
                .lastPx("1.00010").ts(2_000_000_000L).build());
        cache.updatePosition(position);

        assertThat(position.side()).isEqualTo(PositionSide.FLAT);
        assertThat(cache.isPositionClosed(positionId)).isTrue();
        assertThat(cache.isPositionOpen(positionId)).isFalse();

        // Upstream snapshots the closed position here; snapshots arrive in phase 3.
        Order order3 = market(instrument, OrderSide.BUY, "50000");
        MutablePosition reopened =
                new MutablePosition(instrument, filled(order3, instrument).tradeId("T-3")
                .positionId("P-1").lastPx("1.00020").ts(3_000_000_000L).build());
        assertThat(reopened.id()).isEqualTo(positionId);

        cache.addPosition(reopened, OmsType.NETTING);

        assertThat(reopened.isLong()).isTrue();
        assertThat(cache.isPositionOpen(positionId)).isTrue();
        assertThat(cache.isPositionClosed(positionId)).isFalse();
        assertThat(cache.positionsTotalCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.positionsOpenCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.positionsClosedCount(QueryFilter.ALL, null)).isZero();
        Position cached = cache.position(positionId);
        assertThat(cached.side()).isEqualTo(PositionSide.LONG);
        assertThat(cached.quantity()).isEqualTo(Quantity.of(50_000));
        assertThat(cached.eventCount()).isEqualTo(1);
    }

    @Test
    void positionIdsFiltering() {
        Venue venueA = new Venue("VENUE-A");
        CryptoPerpetual instrA0 = pair("PAIR-0.VENUE-A");
        CryptoPerpetual instrB0 = pair("PAIR-0.VENUE-B");
        MutablePosition posA =
                new MutablePosition(instrA0, filled(market(instrA0, OrderSide.BUY, "1"),
                instrA0).positionId("POS-A").build());
        MutablePosition posB =
                new MutablePosition(instrB0, filled(market(instrB0, OrderSide.BUY, "1"),
                instrB0).positionId("POS-B").build());
        MutablePosition posClosed = closedPosition(instrA0, "POS-C");

        cache.addPosition(posA, OmsType.NETTING);
        cache.addPosition(posB, OmsType.NETTING);
        cache.addPosition(posClosed, OmsType.NETTING);

        assertThat(cache.positionIds(QueryFilter.ALL)).hasSize(3);
        assertThat(cache.positionIds(QueryFilter.venue(venueA))).hasSize(2);
        assertThat(cache.positionIds(QueryFilter.venue(venueA).andInstrument(instrA0.id())))
                .hasSize(2);
        assertThat(cache.positionOpenIds(QueryFilter.ALL)).contains(posA.id());
    }

    @Test
    void positionWhenEmpty() {
        PositionId positionId = new PositionId("1");

        assertThat(cache.position(positionId)).isNull();
        assertThat(cache.positionExists(positionId)).isFalse();
    }

    @Test
    void positionWhenSome() {
        CryptoPerpetual instrument = audusdSim();
        Order order = market(instrument, OrderSide.BUY, "100000");
        MutablePosition position = new MutablePosition(instrument, filled(order, instrument)
                .positionId("P-123456").build());

        cache.addPosition(position, OmsType.NETTING);

        assertThat(cache.position(position.id())).isSameAs(position);
        assertThat(cache.positionExists(position.id())).isTrue();
        assertThat(cache.positionId(order.clientOrderId())).isEqualTo(position.id());
        assertThat(cache.positionsOpen(QueryFilter.ALL, null)).containsExactly(position);
        assertThat(cache.positionsClosed(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.positionsOpenCount(QueryFilter.ALL, null)).isEqualTo(1);
        assertThat(cache.positionsClosedCount(QueryFilter.ALL, null)).isZero();
    }

    @Test
    void tryPositionWhenEmpty() {
        // Upstream's PositionLookupError: "{POSITION_NOT_FOUND}: {id}".
        assertThatThrownBy(() -> cache.tryPosition(new PositionId("P-MISSING")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("position not found in cache: P-MISSING");
    }

    @Test
    void tryPositionWhenSome() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, filled(market(instrument, OrderSide.BUY,
                "100000"), instrument).positionId("P-123456").build());
        cache.addPosition(position, OmsType.NETTING);

        assertThat(cache.tryPosition(position.id())).isSameAs(position);
    }

    @Test
    void positionsQueryApisAreConsistent() {
        CryptoPerpetual instrA = pair("PAIR-1.VENUE-A");
        CryptoPerpetual instrB = pair("PAIR-1.VENUE-B");
        MutablePosition posA =
                new MutablePosition(instrA, filled(market(instrA, OrderSide.BUY, "1"), instrA)
                .positionId("POS-A").build());
        MutablePosition posB =
                new MutablePosition(instrB, filled(market(instrB, OrderSide.SELL, "1"), instrB)
                .positionId("POS-B").build());
        MutablePosition posAClosed = closedPosition(instrA, "POS-A-CLOSED");
        cache.addPosition(posA, OmsType.NETTING);
        cache.addPosition(posB, OmsType.NETTING);
        cache.addPosition(posAClosed, OmsType.NETTING);
        cache.updatePosition(posAClosed);

        for (QueryFilter filter : List.of(
                QueryFilter.ALL,
                QueryFilter.venue(new Venue("VENUE-A")),
                QueryFilter.venue(new Venue("VENUE-B")),
                QueryFilter.venue(new Venue("VENUE-A")).andInstrument(posA.instrumentId()),
                QueryFilter.instrument(posB.instrumentId()))) {
            assertPositionsApisConsistent(cache, filter);
        }
    }

    @Test
    void replacePositionMovesNettingAccountIndex() {
        // Upstream's replace_position(position, NETTING, true, false) is add_position_inner with
        // no replay state carried, which addPosition is; carrying replay state is phase 3.
        CryptoPerpetual instrument = audusdSim();
        String nettingId = instrument.id() + "-" + OrderTestKit.STRATEGY_ID;
        PositionId positionId = closedPositionInCache(cache, instrument, nettingId);
        AccountId oldAccountId = cache.position(positionId).accountId();
        AccountId newAccountId = new AccountId("SIM-REOPEN");
        MutablePosition other = snapshotTestPosition();
        cache.addPositionWithoutOrder(other, OmsType.HEDGING);
        Order order = OrderTestKit.market().instrumentId(instrument.id())
                .clientOrderId("O-REOPEN").side(OrderSide.BUY).quantity("100000").build();
        MutablePosition reopened = new MutablePosition(instrument, OrderTestKit.fill(order)
                .positionId(nettingId).account(newAccountId.value()).tradeId("T-REOPEN")
                .ts(3_000_000_000L).build());

        cache.addPosition(reopened, OmsType.NETTING);

        assertThat(cache.position(positionId).accountId()).isEqualTo(newAccountId);
        assertThat(cache.omsType(positionId)).isEqualTo(OmsType.NETTING);
        assertThat(cache.positionIds(QueryFilter.account(oldAccountId)))
                .containsExactly(other.id());
        assertThat(cache.positionOpenIds(QueryFilter.account(oldAccountId)))
                .containsExactly(other.id());
        assertThat(cache.positionIds(QueryFilter.account(newAccountId)))
                .containsExactly(positionId);
        assertThat(cache.positionOpenIds(QueryFilter.account(newAccountId)))
                .containsExactly(positionId);
        assertThat(cache.positionClosedIds(QueryFilter.ALL)).isEmpty();
    }

    // -- updatePositionFromFill ------------------------------------------------------------------

    private static OrderFilled inPlaceFill(OrderSide side, Quantity lastQty,
            @Nullable String positionId) {
        return spec(audusdSim())
                .clientOrderId("O-IN-PLACE-UPDATE")
                .tradeId("T-IN-PLACE-UPDATE")
                .side(side)
                .lastQty(lastQty)
                .lastPx("1.00010")
                .liquiditySide(LiquiditySide.MAKER)
                .positionId(positionId)
                .commission("2 USD")
                .eventId(OrderTestKit.uuid(7))
                .build();
    }

    @ParameterizedTest(name = "{0} {1}, closes {2}, without position ID {3}")
    @CsvSource({
        "BUY, 25000, false, false",
        "BUY, 25000, false, true",
        "SELL, 100000, true, false",
        "SELL, 100000, true, true",
    })
    void updatePositionFromFillAppliesToCanonicalState(OrderSide side, long lastQty,
            boolean expectedClosed, boolean missingPositionId) {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled opening = spec(instrument)
                .clientOrderId("O-IN-PLACE-OPEN")
                .tradeId("T-IN-PLACE-OPEN")
                .positionId("P-IN-PLACE")
                .lastPx("1.00000")
                .liquiditySide(LiquiditySide.MAKER)
                .commission("1 USD")
                .build();
        MutablePosition position = new MutablePosition(instrument, opening);
        PositionId positionId = position.id();
        cache.addPosition(position, OmsType.NETTING);
        MutablePosition expected = new MutablePosition(instrument, opening);
        expected.apply(inPlaceFill(side, Quantity.of(lastQty), "P-IN-PLACE"));

        Position result = cache.updatePositionFromFill(positionId, inPlaceFill(side,
                Quantity.of(lastQty), missingPositionId ? null : "P-IN-PLACE"));

        Position cached = cache.position(positionId);
        // Upstream returns a summary without events and checks the vectors were reused in place;
        // the Java cache applies the fill to the cached instance and returns it.
        assertThat(result).isSameAs(cached).isSameAs(position);
        assertThat(state(cached)).isEqualTo(state(expected));
        assertThat(cached.isClosed()).isEqualTo(expectedClosed);
        assertThat(cache.isPositionClosed(positionId)).isEqualTo(expectedClosed);
        assertThat(cache.isPositionOpen(positionId)).isEqualTo(!expectedClosed);
    }

    @Test
    void updatePositionFromFillDuplicateLeavesCanonicalStateUnchanged() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled fill = spec(instrument)
                .clientOrderId("O-IN-PLACE-DUPLICATE")
                .tradeId("T-IN-PLACE-DUPLICATE")
                .lastPx("1.0")
                .liquiditySide(LiquiditySide.MAKER)
                .positionId("P-IN-PLACE-DUPLICATE")
                .commission("2 USD")
                .build();
        MutablePosition position = new MutablePosition(instrument, fill);
        cache.addPosition(position, OmsType.NETTING);
        List<Object> before = state(position);

        Position result = cache.updatePositionFromFill(position.id(), fill);

        // Upstream also checks nothing reached the database (phase 3) and that
        // update_position_from_fill_if_applied reports no change.
        assertThat(result).isSameAs(position);
        assertThat(state(cache.position(position.id()))).isEqualTo(before);
        assertThat(cache.isPositionOpen(position.id())).isTrue();
        assertThat(cache.isPositionClosed(position.id())).isFalse();
    }

    @Test
    void updatePositionFromFillRefusesUnknownPosition() {
        PositionId positionId = new PositionId("P-IN-PLACE-UNKNOWN");
        OrderFilled fill = spec(audusdSim())
                .clientOrderId("O-IN-PLACE-UNKNOWN")
                .tradeId("T-IN-PLACE-UNKNOWN")
                .lastPx("1.0")
                .liquiditySide(LiquiditySide.MAKER)
                .positionId(positionId)
                .commission("2 USD")
                .build();

        assertThatThrownBy(() -> cache.updatePositionFromFill(positionId, fill))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot update position " + positionId + ": not found in cache");
        assertThat(cache.positions(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.index.positionsOpen).isEmpty();
        assertThat(cache.index.positionsClosed).isEmpty();
    }

    @Test
    void updatePositionFromFillRejectionPreservesCanonicalState() {
        CryptoPerpetual instrument = audusdSim();
        OrderFilled opening = spec(instrument).positionId("P-REJECT-FILL").build();
        MutablePosition position = new MutablePosition(instrument, opening);
        cache.addPosition(position, OmsType.NETTING);
        List<Object> before = state(position);
        OrderFilled invalid = PositionTestKit.refill(opening).clientOrderId("O-DUPLICATE-OTHER")
                .build();

        assertThatThrownBy(() -> cache.updatePositionFromFill(position.id(), invalid))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`fill.trade_id` already contained in `trade_ids`");
        assertThat(state(cache.position(position.id()))).isEqualTo(before);
        assertThat(cache.isPositionOpen(position.id())).isTrue();
        assertThat(cache.isPositionClosed(position.id())).isFalse();
    }

    // -- updatePosition --------------------------------------------------------------------------

    @Test
    void updatePositionMovesHeldPositionToClosedIndex() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, filled(market(instrument, OrderSide.BUY,
                "100000"), instrument).positionId("P-HELD-UPDATE").build());
        PositionId positionId = position.id();
        cache.addPosition(position, OmsType.NETTING);
        Order close = OrderTestKit.market().instrumentId(instrument.id()).side(OrderSide.SELL)
                .quantity("100000").clientOrderId("O-19700101-000000-001-001-3").build();
        position.apply(filled(close, instrument).tradeId("T-HELD-UPDATE-CLOSE")
                .positionId("P-HELD-UPDATE").build());

        cache.updatePosition(position);

        assertThat(cache.position(positionId).isClosed()).isTrue();
        assertThat(cache.index.positionsOpen).doesNotContain(positionId);
        assertThat(cache.index.positionsClosed).contains(positionId);
    }

    @Test
    void updatePositionRefusesNeverAddedPosition() {
        CryptoPerpetual instrument = audusdSim();
        MutablePosition position =
                new MutablePosition(instrument, filled(market(instrument, OrderSide.BUY,
                "100000"), instrument).positionId("P-NEVER-ADDED").build());

        assertThatThrownBy(() -> cache.updatePosition(position))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot update position P-NEVER-ADDED: not found in cache");
        assertThat(cache.positions(QueryFilter.ALL, null)).isEmpty();
        assertThat(cache.index.positions).isEmpty();
        assertThat(cache.index.positionsOpen).isEmpty();
        assertThat(cache.index.positionsClosed).isEmpty();
        assertThat(IndexInvariants.violations(cache)).isEmpty();
    }
}
