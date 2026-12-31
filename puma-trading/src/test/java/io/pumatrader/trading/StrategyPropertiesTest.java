// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.BTCUSDT;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.cache.QueryFilter;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.messages.execution.BatchModifyOrders;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.messages.execution.ModifyOrder;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import org.jspecify.annotations.Nullable;

/**
 * A random session of commands, venue events, time steps, market exits and stops. After every step
 * the cache's indexes match the orders and no closed order has a GTD timer. At the end each mark is
 * explained by exactly one command, and an exit still running ends. The same seed gives the same
 * log.
 */
class StrategyPropertiesTest {

    private static final int MAX_ATTEMPTS = 5;
    private static final CryptoPerpetual INSTRUMENT =
            InstrumentStubs.testInstrument(px("0.01"), qty("0.50"));

    /** Everything a session leaves behind, as text. */
    private record Outcome(List<String> timeline, List<String> events, List<String> commands,
            List<String> log, List<String> orders) {}

    @Property(tries = 300)
    void theCacheEventsAndCommandsAgree(@ForAll long seed, @ForAll boolean queued) {
        assertThat(run(seed, queued)).isEqualTo(run(seed, queued));
    }

    private static Outcome run(long seed, boolean queued) {
        var random = new Random(seed);
        var fx = new StrategyFixture();
        TestStrategy strategy = fx.register(new TestStrategy(StrategyFixture.config()
                .manageGtdExpiry(true).manageStop(random.nextBoolean()).marketExitIntervalMs(1)
                .marketExitMaxAttempts(MAX_ATTEMPTS).build()));
        fx.cache.addInstrument(INSTRUMENT);
        // A hook that sends a command itself, so that callbacks nest.
        strategy.actions.put("onOrderRejected", _ -> submit(strategy, 7));
        strategy.start();
        CallbackQueue queue = fx.bus.callbacks();
        queue.setQueued(queued);
        for (int step = 0; step < 40; step++) {
            fx.advanceTo(fx.clock.timestampNs() + random.nextInt(400_000));
            List<Order> all = fx.cache.orders(QueryFilter.ALL, null);
            int action = all.isEmpty() ? 0 : random.nextInt(10);
            Order order = all.isEmpty() ? null : all.get(random.nextInt(all.size()));
            attempt(() -> act(fx, strategy, action, order, 1 + random.nextInt(9)));
            while (queue.drain(3)) {
                assertIndexed(fx.cache);
            }
            assertIndexed(fx.cache);
            assertTimers(fx, strategy);
        }
        for (int i = 0; i < MAX_ATTEMPTS && strategy.isExiting(); i++) {
            fx.advanceTo(fx.clock.timestampNs() + 1_000_000);
            while (queue.drain(100)) {
                assertIndexed(fx.cache);
            }
        }
        assertThat(strategy.isExiting()).isFalse();
        assertTimers(fx, strategy);
        assertMarksMatchCommands(fx);
        assertThat(fx.logged(LogLevel.ERROR)).isEmpty();
        return new Outcome(fx.timeline,
                fx.events.stream().map(OrderEvent::toDebugString).toList(),
                Stream.concat(fx.risk.stream(), fx.exec.stream())
                        .map(sent -> sent + " " + sent.commandId() + " " + sent.tsInit()).toList(),
                fx.log.stream().map(LogLine::toString).toList(),
                fx.cache.orders(QueryFilter.ALL, null).stream()
                        .map(o -> o.clientOrderId() + " " + o.status() + " " + o.quantity())
                        .toList());
    }

