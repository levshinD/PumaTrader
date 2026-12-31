// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Endpoint;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.PositionTestKit;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * What the strategy tests share: a clock, a cache, a bus with recording endpoints for the risk and
 * execution engines, the strategy's order events as published, and the log.
 */
final class StrategyFixture {

    static final TraderId TRADER = new TraderId("TRADER-001");
    static final StrategyId STRATEGY = new StrategyId("TEST-001");
    static final InstrumentId BTCUSDT = InstrumentId.parse("BTCUSDT.BINANCE");
    static final AccountId ACCOUNT = new AccountId("ACC-001");

    final TestClock clock = new TestClock(0);
    final Cache cache = new Cache();
    final MessageBus bus =
            new MessageBus(TRADER, UUID4.parse("00000000-0000-4000-8000-000000000001"));
    final List<LogLine> log = new ArrayList<>();
    final List<TradingCommand> risk = new ArrayList<>();
    final List<TradingCommand> exec = new ArrayList<>();
    /** The order events published on the strategy's topic. */
    final List<OrderEvent> events = new ArrayList<>();
    /** The names of the events published and commands sent, in order. */
    final List<String> timeline = new ArrayList<>();
    /** What the engines do with a command, after it is recorded. */
    Consumer<TradingCommand> engine = _ -> { };

    StrategyFixture() {
        endpoint(Switchboard.RISK_ENGINE_QUEUE_EXECUTE, risk);
        endpoint(Switchboard.EXEC_ENGINE_QUEUE_EXECUTE, exec);
        // A high priority, so the event is recorded before a strategy's hook acts on it.
        bus.subscribeOrderEvents(bus.switchboard().eventOrderTopic(STRATEGY).asPattern(),
                Handler.of("recorder", event -> {
                    events.add(event);
                    timeline.add(event.typeName());
                }), 10);
    }

    private void endpoint(Endpoint endpoint, List<TradingCommand> saved) {
        bus.registerEndpoint(TradingCommand.class, endpoint, Handler.of("saver", command -> {
            saved.add(command);
            timeline.add(command.getClass().getSimpleName());
            engine.accept(command);
        }));
    }

    /** Upstream's {@code create_test_strategy}, registered. */
    TestStrategy strategy() {
        return register(new TestStrategy(config().build()));
    }

    static StrategyConfig.Builder config() {
        return StrategyConfig.builder().strategyId(STRATEGY).orderIdTag("001");
    }

    <S extends Strategy> S register(S strategy) {
        strategy.register(TRADER, clock, cache, bus, UuidSource.seeded(7), log::add);
        return strategy;
    }

    /** Caches an order with no position or client. */
    <T extends MutableOrder> T cached(T order) {
        cache.addOrder(order, null, null, true);
        return order;
    }

    /** Applies an event in the cache and publishes it, as the execution engine will. */
    void process(OrderEvent event) {
        cache.updateOrder(event);
        publish(event);
    }

    void publish(OrderEvent event) {
        bus.publishOrderEvent(bus.switchboard().eventOrderTopic(event.strategyId()), event);
    }

    void publish(PositionEvent event) {
        bus.publishPositionEvent(bus.switchboard().eventPositionTopic(STRATEGY), event);
    }

    /** Moves the clock to {@code ns}, stopping at each event on the way to run its handler. */
    void advanceTo(long ns) {
        OptionalLong next = clock.nextEventTimeNs();
        while (next.isPresent() && next.getAsLong() <= ns) {
            long time = Math.max(next.getAsLong(), clock.timestampNs());
            clock.matchHandlers(clock.advanceTime(time)).forEach(bus::dispatchTimeEvent);
            next = clock.nextEventTimeNs();
        }
        clock.advanceTime(ns);
    }

    /** Whether the order has a GTD expiry timer. */
    boolean hasTimer(String id) {
        return clock.timerExists("GTD-EXPIRY:" + id);
    }

    /** Caches an open position of the strategy. */
    MutablePosition open(CryptoPerpetual instrument, String id, OrderSide side, String quantity) {
        var position = new MutablePosition(instrument, PositionTestKit.spec(instrument)
                .strategyId("TEST-001").clientOrderId("O-" + id).positionId(id).tradeId("T-" + id)
                .side(side).lastQty(quantity).lastPx("10000.00").build());
        cache.addPositionWithoutOrder(position, OmsType.HEDGING);
        return position;
    }

    List<String> logged(LogLevel level) {
        return log.stream().filter(line -> line.level() == level).map(LogLine::message).toList();
    }

    // -- Orders ----------------------------------------------------------------------------------

    static OrderTestKit.OrderBuilder order(OrderType type, String id) {
        return OrderTestKit.order(type).strategyId(STRATEGY).instrumentId(BTCUSDT)
                .clientOrderId(id);
    }

    /** Upstream's {@code make_initialized_market_order}. */
    static MutableOrder market(String id) {
        return order(OrderType.MARKET, id).quantity("100000").build();
    }

    static MutableOrder limit(String id) {
        return order(OrderType.LIMIT, id).quantity("1.0").price("50000.0").build();
    }

    static MutableOrder gtd(String id, long expireTime) {
        return order(OrderType.LIMIT, id).quantity("1.0").price("50000.0")
                .timeInForce(TimeInForce.GTD).expireTime(expireTime).build();
    }

    static MutableOrder submitted(MutableOrder order) {
        order.apply(OrderTestKit.event(order).account(ACCOUNT).submitted());
        return order;
    }

    /** The order after its submit and accept; its venue order ID is its client order ID. */
    static MutableOrder accepted(MutableOrder order) {
        order.apply(OrderTestKit.event(order).account(ACCOUNT).submitted());
        order.apply(OrderTestKit.event(order).account(ACCOUNT)
                .venueOrderId(order.clientOrderId().value()).accepted());
        return order;
    }

    /** An open order without an account, as an external order can be. */
    static MutableOrder withoutAccount(String id) {
        MutableOrder order = order(OrderType.STOP_LIMIT, id).quantity("1.0").price("50000.0")
                .triggerPrice("49000.0").build();
        order.apply(OrderTestKit.event(order).triggered());
        return order;
    }
}
