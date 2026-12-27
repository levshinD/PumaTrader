// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/stubs.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;

/** Messages and recording handlers for the bus tests. */
final class Fixtures {

    static final InstrumentId BTC = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");
    static final TraderId TRADER = new TraderId("TRADER-001");

    private Fixtures() { }

    static MessageBus bus() {
        return new MessageBus(TRADER, UUID4.parse("00000000-0000-4000-8000-000000000001"));
    }

    static QuoteTick quote() {
        return new QuoteTick(BTC, Price.fromRaw(1_000_000_000_000L, 1),
                Price.fromRaw(1_001_000_000_000L, 1), Quantity.of(1), Quantity.of(2), 1, 1);
    }

    static TradeTick trade() {
        return new TradeTick(BTC, Price.fromRaw(1_000_000_000_000L, 1), Quantity.of(1),
                AggressorSide.BUY, new TradeId("T-1"), 1, 1);
    }

    static Bar bar() {
        Price price = Price.fromRaw(1_000_000_000_000L, 1);
        return new Bar(BarType.parse("BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL"), price, price,
                price, price, Quantity.of(1), 60_000_000_000L, 60_000_000_000L);
    }

    static OrderDenied denied() {
        return new OrderDenied(TRADER, new StrategyId("S-001"), BTC, new ClientOrderId("O-1"),
                "test", UUID4.parse("00000000-0000-4000-8000-000000000002"), 1, 1, null);
    }

    /** A handler that records its label in {@code order} for every message. */
    static <T> Handler<T> recording(String id, String label, List<String> order) {
        return Handler.of(id, m -> order.add(label));
    }

    /** A tap that records what it sees. */
    static final class RecordingTap implements BusTap {
        final List<String> publishes = new ArrayList<>();
        final List<String> sends = new ArrayList<>();
        final List<UUID4> responses = new ArrayList<>();
        final List<Object> messages = new ArrayList<>();

        @Override
        public void onPublish(Topic topic, Object message) {
            publishes.add(topic.value());
            messages.add(message);
        }

        @Override
        public void onSend(Endpoint endpoint, Object message) {
            sends.add(endpoint.value());
            messages.add(message);
        }

        @Override
        public void onResponse(UUID4 correlationId, Object message) {
            responses.add(correlationId);
            messages.add(message);
        }
    }
}
