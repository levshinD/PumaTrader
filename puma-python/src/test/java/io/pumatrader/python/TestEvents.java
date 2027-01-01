// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.BTC;

import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.position.PositionChanged;
import io.pumatrader.model.events.position.PositionClosed;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.events.position.PositionOpened;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.types.Currency;
import java.util.List;

/** One event of each type. */
final class TestEvents {

    private TestEvents() {}

    private static Order order(StrategyId strategyId) {
        return OrderTestKit.limit().strategyId(strategyId).instrumentId(BTC).quantity("10")
                .price("60000.0").tags(List.of("a", "b")).build();
    }

    private static OrderFilled fill(Order order) {
        return OrderTestKit.fill(order).lastPx(OrderTestKit.px("60000.0")).positionId("P-1")
                .currency(Currency.BTC).commission("0.00000100 BTC").ts(5).build();
    }

    static List<OrderEvent> everyOrderEvent(StrategyId strategyId) {
        Order order = order(strategyId);
        var kit = OrderTestKit.event(order).account("DERIBIT-001").quantity("7").price("59000.0")
                .reason("because").ts(3).tsInit(4);
        return List.of(order.initEvent(), kit.denied(), kit.emulated(), kit.released(),
                kit.submitted(), kit.rejected(), kit.accepted(), kit.canceled(), kit.expired(),
                kit.triggered(), kit.pendingUpdate(), kit.pendingCancel(), kit.modifyDenied(),
                kit.modifyRejected(), kit.cancelDenied(), kit.cancelRejected(), kit.updated(),
                fill(order), OrderTestKit.specVoid(order).build());
    }

    static List<PositionEvent> everyPositionEvent(StrategyId strategyId) {
        OrderFilled fill = fill(order(strategyId));
        var position = new MutablePosition(PythonSessionTest.perpetual(), fill);
        return List.of(PositionOpened.create(position, fill, OrderTestKit.uuid(1), 6),
                PositionChanged.create(position, fill, OrderTestKit.uuid(2), 7),
                PositionClosed.create(position, fill, OrderTestKit.uuid(3), 8));
    }
}
