// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.messages.execution.BatchCancelOrders;
import io.pumatrader.common.messages.execution.BatchModifyOrders;
import io.pumatrader.common.messages.execution.CancelAllOrders;
import io.pumatrader.common.messages.execution.CancelOrder;
import io.pumatrader.common.messages.execution.ModifyOrder;
import io.pumatrader.common.messages.execution.QueryAccount;
import io.pumatrader.common.messages.execution.QueryOrder;
import io.pumatrader.common.messages.execution.SubmitOrder;
import io.pumatrader.common.messages.execution.SubmitOrderList;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.Clock;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;

/**
 * Stands in for the risk engine, the execution engine and the exchange until phases 3 and 4 bring
 * the real ones. It is a source of plausible events, not a model of a venue: orders fill against
 * the last quote, sometimes in parts, and some are refused.
 *
 * <p>Commands wait in a queue until {@link #processNext()}. Each entry order opens a position of
 * its own. Every choice comes from the seed.
 */
final class StubVenue {

    private static final AccountId ACCOUNT = new AccountId("STUB-001");
    /** 0.001 of the settlement currency for every trade. */
    private static final long COMMISSION_RAW = 1_000_000;

    private final Clock clock;
    private final Cache cache;
    private final MessageBus bus;
    private final SplittableRandom random;
    private final UuidSource uuids;
    private final ArrayDeque<TradingCommand> commands = new ArrayDeque<>();
    private final List<ClientOrderId> working = new ArrayList<>();
    private final Map<ClientOrderId, PositionId> positions = new LinkedHashMap<>();
    private int orderCount;
    private int tradeCount;
    private int positionCount;

    StubVenue(Clock clock, Cache cache, MessageBus bus, SplittableRandom random) {
        this.clock = clock;
        this.cache = cache;
        this.bus = bus;
        this.random = random;
        this.uuids = UuidSource.seeded(random.nextLong());
        bus.registerEndpoint(TradingCommand.class, Switchboard.RISK_ENGINE_QUEUE_EXECUTE,
                Handler.of("stub.risk", commands::add));
        bus.registerEndpoint(TradingCommand.class, Switchboard.EXEC_ENGINE_QUEUE_EXECUTE,
                Handler.of("stub.execution", commands::add));
    }

    /** Carries out the oldest waiting command, and returns whether there was one. */
    boolean processNext() {
        TradingCommand command = commands.poll();
        if (command == null) {
            return false;
        }
        switch (command) {
            case SubmitOrder submit -> submit(submit.clientOrderId(), submit.positionId());
            case SubmitOrderList submit -> submit.orderList().clientOrderIds()
                    .forEach(id -> submit(id, submit.positionId()));
            case ModifyOrder modify -> modify(modify);
            case BatchModifyOrders batch -> batch.modifies().forEach(this::modify);
            case CancelOrder cancel -> cancel(cancel);
            case BatchCancelOrders batch -> batch.cancels().forEach(this::cancel);
            case CancelAllOrders all -> cancelAll(all);
            case QueryOrder _, QueryAccount _ -> { }
        }
        return true;
    }

    /** Matches the resting orders against a quote that is already in the cache. */
    void onQuote(QuoteTick quote) {
        for (ClientOrderId id : List.copyOf(working)) {
            if (order(id).instrumentId().equals(quote.instrumentId())) {
                match(id, quote);
            }
        }
        working.removeIf(id -> order(id).isClosed());
    }

    // -- Commands --------------------------------------------------------------------------------

