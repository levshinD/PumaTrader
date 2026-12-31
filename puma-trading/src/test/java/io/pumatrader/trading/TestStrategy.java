// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.core.time.TimeEvent;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Upstream's {@code TestStrategy}: records which hooks ran, and can act inside them. */
class TestStrategy extends Strategy {

    /** The name of each hook that ran, in order. */
    final List<String> hooks = new ArrayList<>();
    final List<Object> received = new ArrayList<>();
    /** What a hook does, by its name. */
    final Map<String, Consumer<Object>> actions = new LinkedHashMap<>();

    TestStrategy(StrategyConfig config) {
        super(config);
    }

    TestStrategy() {
        super();
    }

    OrderFactory factory() {
        return orderFactory();
    }

    CacheView view() {
        return cache();
    }

    private void ran(String hook, Object event) {
        hooks.add(hook);
        received.add(event);
        Consumer<Object> action = actions.get(hook);
        if (action != null) {
            action.accept(event);
        }
    }

    @Override
    protected void onStart() {}

    @Override
    protected void onStop() {}

    @Override
    protected void onReset() {}

    @Override
    protected void onTimeEvent(TimeEvent event) {
        ran("onTimeEvent", event);
    }

    @Override
    protected void onMarketExit() {
        ran("onMarketExit", "");
    }

    @Override
    protected void postMarketExit() {
        ran("postMarketExit", "");
    }

    @Override
    protected void onOrderInitialized(OrderInitialized event) {
        ran("onOrderInitialized", event);
    }

    @Override
    protected void onOrderDenied(OrderDenied event) {
        ran("onOrderDenied", event);
    }

    @Override
    protected void onOrderEmulated(OrderEmulated event) {
        ran("onOrderEmulated", event);
    }

    @Override
    protected void onOrderReleased(OrderReleased event) {
        ran("onOrderReleased", event);
    }

    @Override
    protected void onOrderSubmitted(OrderSubmitted event) {
        ran("onOrderSubmitted", event);
    }

    @Override
    protected void onOrderRejected(OrderRejected event) {
        ran("onOrderRejected", event);
    }

    @Override
    protected void onOrderAccepted(OrderAccepted event) {
        ran("onOrderAccepted", event);
    }

    @Override
    protected void onOrderCanceled(OrderCanceled event) {
        ran("onOrderCanceled", event);
    }

    @Override
    protected void onOrderExpired(OrderExpired event) {
        ran("onOrderExpired", event);
    }

    @Override
    protected void onOrderTriggered(OrderTriggered event) {
        ran("onOrderTriggered", event);
    }

    @Override
    protected void onOrderPendingUpdate(OrderPendingUpdate event) {
        ran("onOrderPendingUpdate", event);
    }

    @Override
    protected void onOrderPendingCancel(OrderPendingCancel event) {
        ran("onOrderPendingCancel", event);
    }

    @Override
    protected void onOrderModifyDenied(OrderModifyDenied event) {
        ran("onOrderModifyDenied", event);
    }

    @Override
    protected void onOrderModifyRejected(OrderModifyRejected event) {
        ran("onOrderModifyRejected", event);
    }

    @Override
    protected void onOrderCancelDenied(OrderCancelDenied event) {
        ran("onOrderCancelDenied", event);
    }

    @Override
    protected void onOrderCancelRejected(OrderCancelRejected event) {
        ran("onOrderCancelRejected", event);
    }

    @Override
    protected void onOrderUpdated(OrderUpdated event) {
        ran("onOrderUpdated", event);
    }

    @Override
    protected void onOrderFilled(OrderFilled event) {
        ran("onOrderFilled", event);
    }

    @Override
    protected void onOrderFillVoided(OrderFillVoided event) {
        ran("onOrderFillVoided", event);
    }

    @Override
    protected void onOrderEvent(OrderEvent event) {
        ran("onOrderEvent", event);
    }

    @Override
    protected void onPositionOpened(PositionOpened event) {
        ran("onPositionOpened", event);
    }

    @Override
    protected void onPositionChanged(PositionChanged event) {
        ran("onPositionChanged", event);
    }

    @Override
    protected void onPositionClosed(PositionClosed event) {
        ran("onPositionClosed", event);
    }

    @Override
    protected void onPositionEvent(PositionEvent event) {
        ran("onPositionEvent", event);
    }
}