    private static void act(StrategyFixture fx, TestStrategy strategy, int action,
            @Nullable Order order, int size) {
        if (order == null || action == 0) {
            submit(strategy, size);
            return;
        }
        var kit = event(order).account(ACCOUNT).venueOrderId(order.clientOrderId().value());
        switch (action) {
            case 1 -> strategy.submitOrderList(List.of(build(strategy, size),
                    build(strategy, size + 1)));
            case 2 -> strategy.modifyOrder(order.clientOrderId(), qty("" + size), null, null);
            case 3 -> strategy.cancelOrder(order.clientOrderId());
            case 4 -> {
                if (size == 1) {
                    strategy.cancelAllOrders(BTCUSDT, null, null, true, null);
                } else {
                    strategy.modifyOrders(List.of(new OrderModification(order.clientOrderId(),
                            null, px("" + size), null)), null, null);
                }
            }
            case 5 -> fx.process(kit.submitted());
            case 6 -> fx.process(size < 3 ? kit.rejected() : kit.accepted());
            case 7 -> fx.process(size < 5 ? kit.canceled() : kit.cancelRejected());
            case 8 -> strategy.submitOrder(strategy.factory()
                    .limit(BTCUSDT, OrderSide.BUY, qty("" + size), px("100"))
                    .timeInForce(TimeInForce.GTD)
                    .expireTime(fx.clock.timestampNs() + size * 200_000L).build());
            default -> {
                switch (size) {
                    case 1, 2 -> strategy.marketExit();
                    case 3 -> strategy.cancelMarketExit();
                    case 4, 5 -> {
                        if (strategy.isRunning()) {
                            strategy.stop();
                        }
                    }
                    case 6 -> fx.open(INSTRUMENT, "P-" + fx.clock.timestampNs(), OrderSide.BUY,
                            "1.00");
                    default -> {
                        if (strategy.state() == ComponentState.STOPPED) {
                            strategy.resume();
                        }
                    }
                }
            }
        }
    }

    private static Order build(TestStrategy strategy, int size) {
        return strategy.factory().limit(BTCUSDT, OrderSide.BUY, qty("" + size), px("100"))
                .build();
    }

    private static void submit(TestStrategy strategy, int size) {
        strategy.submitOrder(build(strategy, size));
    }

    /** Many random steps are invalid; those must be refused with one of these exceptions. */
    private static void attempt(Runnable step) {
        try {
            step.run();
        } catch (IllegalStateException | IllegalArgumentException | OrderException e) {
            assertThat(e).hasMessageMatching(
                    "(?s)(Cannot |Invalid order state transition|Order |"
                            + "MARKET orders do not have a LIMIT price).*");
        }
    }

    private static void assertIndexed(Cache cache) {
        for (Order order : cache.orders(QueryFilter.ALL, null)) {
            ClientOrderId id = order.clientOrderId();
            assertThat(cache.isOrderOpen(id)).isEqualTo(order.isOpen());
            assertThat(cache.isOrderClosed(id)).isEqualTo(order.isClosed());
            assertThat(cache.isOrderActiveLocal(id)).isEqualTo(order.isActiveLocal());
            assertThat(cache.isOrderInflight(id)).isEqualTo(order.isInflight());
        }
    }

    /** Only open orders have a GTD timer, and only a running exit has its own. */
    private static void assertTimers(StrategyFixture fx, Strategy strategy) {
        for (String name : fx.clock.timerNames()) {
            if (name.startsWith("GTD-EXPIRY:")) {
                Order order = fx.cache.tryOrder(new ClientOrderId(name.substring(11)));
                assertThat(order.isClosed()).isFalse();
                assertThat(order.timeInForce()).isEqualTo(TimeInForce.GTD);
            }
        }
        assertThat(fx.clock.timerExists("MARKET_EXIT_CHECK:TEST-001"))
                .isEqualTo(strategy.isExiting());
    }

    /** Each pending event's cause is one command sent for the same order. */
    private static void assertMarksMatchCommands(StrategyFixture fx) {
        Map<UUID4, ClientOrderId> sent = new LinkedHashMap<>();
        for (TradingCommand command : Stream.concat(fx.risk.stream(), fx.exec.stream()).toList()) {
            switch (command) {
                case ModifyOrder modify -> sent.put(modify.commandId(), modify.clientOrderId());
                case CancelOrder cancel -> sent.put(cancel.commandId(), cancel.clientOrderId());
                case BatchModifyOrders batch -> batch.modifies()
                        .forEach(m -> sent.put(m.commandId(), m.clientOrderId()));
                default -> { }
            }
        }
        Set<UUID4> causes = new HashSet<>();
        for (OrderEvent event : fx.events) {
            if (event instanceof OrderPendingUpdate || event instanceof OrderPendingCancel) {
                assertThat(causes.add(event.causationId())).isTrue();
                assertThat(sent).containsEntry(event.causationId(), event.clientOrderId());
            }
        }
    }
}
