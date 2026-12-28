// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import java.util.ArrayList;
import java.util.List;

/** Upstream's {@code TestDataActor}: records everything its hooks receive. */
class TestDataActor extends DataActor {

    final List<TimeEvent> receivedTimeEvents = new ArrayList<>();
    final List<QuoteTick> receivedQuotes = new ArrayList<>();
    final List<TradeTick> receivedTrades = new ArrayList<>();
    final List<Bar> receivedBars = new ArrayList<>();
    final List<MarkPriceUpdate> receivedMarkPrices = new ArrayList<>();
    final List<IndexPriceUpdate> receivedIndexPrices = new ArrayList<>();
    final List<FundingRateUpdate> receivedFundingRates = new ArrayList<>();
    final List<Instrument> receivedInstruments = new ArrayList<>();

    TestDataActor() {
        super();
    }

    TestDataActor(DataActorConfig config) {
        super(config);
    }

    /** The registered clock, as upstream's {@code actor.clock()}. */
    Clock actorClock() {
        return clock();
    }

    /** The registered cache, as upstream's {@code actor.cache()}. */
    Cache actorCache() {
        return cache();
    }

    TraderId actorTraderId() {
        return traderId();
    }

    @Override
    protected void onStart() {}

    @Override
    protected void onStop() {}

    @Override
    protected void onReset() {}

    @Override
    protected void onTimeEvent(TimeEvent event) {
        receivedTimeEvents.add(event);
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        receivedQuotes.add(quote);
    }

    @Override
    protected void onTrade(TradeTick trade) {
        receivedTrades.add(trade);
    }

    @Override
    protected void onBar(Bar bar) {
        receivedBars.add(bar);
    }

    @Override
    protected void onMarkPrice(MarkPriceUpdate markPrice) {
        receivedMarkPrices.add(markPrice);
    }

    @Override
    protected void onIndexPrice(IndexPriceUpdate indexPrice) {
        receivedIndexPrices.add(indexPrice);
    }

    @Override
    protected void onFundingRate(FundingRateUpdate fundingRate) {
        receivedFundingRates.add(fundingRate);
    }

    @Override
    protected void onInstrument(Instrument instrument) {
        receivedInstruments.add(instrument);
    }
}
