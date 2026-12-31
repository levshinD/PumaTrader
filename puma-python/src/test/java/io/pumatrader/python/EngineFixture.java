// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Pattern;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.Strategy;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The parts of an engine that a strategy needs, recording everything that happens. */
final class EngineFixture {

    static final InstrumentId BTC = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");

    final TestClock clock = new TestClock(0);
    final Cache cache = new Cache();
    final MessageBus bus = new MessageBus(new TraderId("TRADER-001"),
            UUID4.parse("00000000-0000-4000-8000-000000000001"));
    final List<LogLine> log = new ArrayList<>();
    final List<TradingCommand> risk = new ArrayList<>();
    /** Log lines, order events and commands as text, in the order they happened. */
    final List<String> timeline = new ArrayList<>();
    /** What the risk engine does with a command, after it is recorded. */
    Consumer<TradingCommand> riskEngine = _ -> { };

    EngineFixture() {
        bus.registerEndpoint(TradingCommand.class, Switchboard.RISK_ENGINE_QUEUE_EXECUTE,
                Handler.of("risk", command -> {
                    risk.add(command);
                    timeline.add("COMMAND " + command);
                    riskEngine.accept(command);
                }));
        bus.subscribeOrderEvents(Pattern.of("events.order.*"),
                Handler.of("recorder", event -> timeline.add("EVENT " + event)), 10);
    }

    <S extends Strategy> S register(S strategy) {
        strategy.register(new TraderId("TRADER-001"), clock, cache, bus, UuidSource.seeded(7),
                line -> {
                    log.add(line);
                    timeline.add("LOG " + line);
                });
        return strategy;
    }

    void quote(String bid, String ask) {
        clock.advanceTime(clock.timestampNs() + 1_000_000);
        bus.publishQuote(bus.switchboard().quotesTopic(BTC), quoteOf(bid, ask,
                clock.timestampNs()));
        drain();
    }

    /** Runs the queued callbacks, as the runtime does after each operation. */
    void drain() {
        if (bus.callbacks().isQueued()) {
            while (bus.callbacks().drain(100)) {
                // The budget ran out with callbacks left.
            }
        }
    }

    static QuoteTick quoteOf(String bid, String ask, long ts) {
        return new QuoteTick(BTC, Price.parse(bid), Price.parse(ask), Quantity.of(1),
                Quantity.of(2), ts, ts);
    }

    List<String> logged(LogLevel level) {
        return log.stream().filter(line -> line.level() == level).map(LogLine::message).toList();
    }

    /** A file under {@code src/test/python/strategies}. */
    static Path strategyFile(String name) {
        try {
            return Path.of(EngineFixture.class.getResource("/strategies/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
