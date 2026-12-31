// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/position/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static io.pumatrader.model.position.PositionTestKit.audusdSim;
import static io.pumatrader.model.position.PositionTestKit.btcusdBybit;
import static io.pumatrader.model.position.PositionTestKit.money;
import static io.pumatrader.model.position.PositionTestKit.spec;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Upstream's tests of {@code PositionOpened}, {@code PositionChanged}, {@code PositionClosed} and
 * {@code PositionEvent} ({@code events/position/{opened,changed,closed,mod}.rs}). The tests that
 * only assign struct fields and read them back pin no behaviour and are not ported.
 */
class PositionEventsTest {

    private static final UUID4 EVENT_ID = UUID4.parse("2d89666b-1a1e-4a75-b193-4eb3b454c757");

    private static OrderFilled initialFill() {
        return spec().strategyId("EMA-CROSS").instrumentId("AUD/USD.SIM")
                .clientOrderId("O-19700101-000000-001-001-1").venueOrderId("1").tradeId("T-001")
                .lastQty("100").lastPx("0.8000").ts(1_000_000_000).tsInit(2_000_000_000)
                .positionId("P-001").commission(Money.of(2.0, Currency.USD)).build();
    }

    private static MutablePosition position() {
        return new MutablePosition(audusdSim(), initialFill());
    }

