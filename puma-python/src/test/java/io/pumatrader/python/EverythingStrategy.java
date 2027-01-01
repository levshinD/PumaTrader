// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.BTC;

import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.CloseOptions;
import io.pumatrader.trading.OrderModification;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** {@code everything.py}'s {@code EverythingStrategy} in Java. Keep the two in step. */
final class EverythingStrategy extends Strategy {

    private static final BarType BARS = BarType.parse(BTC + "-1-MINUTE-LAST-EXTERNAL");
    private static final InstrumentId ETH = InstrumentId.parse("ETH-PERPETUAL.DERIBIT");
    private static final ClientId CLIENT = new ClientId("DERIBIT");
    private static final Params PARAMS = Params.builder().put("depth", 5L).put("fast", true)
            .put("name", "x").build();

    private final List<Order> orders = new ArrayList<>();
    private int step;

    EverythingStrategy(StrategyConfig config) {
        super(config);
    }

    private void say(String text) {
        log().info(text);
    }

    @Override
    protected void onStart() {
        subscribeQuotes(BTC, null, null);
        subscribeTrades(List.of(BTC, ETH), CLIENT, PARAMS);
        subscribeBars(BARS, null, null);
        subscribeMarkPrices(BTC, null, null);
        subscribeIndexPrices(BTC, null, null);
        subscribeFundingRates(BTC, null, null);
        subscribeInstrument(BTC, null, null);
        subscribeInstruments(new Venue("DERIBIT"), null, null);
        clock().setTimerNs("beat", 1_000_000_000, 0, null, null, true, false);
        clock().setTimerNs("own", 1_500_000_000, 0, 4_000_000_000L,
                event -> say("own " + event.tsEvent() + " " + event.eventId()), true, true);
        clock().setTimeAlertNs("once", 2_500_000_000L, event -> say("once"), false);
        say(clock().timerNames().stream().sorted().collect(Collectors.joining(","))
                + " " + clock().nextTimeNs("beat").getAsLong() + " " + clock().timerCount());
        request();
    }

    private void request() {
        setNextCompletion(this::ended);
        UUID4 quotes = requestQuotes(BTC, 1_000L, 2_000L, 10, CLIENT, PARAMS);
        UUID4 trades = requestTrades(List.of(BTC, ETH), null, null, null, CLIENT, null);
        requestBars(BARS, null, null, null, null, null);
        requestFundingRates(BTC, null, null, null, null, null);
        requestInstrument(BTC, null, null, null, null);
        requestInstruments(new Venue("DERIBIT"), null, null, null, null);
        setNextCompletion(this::ended);
        UUID4 group = requestGroup(List.of(quotes, trades), null);
        say("requested " + quotes + " " + group + " " + pendingRequests().size());
    }

    private void ended(UUID4 id) {
        say("ended " + id + " " + isPendingRequest(id));
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        say("quote " + quote);
        step++;
        switch (step) {
            case 1 -> send(orderFactory().market(BTC, OrderSide.BUY, Quantity.parse("100"))
                    .tags(List.of("a", "b")).build());
            case 2 -> send(orderFactory().limit(BTC, OrderSide.BUY, Quantity.parse("50"),
                    Price.parse("59000.0")).postOnly(true).displayQty(Quantity.parse("10"))
                    .timeInForce(TimeInForce.GTD).expireTime(3_600_000_000_000L).build());
            case 3 -> modifyOrder(orders.get(1).clientOrderId(), Quantity.parse("60"),
                    Price.parse("59000.5"), null, CLIENT, PARAMS);
            case 4 -> {
                send(orderFactory().stopMarket(BTC, OrderSide.SELL, Quantity.parse("20"),
                        Price.parse("58000.0")).triggerType(TriggerType.MARK_PRICE)
                        .reduceOnly(true).build());
                send(orderFactory().stopLimit(BTC, OrderSide.SELL, Quantity.parse("20"),
                        Price.parse("57000.0"), Price.parse("57500.0")).build());
            }
            case 5 -> modifyOrders(List.of(
                    new OrderModification(orders.get(2).clientOrderId(), Quantity.parse("30"),
                            null, null),
                    new OrderModification(orders.get(3).clientOrderId(), null,
                            Price.parse("57001.0"), Price.parse("57501.0"))), null, null);
            case 6 -> {
                List<Order> bracket = orderFactory().bracket(BTC, OrderSide.BUY,
                        Quantity.parse("40")).contingencyType(ContingencyType.OCO)
                        .tpPrice(Price.parse("65000.0")).slTriggerPrice(Price.parse("55000.0"))
                        .entryTags(List.of("entry")).build();
                submitOrderList(bracket, null, null, PARAMS);
                orders.addAll(bracket);
            }
            case 7 -> {
                cancelOrder(orders.get(1).clientOrderId(), null, PARAMS);
                cancelOrders(List.of(orders.get(2).clientOrderId(),
                        orders.get(3).clientOrderId()), null, null);
            }
            case 8 -> {
                queryOrder(orders.get(0), CLIENT, null);
                queryAccount(new AccountId("DERIBIT-001"), null, PARAMS);
                cancelAllOrders(BTC, OrderSide.SELL, null, true, null);
                cancelAllOrders(BTC, null, CLIENT, false, PARAMS);
            }
            case 9 -> {
                Position position = cache().positionsOpen(
                        io.pumatrader.common.cache.QueryFilter.ALL, null).getFirst();
                say("open " + position + " " + position.unrealizedPnl(Price.parse("61000.0"))
                        + " " + position.avgPxOpen() + " " + position.commissions());
                closePosition(position, CloseOptions.DEFAULT.withTags(List.of("close"))
                        .withTimeInForce(TimeInForce.IOC));
            }
            case 10 -> {
                send(orderFactory().market(BTC, OrderSide.SELL, Quantity.parse("30")).build());
                closeAllPositions(BTC, PositionSide.SHORT, CloseOptions.DEFAULT);
            }
            case 11 -> {
                send(orderFactory().market(BTC, OrderSide.BUY, Quantity.parse("70")).build());
                send(orderFactory().limit(BTC, OrderSide.BUY, Quantity.parse("10"),
                        Price.parse("50000.0")).build());
                marketExit();
                say("exiting " + isExiting());
            }
            default -> summary();
        }
    }

