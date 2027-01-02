// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import static io.pumatrader.testkit.replay.MakerStrategy.lots;

import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Price;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.List;

/** Sends brackets on a timer and stop orders on quotes, and acts inside its position hooks. */
final class BracketStrategy extends Strategy {

    private static final long SECOND_NS = 1_000_000_000L;

    private final List<InstrumentId> instruments;
    private int quotes;
    private int timers;
    private int opened;

    BracketStrategy(List<InstrumentId> instruments) {
        super(StrategyConfig.builder().strategyId(new StrategyId("BRACKET-002"))
                .manageStop(true).logEvents(true).logCommands(true).build());
        this.instruments = instruments;
    }

    @Override
    protected void onStart() {
        instruments.forEach(id -> subscribeQuotes(id, null, null));
        // The same period as the maker's timer, so the two fire at the same time.
        clock().setTimerNs("bracket", 30 * SECOND_NS);
    }

    @Override
    protected void onStop() {
        clock().cancelTimer("bracket");
    }

    @Override
    protected void onTimeEvent(TimeEvent event) {
        InstrumentId id = instruments.get(timers++ % instruments.size());
        QuoteTick quote = cache().quote(id);
        if (!event.name().equals("bracket") || quote == null) {
            return;
        }
        Instrument instrument = cache().tryInstrument(id);
        submitOrderList(orderFactory().bracket(id, OrderSide.BUY, lots(instrument, 20))
                .slTriggerPrice(quote.bidPrice().subtract(ticks(instrument, 15)))
                .tpPrice(quote.askPrice().add(ticks(instrument, 15))).build());
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        quotes++;
        Instrument instrument = cache().tryInstrument(quote.instrumentId());
        Price trigger = quote.askPrice().add(ticks(instrument, 6));
        if (quotes % 13 == 0) {
            submitOrder(orderFactory().stopMarket(instrument.id(), OrderSide.BUY,
                    lots(instrument, 5), trigger).build());
        } else if (quotes % 17 == 0) {
            submitOrder(orderFactory().stopLimit(instrument.id(), OrderSide.BUY,
                    lots(instrument, 5), trigger.add(ticks(instrument, 1)), trigger).build());
        } else if (quotes % 41 == 0) {
            cancelAllOrders(instrument.id(), null, null, false, null);
        }
    }

    @Override
    protected void onPositionOpened(PositionOpened event) {
        if (++opened % 3 == 0) {
            closePosition(cache().tryPosition(event.positionId()));
        }
    }

    @Override
    protected void onPositionClosed(PositionClosed event) {
        log().info("Closed " + event.positionId() + " for " + event.realizedPnl());
    }

    private static Price ticks(Instrument instrument, long count) {
        return Price.fromRaw(instrument.priceIncrement().raw() * count,
                instrument.pricePrecision());
    }
}