    @Test
    void openedCreate() {
        OrderFilled fill = initialFill();
        MutablePosition position = new MutablePosition(audusdSim(), fill);

        PositionOpened event = PositionOpened.create(position, fill, EVENT_ID, 3_000_000_000L);

        assertThat(event.traderId()).isEqualTo(position.traderId());
        assertThat(event.strategyId()).isEqualTo(position.strategyId());
        assertThat(event.instrumentId()).isEqualTo(position.instrumentId());
        assertThat(event.positionId()).isEqualTo(position.id());
        assertThat(event.accountId()).isEqualTo(position.accountId());
        assertThat(event.openingOrderId()).isEqualTo(position.openingOrderId());
        assertThat(event.entry()).isEqualTo(position.entry());
        assertThat(event.side()).isEqualTo(position.side());
        assertThat(event.signedQty()).isEqualTo(position.signedQty());
        assertThat(event.quantity()).isEqualTo(position.quantity());
        assertThat(event.lastQty()).isEqualTo(fill.lastQty());
        assertThat(event.lastPx()).isEqualTo(fill.lastPx());
        assertThat(event.currency()).isEqualTo(position.quoteCurrency());
        assertThat(event.avgPxOpen()).isEqualTo(position.avgPxOpen());
        assertThat(event.realizedPnl()).isEqualTo(position.realizedPnl());
        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.tsEvent()).isEqualTo(fill.tsEvent());
        assertThat(event.tsInit()).isEqualTo(3_000_000_000L);
    }

    @Test
    void openedRealizedPnlUsesSettlementCurrency() {
        OrderFilled fill = spec(btcusdBybit()).positionId("P-001").lastQty("100000")
                .lastPx("10500.0").currency(Currency.USD).commission("0.01 BTC").build();
        MutablePosition position = new MutablePosition(btcusdBybit(), fill);

        PositionOpened event = PositionOpened.create(position, fill, EVENT_ID, 0);

        assertThat(event.currency()).isEqualTo(Currency.USD);
        assertThat(event.realizedPnl()).isEqualTo(money("-0.01 BTC"));
    }

    @Test
    void changedCreate() {
        Position position = position();
        OrderFilled change = spec().strategyId("EMA-CROSS").instrumentId("AUD/USD.SIM")
                .clientOrderId("O-19700101-000000-001-001-2").venueOrderId("2").tradeId("T-002")
                .lastQty("50").lastPx("0.8050").ts(1_500_000_000).tsInit(2_500_000_000L)
                .positionId("P-001").commission(Money.of(1.0, Currency.USD)).build();

        PositionChanged event = PositionChanged.create(position, change, EVENT_ID,
                3_000_000_000L);

        assertThat(event.traderId()).isEqualTo(position.traderId());
        assertThat(event.strategyId()).isEqualTo(position.strategyId());
        assertThat(event.instrumentId()).isEqualTo(position.instrumentId());
        assertThat(event.positionId()).isEqualTo(position.id());
        assertThat(event.accountId()).isEqualTo(position.accountId());
        assertThat(event.openingOrderId()).isEqualTo(position.openingOrderId());
        assertThat(event.entry()).isEqualTo(position.entry());
        assertThat(event.side()).isEqualTo(position.side());
        assertThat(event.signedQty()).isEqualTo(position.signedQty());
        assertThat(event.quantity()).isEqualTo(position.quantity());
        assertThat(event.peakQuantity()).isEqualTo(position.peakQty());
        assertThat(event.lastQty()).isEqualTo(change.lastQty());
        assertThat(event.lastPx()).isEqualTo(change.lastPx());
        assertThat(event.currency()).isEqualTo(position.quoteCurrency());
        assertThat(event.avgPxOpen()).isEqualTo(position.avgPxOpen());
        assertThat(event.avgPxClose()).isEqualTo(position.avgPxClose());
        assertThat(event.realizedReturn()).isEqualTo(position.realizedReturn());
        assertThat(event.realizedPnl()).isEqualTo(position.realizedPnl());
        assertThat(event.unrealizedPnl()).isEqualTo(Money.zero(position.quoteCurrency()));
        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.tsOpened()).isEqualTo(position.tsOpened());
        assertThat(event.tsEvent()).isEqualTo(change.tsEvent());
        assertThat(event.tsInit()).isEqualTo(3_000_000_000L);
    }

    @Test
    void closedCreate() {
        Position position = position();
        OrderFilled closing = spec().strategyId("EMA-CROSS").instrumentId("EURUSD.SIM")
                .clientOrderId("O-19700101-000000-001-001-2").venueOrderId("2").tradeId("T-002")
                .side(OrderSide.SELL).lastQty("150").lastPx("1.0600").ts(4_600_000_000L)
                .tsInit(5_000_000_000L).positionId("P-001")
                .commission(Money.of(2.5, Currency.USD)).build();

        PositionClosed event = PositionClosed.create(position, closing, EVENT_ID, 6_000_000_000L);

        assertThat(event.traderId()).isEqualTo(position.traderId());
        assertThat(event.strategyId()).isEqualTo(position.strategyId());
        assertThat(event.instrumentId()).isEqualTo(position.instrumentId());
        assertThat(event.positionId()).isEqualTo(position.id());
        assertThat(event.accountId()).isEqualTo(position.accountId());
        assertThat(event.openingOrderId()).isEqualTo(position.openingOrderId());
        assertThat(event.closingOrderId()).isEqualTo(position.closingOrderId());
        assertThat(event.entry()).isEqualTo(position.entry());
        assertThat(event.side()).isEqualTo(position.side());
        assertThat(event.signedQty()).isEqualTo(position.signedQty());
        assertThat(event.quantity()).isEqualTo(position.quantity());
        assertThat(event.peakQuantity()).isEqualTo(position.peakQty());
        assertThat(event.lastQty()).isEqualTo(closing.lastQty());
        assertThat(event.lastPx()).isEqualTo(closing.lastPx());
        assertThat(event.currency()).isEqualTo(position.quoteCurrency());
        assertThat(event.avgPxOpen()).isEqualTo(position.avgPxOpen());
        assertThat(event.avgPxClose()).isEqualTo(position.avgPxClose());
        assertThat(event.realizedReturn()).isEqualTo(position.realizedReturn());
        assertThat(event.realizedPnl()).isEqualTo(position.realizedPnl());
        assertThat(event.unrealizedPnl()).isEqualTo(Money.zero(position.quoteCurrency()));
        assertThat(event.durationNs()).isEqualTo(position.durationNs());
        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.tsOpened()).isEqualTo(position.tsOpened());
        assertThat(event.tsClosed()).isEqualTo(position.tsClosed());
        assertThat(event.tsEvent()).isEqualTo(closing.tsEvent());
        assertThat(event.tsInit()).isEqualTo(6_000_000_000L);
    }

    /** A closed position's event carries the closing order, close time and duration. */
    @Test
    void closedCreateAfterClose() {
        MutablePosition position = position();
        OrderFilled closing = spec(audusdSim()).clientOrderId("O-CLOSE").tradeId("T-002")
                .side(OrderSide.SELL).lastQty("100").lastPx("0.8100").ts(4_000_000_000L)
                .positionId("P-001").commission("0 USD").build();
        position.apply(closing);

        PositionClosed event = PositionClosed.create(position, closing, EVENT_ID, 0);

        assertThat(event.side()).isEqualTo(PositionSide.FLAT);
        assertThat(event.closingOrderId()).isEqualTo(closing.clientOrderId());
        assertThat(event.tsClosed()).isEqualTo(4_000_000_000L);
        assertThat(event.durationNs()).isEqualTo(3_000_000_000L);
        assertThat(event.realizedPnl()).isEqualTo(money("-1.00 USD"));
    }

    @Test
    void eventsExposeInstrumentAndAccount() {
        Position position = position();
        OrderFilled fill = initialFill();
        List<PositionEvent> events = List.of(
                PositionOpened.create(position, fill, EVENT_ID, 0),
                PositionChanged.create(position, fill, EVENT_ID, 0),
                PositionClosed.create(position, fill, EVENT_ID, 0));

        for (PositionEvent event : events) {
            assertThat(event.instrumentId()).isEqualTo(InstrumentId.parse("AUD/USD.SIM"));
            assertThat(event.accountId()).isEqualTo(new AccountId("SIM-001"));
        }
    }

    @Test
    void eventVariantsMatchExhaustively() {
        Position position = position();
        OrderFilled fill = initialFill();
        List<PositionEvent> events = List.of(
                PositionOpened.create(position, fill, EVENT_ID, 0),
                PositionChanged.create(position, fill, EVENT_ID, 0),
                PositionClosed.create(position, fill, EVENT_ID, 0));

        List<String> kinds = events.stream().map(event -> switch (event) {
            case PositionOpened opened -> "opened";
            case PositionChanged changed -> "changed";
            case PositionClosed closed -> "closed";
        }).toList();

        assertThat(kinds).containsExactly("opened", "changed", "closed");
    }
}