    private void submit(ClientOrderId id, @Nullable PositionId positionId) {
        Order order = order(id);
        if (order.isClosed()) {
            return;
        }
        if (positionId != null) {
            positions.put(id, positionId);
        }
        long now = clock.timestampNs();
        process(new OrderSubmitted(order.traderId(), order.strategyId(), order.instrumentId(), id,
                ACCOUNT, next(), now, now, null));
        Order parent = parent(order);
        boolean orphan = parent != null && parent.isClosed() && parent.filledQty().isZero();
        if (orphan || (!order.isReduceOnly() && random.nextInt(12) == 0)) {
            process(new OrderRejected(order.traderId(), order.strategyId(), order.instrumentId(),
                    id, ACCOUNT, orphan ? "parent rejected" : "refused by the stub", next(), now,
                    now, false, false, null));
            return;
        }
        process(new OrderAccepted(order.traderId(), order.strategyId(), order.instrumentId(), id,
                new VenueOrderId("V-" + ++orderCount), ACCOUNT, next(), now, now, false, null));
        working.add(id);
        QuoteTick quote = cache.quote(order.instrumentId());
        if (order.orderType() == OrderType.MARKET && quote != null) {
            match(id, quote);
        }
    }

    private void modify(ModifyOrder command) {
        Order order = order(command.clientOrderId());
        if (endedUnfilled(order)) {
            return;
        }
        long now = clock.timestampNs();
        if (!order.isOpen() || random.nextInt(8) == 0) {
            process(new OrderModifyRejected(order.traderId(), order.strategyId(),
                    order.instrumentId(), order.clientOrderId(), "refused by the stub", next(),
                    now, now, false, order.venueOrderId(), ACCOUNT, command.commandId()));
            return;
        }
        Quantity quantity = command.quantity();
        process(new OrderUpdated(order.traderId(), order.strategyId(), order.instrumentId(),
                order.clientOrderId(), order.venueOrderId(), ACCOUNT,
                quantity == null ? order.quantity() : quantity, command.price(),
                command.triggerPrice(), null, order.isQuoteQuantity(), next(), now, now, false,
                command.commandId()));
    }

    private void cancel(CancelOrder command) {
        Order order = order(command.clientOrderId());
        if (order.isOpen()) {
            canceled(order, null, command.commandId());
            return;
        }
        if (endedUnfilled(order)) {
            return;
        }
        long now = clock.timestampNs();
        process(new OrderCancelRejected(order.traderId(), order.strategyId(), order.instrumentId(),
                order.clientOrderId(), "order is not open", next(), now, now, false,
                order.venueOrderId(), ACCOUNT, command.commandId()));
    }

    /** Whether the order takes no more events: only a filled one accepts a late refusal. */
    private static boolean endedUnfilled(Order order) {
        return order.isClosed() && order.status() != OrderStatus.FILLED;
    }

    private void cancelAll(CancelAllOrders command) {
        for (ClientOrderId id : List.copyOf(working)) {
            Order order = order(id);
            OrderSide side = command.orderSide();
            if (order.isOpen() && order.instrumentId().equals(command.instrumentId())
                    && (side == null || side == order.orderSide())) {
                canceled(order, null, command.commandId());
            }
        }
    }

    private void canceled(Order order, @Nullable String reason, @Nullable UUID4 causationId) {
        long now = clock.timestampNs();
        process(new OrderCanceled(order.traderId(), order.strategyId(), order.instrumentId(),
                order.clientOrderId(), next(), now, now, false, order.venueOrderId(), ACCOUNT,
                reason, causationId));
    }

    // -- Matching --------------------------------------------------------------------------------

    private void match(ClientOrderId id, QuoteTick quote) {
        Order order = order(id);
        if (!order.isOpen()) {
            return;
        }
        Order parent = parent(order);
        if (parent != null && parent.filledQty().isZero()) {
            if (parent.isClosed()) {
                canceled(order, "parent closed", null);
            }
            return;
        }
        Price touch = order.isBuy() ? quote.askPrice() : quote.bidPrice();
        switch (order.orderType()) {
            case MARKET -> fillAll(id, touch);
            case LIMIT -> fillAtLimit(id, touch);
            case STOP_MARKET -> {
                if (reached(order, touch)) {
                    fillAll(id, touch);
                }
            }
            case STOP_LIMIT -> {
                if (!Boolean.TRUE.equals(order.isTriggered())) {
                    if (!reached(order, touch)) {
                        return;
                    }
                    long now = clock.timestampNs();
                    process(new OrderTriggered(order.traderId(), order.strategyId(),
                            order.instrumentId(), id, next(), now, now, false,
                            order.venueOrderId(), ACCOUNT, null));
                }
                fillAtLimit(id, touch);
            }
            default -> throw new IllegalStateException("Unexpected order type: " + order);
        }
    }

