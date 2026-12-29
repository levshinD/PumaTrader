// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.logging.RecordingLogSink;
import io.pumatrader.common.messages.data.DataCommand;
import io.pumatrader.common.messages.data.DataResponse;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.RequestCommand;
import io.pumatrader.common.messages.data.SubscribeCommand;
import io.pumatrader.common.messages.data.UnsubscribeCommand;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;

/**
 * What upstream's actor tests share: a clock, a cache, a bus with a recording endpoint on
 * {@code DataEngine.queue_execute} (upstream's message-saving handler), and a seeded ID source.
 */
final class ActorFixture {

    /** Upstream's {@code TraderId::test_default()}. */
    static final TraderId TRADER = new TraderId("TRADER-001");
    static final InstrumentId AUDUSD_SIM = InstrumentId.parse("AUD/USD.SIM");
    static final InstrumentId GBPUSD_SIM = InstrumentId.parse("GBP/USD.SIM");

    final TestClock clock = new TestClock(1);
    final Cache cache = new Cache();
    final MessageBus bus =
            new MessageBus(TRADER, UUID4.parse("00000000-0000-4000-8000-000000000001"));
    final RecordingLogSink sink = new RecordingLogSink();
    final List<DataCommand> commands = new ArrayList<>();

    ActorFixture() {
        bus.registerEndpoint(DataCommand.class, Switchboard.DATA_ENGINE_QUEUE_EXECUTE,
                Handler.of("saver", commands::add));
    }

    /** Registers {@code actor} with this fixture's dependencies. */
    <A extends DataActor> A register(A actor) {
        actor.register(TRADER, clock, cache, bus, UuidSource.seeded(7), sink);
        return actor;
    }

    /** A registered {@link TestDataActor} with the default config. */
    TestDataActor actor() {
        return register(new TestDataActor());
    }

    List<SubscribeCommand> subscribes() {
        return commands.stream().filter(SubscribeCommand.class::isInstance)
                .map(SubscribeCommand.class::cast).toList();
    }

    List<UnsubscribeCommand> unsubscribes() {
        return commands.stream().filter(UnsubscribeCommand.class::isInstance)
                .map(UnsubscribeCommand.class::cast).toList();
    }

    void publishQuote(InstrumentId id, QuoteTick quote) {
        bus.publishQuote(bus.switchboard().quotesTopic(id), quote);
    }

    void publishTrade(InstrumentId id, TradeTick trade) {
        bus.publishTrade(bus.switchboard().tradesTopic(id), trade);
    }

    void publishBar(BarType barType, Bar bar) {
        bus.publishBar(bus.switchboard().barsTopic(barType), bar);
    }

    void publishInstrument(Instrument instrument) {
        bus.publishInstrument(bus.switchboard().instrumentTopic(instrument.id()), instrument);
    }

    void publishMarkPrice(MarkPriceUpdate update) {
        bus.publishMarkPrice(bus.switchboard().markPriceTopic(update.instrumentId()), update);
    }

    void publishIndexPrice(IndexPriceUpdate update) {
        bus.publishIndexPrice(bus.switchboard().indexPriceTopic(update.instrumentId()), update);
    }

    void publishFundingRate(FundingRateUpdate update) {
        bus.publishFundingRate(bus.switchboard().fundingRateTopic(update.instrumentId()),
                update);
    }

    /** Upstream's {@code send_response}: a completing response for {@code requestId}. */
    void respond(UUID4 requestId, DataResponse response) {
        bus.sendResponse(requestId, response);
    }

    /** Upstream's {@code send_response_envelope}. */
    void respond(DataResponseEnvelope envelope) {
        bus.sendResponse(envelope.correlationId(), envelope, envelope.completed());
    }

    List<RequestCommand> requests() {
        return commands.stream().filter(RequestCommand.class::isInstance)
                .map(RequestCommand.class::cast).toList();
    }

    String quotesTopic(InstrumentId id) {
        return bus.switchboard().quotesTopic(id).value();
    }

    String tradesTopic(InstrumentId id) {
        return bus.switchboard().tradesTopic(id).value();
    }

    static QuoteTick quote(InstrumentId id, long tsInit) {
        return new QuoteTick(id, Price.parse("1.00000"), Price.parse("1.00010"), Quantity.of(1),
                Quantity.of(1), tsInit, tsInit);
    }

    static TradeTick trade(InstrumentId id, long tsInit) {
        return new TradeTick(id, Price.parse("1.00000"), Quantity.of(1), AggressorSide.BUY,
                new TradeId("T-" + tsInit), tsInit, tsInit);
    }

    static Bar bar(BarType barType) {
        Price price = Price.parse("1.00000");
        return new Bar(barType, price, price, price, price, Quantity.of(1), 60_000_000_000L,
                60_000_000_000L);
    }

    /** Params with one integer entry, as upstream's {@code {"key": value}}. */
    static Params params(String key, long value) {
        return Params.builder().put(key, value).build();
    }
}
