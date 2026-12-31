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

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Upstream's {@code TestDataActor}: records everything its hooks receive. */
class TestDataActor extends DataActor {

    /**
     * What {@code onDataResponse} saw, as upstream's tuple: the correlation ID, whether the
     * envelope completed, the failure reason, how many quotes had arrived, and whether the
     * request was still pending when the hook ran.
     */
    record Seen(UUID4 correlationId, boolean completed, @Nullable String failureReason,
            int quotes, boolean pending) {}

    /** What the response hook does for one correlation ID ({@code ResponseAction}). */
    enum ResponseAction { GROUP, RESET, FAIL }

    final List<Seen> responses = new ArrayList<>();
    /** On the next completing response, request trades for this instrument. */
    @Nullable InstrumentId requestAfterCompletion;
    @Nullable UUID4 chainedRequest;
    @Nullable UUID4 responseActionId;
    @Nullable ResponseAction responseAction;
    @Nullable UUID4 groupedRequest;
    boolean resetAfterQuotes;
    private boolean inResponse;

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
    CacheView actorCache() {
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

    @Override
    protected void onHistoricalQuotes(List<QuoteTick> quotes) {
        receivedQuotes.addAll(quotes);
        if (resetAfterQuotes) {
            reset();
        }
    }

    @Override
    protected void onHistoricalTrades(List<TradeTick> trades) {
        receivedTrades.addAll(trades);
    }

    @Override
    protected void onHistoricalBars(List<Bar> bars) {
        receivedBars.addAll(bars);
    }

    @Override
    protected void onHistoricalFundingRates(List<FundingRateUpdate> fundingRates) {
        receivedFundingRates.addAll(fundingRates);
    }

    @Override
    protected void onDataResponse(DataResponseEnvelope response) {
        if (inResponse) {
            throw new AssertionError("response hooks must not overlap");
        }
        inResponse = true;
        try {
            UUID4 id = response.correlationId();
            responses.add(new Seen(id, response.completed(), response.failureReason(),
                    receivedQuotes.size(), isPendingRequest(id)));
            InstrumentId next = requestAfterCompletion;
            if (response.completed() && next != null) {
                requestAfterCompletion = null;
                chainedRequest = requestTrades(next, null, null, null, null, null);
            }
            ResponseAction action = responseAction;
            if (action != null && id.equals(responseActionId)) {
                responseAction = null;
                switch (action) {
                    case GROUP -> groupedRequest = requestGroup(List.of(id), null);
                    case RESET -> reset();
                    case FAIL -> throw new IllegalStateException("response hook failed");
                }
            }
        } finally {
            inResponse = false;
        }
    }
}
