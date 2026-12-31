// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.common.cache.CacheOrderStubs.audusdSim;
import static io.pumatrader.common.cache.CacheOrderStubs.filled;
import static io.pumatrader.common.cache.CacheOrderStubs.market;
import static io.pumatrader.common.cache.CacheOrderStubs.snapshotTestPosition;
import static io.pumatrader.model.orders.OrderTestKit.event;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.Position;
import org.junit.jupiter.api.Test;

/**
 * What a strategy reads through {@link CacheView} is live: it shows the events that come after the
 * read. Upstream hands out copies, which do not change.
 */
class CacheLiveViewTest {

    private final CryptoPerpetual instrument = audusdSim();
    private final Cache cache = new Cache();
    private final CacheView view = cache;

    @Test
    void anOrderShowsALaterFill() {
        MutableOrder order = market(instrument, OrderSide.BUY, "100000");
        cache.addOrder(order, null, null, false);
        cache.updateOrder(event(order).submitted());
        cache.updateOrder(event(order).accepted());
        Order read = view.tryOrder(order.clientOrderId());
        assertThat(read.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(read.filledQty().isZero()).isTrue();

        cache.updateOrder(filled(order, instrument).build());

        assertThat(read.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(read.filledQty()).isEqualTo(read.quantity());
        assertThat(view.order(order.clientOrderId())).isSameAs(read);
    }

    @Test
    void aPositionShowsALaterFill() {
        cache.addPosition(snapshotTestPosition(), OmsType.NETTING);
        Position read = view.tryPosition(new PositionId("P-1"));
        assertThat(read.isOpen()).isTrue();

        cache.updatePositionFromFill(read.id(),
                filled(market(instrument, OrderSide.SELL, "100000"), instrument)
                        .tradeId("T-2").positionId("P-1").lastPx("1.00010").ts(2_000_000_000L)
                        .build());

        assertThat(read.isClosed()).isTrue();
        assertThat(read.eventCount()).isEqualTo(2);
        assertThat(view.position(read.id())).isSameAs(read);
    }
}
