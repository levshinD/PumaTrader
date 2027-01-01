// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/python/actor.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.actor.DataActor;
import io.pumatrader.common.actor.DataActorConfig;
import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.core.time.TimeEventCallback;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import java.util.List;
import java.util.SequencedMap;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * The Java side of an actor written in Python ({@code PyDataActor}), which receives data and has
 * no orders. To the engine it is a {@link DataActor} like any other. Load one with
 * {@link PythonHost#loadActor}. Its hooks behave as those of a {@link PythonStrategy}.
 */
public final class PythonActor extends DataActor implements PythonComponent {

    private final PythonCallbacks callbacks = new PythonCallbacks(componentId());

    /** Called by the {@code pumatrader} package. */
    public PythonActor(DataActorConfig config) {
        super(config);
    }

    @Override
    public void bind(PythonHook hook, PyCallable method) {
        callbacks.bind(hook, method);
    }

    @Override
    public @Nullable TraderId trader() {
        return isRegistered() ? traderId() : null;
    }

    @Override
    public ComponentLogger logger() {
        return log();
    }

    @Override
    public Clock engineClock() {
        return clock();
    }

    @Override
    public CacheView engineCache() {
        return cache();
    }

    @Override
    public TimeEventCallback timerCallback(PyCallable function) {
        return callbacks.timer(function, log()::error);
    }

    @Override
    public void completeNextWith(@Nullable PyCallable function) {
        setNextCompletion(callbacks.completion(function));
    }

    // -- Lifecycle hooks -------------------------------------------------------------------------

    @Override
    protected void onStart() {
        if (!callbacks.run(PythonHook.ON_START)) {
            super.onStart();
        }
    }

    @Override
    protected void onStop() {
        if (!callbacks.run(PythonHook.ON_STOP)) {
            super.onStop();
        }
    }

    @Override
    protected void onResume() {
        if (!callbacks.run(PythonHook.ON_RESUME)) {
            super.onResume();
        }
    }

    @Override
    protected void onReset() {
        if (!callbacks.run(PythonHook.ON_RESET)) {
            super.onReset();
        }
    }

    @Override
    protected void onDispose() {
        callbacks.run(PythonHook.ON_DISPOSE);
    }

    @Override
    protected void onDegrade() {
        callbacks.run(PythonHook.ON_DEGRADE);
    }

    @Override
    protected void onFault() {
        callbacks.run(PythonHook.ON_FAULT);
    }

    @Override
    public SequencedMap<String, byte[]> onSave() {
        return callbacks.save(super::onSave);
    }

    @Override
    public void onLoad(SequencedMap<String, byte[]> state) {
        callbacks.run(PythonHook.ON_LOAD, state);
    }

    // -- Data hooks ------------------------------------------------------------------------------

    @Override
    protected void onTimeEvent(TimeEvent event) {
        callbacks.run(PythonHook.ON_TIME_EVENT, event);
    }

    @Override
    protected void onInstrument(Instrument instrument) {
        callbacks.run(PythonHook.ON_INSTRUMENT, instrument);
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        callbacks.run(PythonHook.ON_QUOTE, quote);
    }

    @Override
    protected void onTrade(TradeTick trade) {
        callbacks.run(PythonHook.ON_TRADE, trade);
    }

    @Override
    protected void onBar(Bar bar) {
        callbacks.run(PythonHook.ON_BAR, bar);
    }

    @Override
    protected void onMarkPrice(MarkPriceUpdate markPrice) {
        callbacks.run(PythonHook.ON_MARK_PRICE, markPrice);
    }

    @Override
    protected void onIndexPrice(IndexPriceUpdate indexPrice) {
        callbacks.run(PythonHook.ON_INDEX_PRICE, indexPrice);
    }

    @Override
    protected void onFundingRate(FundingRateUpdate fundingRate) {
        callbacks.run(PythonHook.ON_FUNDING_RATE, fundingRate);
    }

    @Override
    protected void onHistoricalQuotes(List<QuoteTick> quotes) {
        callbacks.run(PythonHook.ON_HISTORICAL_QUOTES, quotes);
    }

    @Override
    protected void onHistoricalTrades(List<TradeTick> trades) {
        callbacks.run(PythonHook.ON_HISTORICAL_TRADES, trades);
    }

    @Override
    protected void onHistoricalBars(List<Bar> bars) {
        callbacks.run(PythonHook.ON_HISTORICAL_BARS, bars);
    }

    @Override
    protected void onHistoricalFundingRates(List<FundingRateUpdate> fundingRates) {
        callbacks.run(PythonHook.ON_HISTORICAL_FUNDING_RATES, fundingRates);
    }

    @Override
    protected void onDataResponse(DataResponseEnvelope response) {
        callbacks.run(PythonHook.ON_DATA_RESPONSE, response);
    }
}