    private void send(Order order) {
        orders.add(order);
        submitOrder(order);
        say("sent " + order.clientOrderId() + " " + order.status() + " " + order.filledQty());
    }

    private void summary() {
        for (Order order : orders) {
            say(order.toString());
            say(order.status() + " " + text(order.avgPx()) + " " + order.eventCount() + " "
                    + order.tsLast() + " " + text(order.venueOrderId()) + " "
                    + text(order.orderListId()) + " " + text(order.linkedOrderIds()));
        }
        var all = io.pumatrader.common.cache.QueryFilter.ALL;
        say(cache().ordersTotalCount(all, null) + " " + cache().ordersOpenCount(all, null) + " "
                + cache().ordersClosedCount(all, OrderSide.SELL) + " "
                + cache().positionsClosedCount(all, null) + " " + cache().positionIds(all) + " "
                + cache().strategyIds());
    }

    private static String text(@Nullable Object value) {
        return value == null ? "None" : value.toString();
    }

    @Override
    protected void onTrade(TradeTick trade) {
        say("trade " + trade);
    }

    @Override
    protected void onBar(Bar bar) {
        say("bar " + bar);
    }

    @Override
    protected void onMarkPrice(MarkPriceUpdate markPrice) {
        say("mark " + markPrice);
    }

    @Override
    protected void onIndexPrice(IndexPriceUpdate indexPrice) {
        say("index " + indexPrice);
    }

    @Override
    protected void onFundingRate(FundingRateUpdate fundingRate) {
        say("funding " + fundingRate);
    }

    @Override
    protected void onInstrument(Instrument instrument) {
        say("instrument " + instrument.id() + " " + instrument.priceIncrement());
    }

    @Override
    protected void onTimeEvent(TimeEvent event) {
        say("time " + event.name() + " " + event.tsEvent() + " " + event.eventId());
    }

    @Override
    protected void onHistoricalQuotes(List<QuoteTick> quotes) {
        say("past " + quotes);
    }

    @Override
    protected void onDataResponse(DataResponseEnvelope response) {
        say("response " + response.correlationId() + " " + response.completed() + " "
                + text(response.failureReason()));
    }

    @Override
    protected void onMarketExit() {
        say("exit starts");
    }

    @Override
    protected void postMarketExit() {
        say("exit ends");
    }

    @Override
    protected void onOrderInitialized(OrderInitialized event) {
        say("initialized " + event);
    }

    @Override
    protected void onOrderSubmitted(OrderSubmitted event) {
        say("submitted " + event);
    }

    @Override
    protected void onOrderAccepted(OrderAccepted event) {
        say("accepted " + event);
    }

    @Override
    protected void onOrderUpdated(OrderUpdated event) {
        say("updated " + event + " " + event.quantity());
    }

    @Override
    protected void onOrderCanceled(OrderCanceled event) {
        say("canceled " + event);
    }

    @Override
    protected void onOrderFilled(OrderFilled event) {
        say("filled " + event + " " + event.lastQty() + " " + event.lastPx() + " "
                + text(event.commission()));
    }

    @Override
    protected void onOrderEvent(OrderEvent event) {
        say("any order " + event.typeName());
    }

    @Override
    protected void onPositionOpened(PositionOpened event) {
        say("opened " + event.positionId() + " " + event.signedQty() + " " + event.avgPxOpen());
    }

    @Override
    protected void onPositionChanged(PositionChanged event) {
        say("changed " + event.positionId() + " " + event.signedQty() + " " + event.peakQuantity()
                + " " + event.unrealizedPnl());
    }

    @Override
    protected void onPositionClosed(PositionClosed event) {
        say("closed " + event.positionId() + " " + event.realizedPnl() + " "
                + event.durationNs());
    }

    @Override
    protected void onPositionEvent(PositionEvent event) {
        say("any position " + event.getClass().getSimpleName());
    }

    @Override
    protected void onStop() {
        unsubscribeQuotes(BTC, null, null);
        unsubscribeTrades(List.of(BTC, ETH), CLIENT, PARAMS);
        unsubscribeBars(BARS, null, null);
        unsubscribeMarkPrices(BTC, null, null);
        unsubscribeIndexPrices(BTC, null, null);
        unsubscribeFundingRates(BTC, null, null);
        unsubscribeInstrument(BTC, null, null);
        unsubscribeInstruments(new Venue("DERIBIT"), null, null);
        clock().cancelTimer("beat");
        shutdownSystem("done");
        say("timers " + clock().timerCount());
    }
}
