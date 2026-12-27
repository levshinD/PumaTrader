// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

/**
 * The kernel's publish-to-handler baseline (msgbus.md): a quote published to 1, 10 and 50
 * subscribers on exact or wildcard patterns, the same through the switchboard's topic cache, an
 * untyped publish, and a send to an endpoint. Run with the {@code gc} profiler: the typed publish
 * must allocate nothing.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
@SuppressWarnings("NullAway.Init") // JMH sets the parameters, and setUp the rest, before a run
public class MessageBusBenchmark {

    private static final InstrumentId BTC = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");

    @Param({"1", "10", "50"})
    int subscribers;

    @Param({"exact", "wildcard"})
    String patterns;

    private MessageBus bus;
    private Topic topic;
    private Endpoint endpoint;
    private QuoteTick quote;

    @Setup
    public void setUp(Blackhole blackhole) {
        bus = new MessageBus(new TraderId("TRADER-001"),
                UUID4.parse("00000000-0000-4000-8000-000000000001"));
        topic = bus.switchboard().quotesTopic(BTC);
        Pattern pattern = patterns.equals("exact") ? topic.asPattern()
                : Pattern.of("data.quotes.DERIBIT.*");
        for (int i = 0; i < subscribers; i++) {
            bus.subscribeQuotes(pattern, Handler.of("quotes-" + i, blackhole::consume));
            bus.subscribe(pattern, Handler.of("any-" + i, blackhole::consume));
        }
        endpoint = Endpoint.of("DataEngine.process");
        bus.registerQuoteEndpoint(endpoint, Handler.of("endpoint", blackhole::consume));
        quote = new QuoteTick(BTC, Price.fromRaw(1_000_000_000_000L, 1),
                Price.fromRaw(1_001_000_000_000L, 1), Quantity.of(1), Quantity.of(2), 1, 1);
    }

    @Benchmark
    public void publishQuote() {
        bus.publishQuote(topic, quote);
    }

    @Benchmark
    public void publishQuoteViaSwitchboard() {
        bus.publishQuote(bus.switchboard().quotesTopic(BTC), quote);
    }

    @Benchmark
    public void publishUntyped() {
        bus.publish(topic, quote);
    }

    @Benchmark
    public void sendQuote() {
        bus.sendQuote(endpoint, quote);
    }
}
