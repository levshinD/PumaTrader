// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.CloseOptions;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.List;

/** Rests, changes and cancels limit orders that expire, and trades at market on a timer. */
final class MakerStrategy extends Strategy {

    private static final long SECOND_NS = 1_000_000_000L;

    private final List<InstrumentId> instruments;
    private int quotes;
    private int timers;

    MakerStrategy(List<InstrumentId> instruments) {
        super(StrategyConfig.builder().strategyId(new StrategyId("MAKER-001"))
                .manageGtdExpiry(true).manageStop(true).logEvents(true).logCommands(true).build());
        this.instruments = instruments;
    }

    @Override
    protected void onStart() {
        instruments.forEach(id -> subscribeInstrument(id, null, null));
        instruments.forEach(id -> subscribeQuotes(id, null, null));
        clock().setTimerNs("trade", 30 * SECOND_NS);
    }

    @Override
    protected void onStop() {
        clock().cancelTimer("trade");
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        quotes++;
        if (quotes % 3 == 0) {
            rest(quote, quotes % 2 == 0 ? OrderSide.BUY : OrderSide.SELL);
        }
        List<Order> open = cache().ordersOpen(QueryFilter.strategy(strategyId()), null).stream()
                .filter(order -> !order.isPendingCancel() && !order.isPendingUpdate()).toList();
        if (open.isEmpty()) {
            return;
        }
        Order order = open.getFirst();
        if (quotes % 7 == 0) {
            Price price = order.price();
            modifyOrder(order.clientOrderId(), order.quantity().add(order.quantity()), price,
                    null);
        } else if (quotes % 11 == 0) {
            cancelOrder(order.clientOrderId());
        } else if (quotes % 29 == 0) {
            cancelOrders(open.stream().filter(o -> o.instrumentId().equals(order.instrumentId()))
                    .map(Order::clientOrderId).toList(), null, null);
        }
    }

    private void rest(QuoteTick quote, OrderSide side) {
        Instrument instrument = cache().tryInstrument(quote.instrumentId());
        Price away = Price.fromRaw(instrument.priceIncrement().raw() * 8,
                instrument.pricePrecision());
        Price price = side == OrderSide.BUY ? quote.bidPrice().subtract(away)
                : quote.askPrice().add(away);
        submitOrder(orderFactory().limit(instrument.id(), side, lots(instrument, 10), price)
                .timeInForce(TimeInForce.GTD).expireTime(clock().timestampNs() + 20 * SECOND_NS)
                .postOnly(true).tags(List.of("MAKER")).build());
    }

    @Override
    protected void onTimeEvent(TimeEvent event) {
        if (!event.name().equals("trade")) {
            return;
        }
        InstrumentId id = instruments.get(timers++ % instruments.size());
        if (timers % 4 == 0) {
            closeAllPositions(id, null, CloseOptions.DEFAULT);
        } else {
            submitOrder(orderFactory().market(id, OrderSide.BUY,
                    lots(cache().tryInstrument(id), 7)).build());
        }
    }

    static Quantity lots(Instrument instrument, long count) {
        return Quantity.fromRaw(instrument.sizeIncrement().raw() * count,
                instrument.sizePrecision());
    }
}