    private static boolean reached(Order order, Price touch) {
        Price trigger = order.triggerPrice();
        return trigger != null && (order.isBuy() ? touch.compareTo(trigger) >= 0
                : touch.compareTo(trigger) <= 0);
    }

    private void fillAtLimit(ClientOrderId id, Price touch) {
        Order order = order(id);
        Price limit = order.price();
        if (limit != null && (order.isBuy() ? touch.compareTo(limit) <= 0
                : touch.compareTo(limit) >= 0)) {
            fillPart(id, limit, LiquiditySide.MAKER);
        }
    }

    private void fillAll(ClientOrderId id, Price price) {
        while (order(id).isOpen()) {
            fillPart(id, price, LiquiditySide.TAKER);
        }
    }

    /** Fills what is left of the order or, one time in three, about half of it. */
    private void fillPart(ClientOrderId id, Price price, LiquiditySide liquidity) {
        Order order = order(id);
        Instrument instrument = cache.tryInstrument(order.instrumentId());
        Position position = position(order);
        long raw = order.leavesQty().raw();
        if (order.isReduceOnly()) {
            if (position == null || !position.isOppositeSide(order.orderSide())) {
                canceled(order, "nothing to reduce", null);
                return;
            }
            raw = Math.min(raw, position.quantity().raw());
        }
        long step = instrument.sizeIncrement().raw();
        long half = raw / 2 / step * step;
        if (half > 0 && random.nextInt(3) == 0) {
            raw = half;
        }
        PositionId positionId =
                position == null ? new PositionId("P-" + ++positionCount) : position.id();
        positions.put(id, positionId);
        long now = clock.timestampNs();
        var fill = new OrderFilled(order.traderId(), order.strategyId(), order.instrumentId(), id,
                new VenueOrderId(String.valueOf(order.venueOrderId())), ACCOUNT,
                new TradeId("T-" + ++tradeCount), order.orderSide(), order.orderType(),
                Quantity.fromRaw(raw, instrument.sizePrecision()), price,
                instrument.quoteCurrency(), liquidity, next(), now, now, false, positionId,
                Money.fromRaw(COMMISSION_RAW, instrument.settlementCurrency()), null, null);
        process(fill);
        PositionEvent event;
        if (position == null) {
            var opened = new MutablePosition(instrument, fill);
            cache.addPosition(opened, OmsType.HEDGING);
            event = PositionOpened.create(opened, fill, next(), now);
        } else {
            MutablePosition changed = cache.updatePositionFromFill(positionId, fill);
            event = changed.isClosed() ? PositionClosed.create(changed, fill, next(), now)
                    : PositionChanged.create(changed, fill, next(), now);
        }
        bus.publishPositionEvent(bus.switchboard().eventPositionTopic(order.strategyId()), event);
    }

    /** The open position the order trades: its own, or the one its parent opened. */
    private @Nullable Position position(Order order) {
        PositionId id = positions.get(order.clientOrderId());
        if (id == null && order.parentOrderId() != null) {
            id = positions.get(order.parentOrderId());
        }
        Position position = id == null ? null : cache.position(id);
        return position == null || position.isClosed() ? null : position;
    }

    private @Nullable Order parent(Order order) {
        ClientOrderId id = order.parentOrderId();
        return id == null ? null : order(id);
    }

    private Order order(ClientOrderId id) {
        return cache.tryOrder(id);
    }

    private UUID4 next() {
        return uuids.next();
    }

    /** Applies an event in the cache and publishes it, as the execution engine will. */
    private void process(OrderEvent event) {
        cache.updateOrder(event);
        bus.publishOrderEvent(bus.switchboard().eventOrderTopic(event.strategyId()), event);
    }
}
