// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/python/strategy.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.factories.OrderFactory;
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
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEmulated;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderExpired;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderModifyDenied;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderReleased;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.List;
import java.util.SequencedMap;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * The Java side of a strategy written in Python ({@code PyStrategy}). To the engine it is a
 * {@link Strategy} like any other. Load one with {@link PythonHost#load}.
 *
 * <p>Each hook that the Python class overrides is called on the engine thread; the others never
 * enter Python. An error in Python becomes a {@link PythonExecutionException} with the traceback,
 * so it is handled as an exception from a Java strategy is. A Java {@link Error} thrown under
 * Python code comes out unchanged.
 */
public final class PythonStrategy extends Strategy implements PythonComponent {

    private final PythonCallbacks callbacks = new PythonCallbacks(strategyId());

    /** Called by the {@code pumatrader} package. The config must have a strategy ID. */
    public PythonStrategy(StrategyConfig config) {
        super(config);
        if (config.strategyId() == null) {
            throw new IllegalArgumentException("A Python strategy's config needs a strategy ID");
        }
    }

    /** The order factory, for the Python side. @throws IllegalStateException if not registered */
    public OrderFactory factory() {
        return orderFactory();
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

    // -- Order and position hooks ----------------------------------------------------------------

    @Override
    protected void onMarketExit() {
        callbacks.run(PythonHook.ON_MARKET_EXIT);
    }

    @Override
    protected void postMarketExit() {
        callbacks.run(PythonHook.POST_MARKET_EXIT);
    }

    @Override
    protected void onOrderInitialized(OrderInitialized event) {
        callbacks.run(PythonHook.ON_ORDER_INITIALIZED, event);
    }

    @Override
    protected void onOrderDenied(OrderDenied event) {
        callbacks.run(PythonHook.ON_ORDER_DENIED, event);
    }

    @Override
    protected void onOrderEmulated(OrderEmulated event) {
        callbacks.run(PythonHook.ON_ORDER_EMULATED, event);
    }

    @Override
    protected void onOrderReleased(OrderReleased event) {
        callbacks.run(PythonHook.ON_ORDER_RELEASED, event);
    }

    @Override
    protected void onOrderSubmitted(OrderSubmitted event) {
        callbacks.run(PythonHook.ON_ORDER_SUBMITTED, event);
    }

    @Override
    protected void onOrderRejected(OrderRejected event) {
        callbacks.run(PythonHook.ON_ORDER_REJECTED, event);
    }

    @Override
    protected void onOrderAccepted(OrderAccepted event) {
        callbacks.run(PythonHook.ON_ORDER_ACCEPTED, event);
    }

    @Override
    protected void onOrderCanceled(OrderCanceled event) {
        callbacks.run(PythonHook.ON_ORDER_CANCELED, event);
    }

    @Override
    protected void onOrderExpired(OrderExpired event) {
        callbacks.run(PythonHook.ON_ORDER_EXPIRED, event);
    }

    @Override
    protected void onOrderTriggered(OrderTriggered event) {
        callbacks.run(PythonHook.ON_ORDER_TRIGGERED, event);
    }

    @Override
    protected void onOrderPendingUpdate(OrderPendingUpdate event) {
        callbacks.run(PythonHook.ON_ORDER_PENDING_UPDATE, event);
    }

    @Override
    protected void onOrderPendingCancel(OrderPendingCancel event) {
        callbacks.run(PythonHook.ON_ORDER_PENDING_CANCEL, event);
    }

    @Override
    protected void onOrderModifyDenied(OrderModifyDenied event) {
        callbacks.run(PythonHook.ON_ORDER_MODIFY_DENIED, event);
    }

    @Override
    protected void onOrderModifyRejected(OrderModifyRejected event) {
        callbacks.run(PythonHook.ON_ORDER_MODIFY_REJECTED, event);
    }

    @Override
    protected void onOrderCancelDenied(OrderCancelDenied event) {
        callbacks.run(PythonHook.ON_ORDER_CANCEL_DENIED, event);
    }

    @Override
    protected void onOrderCancelRejected(OrderCancelRejected event) {
        callbacks.run(PythonHook.ON_ORDER_CANCEL_REJECTED, event);
    }

    @Override
    protected void onOrderUpdated(OrderUpdated event) {
        callbacks.run(PythonHook.ON_ORDER_UPDATED, event);
    }

    @Override
    protected void onOrderFilled(OrderFilled event) {
        callbacks.run(PythonHook.ON_ORDER_FILLED, event);
    }

    @Override
    protected void onOrderFillVoided(OrderFillVoided event) {
        callbacks.run(PythonHook.ON_ORDER_FILL_VOIDED, event);
    }

    @Override
    protected void onOrderEvent(OrderEvent event) {
        callbacks.run(PythonHook.ON_ORDER_EVENT, event);
    }

    @Override
    protected void onPositionOpened(PositionOpened event) {
        callbacks.run(PythonHook.ON_POSITION_OPENED, event);
    }

    @Override
    protected void onPositionChanged(PositionChanged event) {
        callbacks.run(PythonHook.ON_POSITION_CHANGED, event);
    }

    @Override
    protected void onPositionClosed(PositionClosed event) {
        callbacks.run(PythonHook.ON_POSITION_CLOSED, event);
    }

    @Override
    protected void onPositionEvent(PositionEvent event) {
        callbacks.run(PythonHook.ON_POSITION_EVENT, event);
    }
}
