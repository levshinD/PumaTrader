// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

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
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;

/**
 * Answers commands at once: it accepts orders, fills market orders at one price into one position
 * per strategy, and changes or cancels the others. Its event IDs come from a seed.
 */
final class SimulatedVenue {

    private static final Price PRICE = Price.parse("60000.0");

    private final EngineFixture engine;
    private final CryptoPerpetual instrument;
    private final UuidSource uuids = UuidSource.seeded(3);
    private int trades;
    private int positions;

    SimulatedVenue(EngineFixture engine, CryptoPerpetual instrument) {
        this.engine = engine;
        this.instrument = instrument;
        engine.cache.addInstrument(instrument);
        engine.riskEngine = this::execute;
    }

    private void execute(TradingCommand command) {
        switch (command) {
            case SubmitOrder submit -> accept(submit.clientOrderId());
            case SubmitOrderList submit -> submit.orderList().clientOrderIds()
                    .forEach(this::accept);
            case ModifyOrder modify -> modify(modify);
            case BatchModifyOrders batch -> batch.modifies().forEach(this::modify);
            case CancelOrder cancel -> cancel(order(cancel.clientOrderId()));
            case BatchCancelOrders batch -> batch.cancels()
                    .forEach(cancel -> cancel(order(cancel.clientOrderId())));
            case CancelAllOrders all -> { }
            case QueryOrder query -> { }
            case QueryAccount query -> { }
        }
    }

    private Order order(ClientOrderId id) {
        return engine.cache.tryOrder(id);
    }

    OrderTestKit.EventBuilder event(Order order) {
        return OrderTestKit.event(order).account("DERIBIT-001")
                .venueOrderId("V-" + order.clientOrderId()).eventId(next())
                .ts(engine.clock.timestampNs()).tsInit(engine.clock.timestampNs());
    }

    private UUID4 next() {
        return uuids.next();
    }

    private void accept(ClientOrderId id) {
        Order order = order(id);
        process(event(order).submitted());
        process(event(order).accepted());
        if (order.orderType() == OrderType.MARKET) {
            fill(order);
        }
    }

    private void modify(ModifyOrder command) {
        process(event(order(command.clientOrderId())).quantity(command.quantity())
                .price(command.price()).triggerPrice(command.triggerPrice()).updated());
    }

    private void cancel(Order order) {
        if (order.isOpen()) {
            process(event(order).canceled());
        }
    }

    /** Applies an event in the cache and publishes it, as the execution engine will. */
    void process(OrderEvent event) {
        engine.cache.updateOrder(event);
        engine.bus.publishOrderEvent(
                engine.bus.switchboard().eventOrderTopic(event.strategyId()), event);
    }

    private void fill(Order order) {
        PositionId id = new PositionId("P-" + positions);
        MutablePosition position = (MutablePosition) engine.cache.position(id);
        boolean opens = position == null || position.isClosed();
        if (opens) {
            id = new PositionId("P-" + ++positions);
        }
        OrderFilled fill = OrderTestKit.fill(order).tradeId("T-" + ++trades)
                .positionId(id.value()).lastPx(PRICE).account("DERIBIT-001").currency(Currency.BTC)
                .commission("0.00000100 BTC").venueOrderId("V-" + order.clientOrderId())
                .ts(engine.clock.timestampNs()).eventId(next()).build();
        process(fill);
        PositionEvent event;
        long now = engine.clock.timestampNs();
        if (opens) {
            position = new MutablePosition(instrument, fill);
            engine.cache.addPosition(position, OmsType.NETTING);
            event = PositionOpened.create(position, fill, next(), now);
        } else {
            position = engine.cache.updatePositionFromFill(id, fill);
            event = position.isClosed() ? PositionClosed.create(position, fill, next(), now)
                    : PositionChanged.create(position, fill, next(), now);
        }
        engine.bus.publishPositionEvent(
                engine.bus.switchboard().eventPositionTopic(order.strategyId()), event);
    }
}
