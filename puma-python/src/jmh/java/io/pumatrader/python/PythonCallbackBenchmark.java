// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.messages.execution.TradingCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.common.msgbus.Topic;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * What a quote costs, from its publication until the strategy has handled it, for the same handlers
 * in Java and in Python (python-host.md).
 *
 * <ul>
 *   <li>{@code Empty}: does nothing.
 *   <li>{@code Reads}: subtracts the bid price from the ask price.
 *   <li>{@code Submits}: builds a market order and submits it.
 * </ul>
 *
 * <p>The engine is rebuilt for each iteration, because every submitted order stays in the cache.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
@SuppressWarnings("NullAway.Init") // JMH sets the parameters, and setUp the rest, before a run
public class PythonCallbackBenchmark {

    private static final InstrumentId BTC = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");

    @Param({"java", "python"})
    String language;

    @Param({"Empty", "Reads", "Submits"})
    String handler;

    private PythonHost host;
    private MessageBus bus;
    private Topic topic;
    private QuoteTick quote;

    @Setup(Level.Iteration)
    public void setUp(Blackhole blackhole) throws IOException {
        TraderId trader = new TraderId("TRADER-001");
        bus = new MessageBus(trader, UUID4.parse("00000000-0000-4000-8000-000000000001"));
        bus.registerEndpoint(TradingCommand.class, Switchboard.RISK_ENGINE_QUEUE_EXECUTE,
                Handler.of("risk", blackhole::consume));
        Strategy strategy = language.equals("java") ? javaStrategy(blackhole) : pythonStrategy();
        strategy.register(trader, new TestClock(0), new Cache(), bus, UuidSource.seeded(7),
                blackhole::consume);
        strategy.start();
        strategy.subscribeQuotes(BTC, null, null);
        topic = bus.switchboard().quotesTopic(BTC);
        quote = new QuoteTick(BTC, Price.parse("60000.0"), Price.parse("60000.5"),
                Quantity.of(1), Quantity.of(2), 1, 1);
    }

    @TearDown(Level.Iteration)
    public void tearDown() {
        if (host != null) {
            host.close();
        }
    }

    private Strategy pythonStrategy() throws IOException {
        host = PythonHost.open(PythonRuntime.fromSystemProperty());
        // JMH runs from a jar, and a strategy is loaded from a file.
        Path file = Files.createTempFile("callbacks", ".py");
        try (InputStream source = PythonCallbackBenchmark.class
                .getResourceAsStream("/strategies/callbacks.py")) {
            Files.copy(source, file, StandardCopyOption.REPLACE_EXISTING);
            return host.load(new PythonStrategySpec(file, handler, "Quiet", Map.of()));
        } finally {
            Files.delete(file);
        }
    }

    private Strategy javaStrategy(Blackhole blackhole) {
        StrategyConfig config = StrategyConfig.builder().logEvents(false).logCommands(false)
                .build();
        return switch (handler) {
            case "Empty" -> new Empty(config);
            case "Reads" -> new Reads(config, blackhole);
            case "Submits" -> new Submits(config);
            default -> throw new IllegalStateException(handler);
        };
    }

    @Benchmark
    public void quote() {
        bus.publishQuote(topic, quote);
    }

    private static class Empty extends Strategy {

        Empty(StrategyConfig config) {
            super(config);
        }

        @Override
        protected void onStart() {}

        @Override
        protected void onQuote(QuoteTick quote) {}
    }

    private static final class Reads extends Empty {

        private final Blackhole blackhole;

        Reads(StrategyConfig config, Blackhole blackhole) {
            super(config);
            this.blackhole = blackhole;
        }

        @Override
        protected void onQuote(QuoteTick quote) {
            blackhole.consume(quote.askPrice().subtract(quote.bidPrice()));
        }
    }

    private static final class Submits extends Empty {

        private static final Quantity SIZE = Quantity.of(10);

        Submits(StrategyConfig config) {
            super(config);
        }

        @Override
        protected void onQuote(QuoteTick quote) {
            submitOrder(orderFactory().market(BTC, OrderSide.BUY, SIZE).build());
        }
    }
}
