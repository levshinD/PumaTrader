// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.BTC;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.core.Decimal;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;

/** Caches for {@code test_cache.py}. */
public final class CacheStub {

    private CacheStub() {}

    public static Cache empty() {
        return new EngineFixture().cache;
    }

    /** Two of each kind of data, an open order, a filled one, and its position. */
    public static Cache filled() {
        Cache cache = empty();
        CryptoPerpetual instrument = PythonSessionTest.perpetual();
        cache.addInstrument(instrument);
        BarType bars = BarType.parse(BTC + "-1-MINUTE-LAST-EXTERNAL");
        for (int i = 1; i <= 2; i++) {
            Price price = Price.parse(i + ".0");
            cache.addQuote(EngineFixture.quoteOf(i + ".0", i + ".5", i));
            cache.addTrade(new TradeTick(BTC, price, Quantity.of(1), AggressorSide.BUY,
                    new TradeId("T-" + i), i, i));
            cache.addBar(new Bar(bars, price, price, price, price, Quantity.of(1), i, i));
            cache.addMarkPrice(new MarkPriceUpdate(BTC, price, i, i));
            cache.addIndexPrice(new IndexPriceUpdate(BTC, price, i, i));
            cache.addFundingRate(new FundingRateUpdate(BTC, Decimal.parse("0.00" + i), null, null,
                    i, i));
        }
        add(cache, "OPEN", OrderSide.SELL);
        MutableOrder filled = add(cache, "FILLED", OrderSide.BUY);
        OrderFilled fill = OrderTestKit.fill(filled).account("DERIBIT-001").positionId("P-1")
                .venueOrderId("V-FILLED").lastPx(Price.parse("2.0")).currency(Currency.BTC)
                .build();
        cache.updateOrder(fill);
        cache.addPosition(new MutablePosition(instrument, fill), OmsType.NETTING);
        cache.addOrderList(OrderList.fromOrders(List.of(filled), 1));
        return cache;
    }

    /** One of each event. */
    public static List<Object> events() {
        List<Object> events = new ArrayList<>(
                TestEvents.everyOrderEvent(OrderTestKit.STRATEGY_ID));
        events.addAll(TestEvents.everyPositionEvent(OrderTestKit.STRATEGY_ID));
        return events;
    }

    /** One of each instrument type. */
    public static List<Instrument> instruments() {
        return List.of(InstrumentStubs.linearBtcusdt(), InstrumentStubs.cryptoFutureBtcusdt(),
                InstrumentStubs.cryptoOptionBtcDeribit());
    }

    private static MutableOrder add(Cache cache, String name, OrderSide side) {
        MutableOrder order = (MutableOrder) OrderTestKit.limit().instrumentId(BTC)
                .clientOrderId("O-" + name).orderListId(new OrderListId("OL-" + name))
                .side(side).quantity("10").price("2.0").build();
        cache.addOrder(order, null, null, false);
        var event = OrderTestKit.event(order).account("DERIBIT-001").venueOrderId("V-" + name);
        cache.updateOrder(event.submitted());
        cache.updateOrder(event.accepted());
        return order;
    }
}
