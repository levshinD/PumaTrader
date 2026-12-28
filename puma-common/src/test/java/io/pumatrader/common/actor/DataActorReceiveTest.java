// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import static io.pumatrader.common.actor.ActorFixture.AUDUSD_SIM;
import static io.pumatrader.common.actor.ActorFixture.GBPUSD_SIM;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.types.Price;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Receiving data through a {@link DataActor}'s subscriptions, and tracking its handlers. */
class DataActorReceiveTest {

    private final ActorFixture fixture = new ActorFixture();
    private final TestDataActor actor = fixture.actor();
    private final Instrument btc = InstrumentStubs.linearBtcusdt();
    private final Instrument eth = InstrumentStubs.linearEthusdt();
    private final BarType barType = BarType.parse(AUDUSD_SIM + "-1-MINUTE-LAST-INTERNAL");

    DataActorReceiveTest() {
        actor.start();
    }

    private static MarkPriceUpdate markPrice(String value, long tsEvent, long tsInit) {
        return new MarkPriceUpdate(AUDUSD_SIM, Price.parse(value), tsEvent, tsInit);
    }

    private static IndexPriceUpdate indexPrice(String value, long tsEvent, long tsInit) {
        return new IndexPriceUpdate(AUDUSD_SIM, Price.parse(value), tsEvent, tsInit);
    }

    private static FundingRateUpdate fundingRate(String rate, long tsEvent, long tsInit) {
        return new FundingRateUpdate(AUDUSD_SIM, Decimal.parse(rate), null, null, tsEvent,
                tsInit);
    }

    // -- Subscribe and receive -----------------------------------------------------------------

    @Test
    void subscribeAndReceiveQuotes() {
        actor.subscribeQuotes(AUDUSD_SIM, null, null);

        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 1);
        fixture.publishQuote(AUDUSD_SIM, quote);
        fixture.publishQuote(AUDUSD_SIM, quote);

        assertThat(actor.receivedQuotes).hasSize(2);
    }

    @Test
    void subscribeAndReceiveTrades() {
        actor.subscribeTrades(AUDUSD_SIM, null, null);

        TradeTick trade = ActorFixture.trade(AUDUSD_SIM, 1);
        fixture.publishTrade(AUDUSD_SIM, trade);
        fixture.publishTrade(AUDUSD_SIM, trade);

        assertThat(actor.receivedTrades).hasSize(2);
    }

    @Test
    void subscribeAndReceiveBars() {
        actor.subscribeBars(barType, null, null);

        fixture.publishBar(barType, ActorFixture.bar(barType));

        assertThat(actor.receivedBars).hasSize(1);
    }

    @Test
    void subscribeAndReceiveInstruments() {
        actor.subscribeInstruments(btc.id().venue(), null, null);

        fixture.publishInstrument(btc);
        fixture.publishInstrument(eth);

        assertThat(actor.receivedInstruments).containsExactly(btc, eth);
    }

    @Test
    void subscribeAndReceiveInstrument() {
        actor.subscribeInstrument(btc.id(), null, null);

        var topic = fixture.bus.switchboard().instrumentTopic(btc.id());
        fixture.bus.publishInstrument(topic, btc);
        fixture.bus.publishInstrument(topic, eth);

        assertThat(actor.receivedInstruments).containsExactly(btc, eth);
    }

    @Test
    void subscribeAndReceiveMarkPrices() {
        actor.subscribeMarkPrices(AUDUSD_SIM, null, null);

        MarkPriceUpdate mp1 = markPrice("1.00000", 1, 2);
        fixture.publishMarkPrice(mp1);
        MarkPriceUpdate mp2 = markPrice("1.00010", 3, 4);
        fixture.publishMarkPrice(mp2);

        assertThat(actor.receivedMarkPrices).containsExactly(mp1, mp2);
    }

    @Test
    void subscribeAndReceiveIndexPrices() {
        actor.subscribeIndexPrices(AUDUSD_SIM, null, null);

        IndexPriceUpdate ip = indexPrice("1.00000", 1, 2);
        fixture.publishIndexPrice(ip);

        assertThat(actor.receivedIndexPrices).containsExactly(ip);
    }

    @Test
    void subscribeAndReceiveFundingRates() {
        actor.subscribeFundingRates(AUDUSD_SIM, null, null);

        FundingRateUpdate fr1 = fundingRate("0.0001", 1, 2);
        fixture.publishFundingRate(fr1);
        FundingRateUpdate fr2 = fundingRate("0.0002", 3, 4);
        fixture.publishFundingRate(fr2);

        assertThat(actor.receivedFundingRates).containsExactly(fr1, fr2);
    }

    // -- Unsubscribe ---------------------------------------------------------------------------

    @Test
    void unsubscribeQuotes() {
        actor.subscribeQuotes(AUDUSD_SIM, null, null);
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 1);
        fixture.publishQuote(AUDUSD_SIM, quote);
        fixture.publishQuote(AUDUSD_SIM, quote);

        actor.unsubscribeQuotes(AUDUSD_SIM, null, null);
        fixture.publishQuote(AUDUSD_SIM, quote);
        fixture.publishQuote(AUDUSD_SIM, quote);

        assertThat(actor.receivedQuotes).hasSize(2);
    }

    @Test
    void unsubscribeTrades() {
        actor.subscribeTrades(AUDUSD_SIM, null, null);
        TradeTick trade = ActorFixture.trade(AUDUSD_SIM, 1);
        fixture.publishTrade(AUDUSD_SIM, trade);
        fixture.publishTrade(AUDUSD_SIM, trade);

        actor.unsubscribeTrades(AUDUSD_SIM, null, null);
        fixture.publishTrade(AUDUSD_SIM, trade);
        fixture.publishTrade(AUDUSD_SIM, trade);

        assertThat(actor.receivedTrades).hasSize(2);
    }

    @Test
    void unsubscribeBars() {
        actor.subscribeBars(barType, null, null);
        Bar bar = ActorFixture.bar(barType);
        fixture.publishBar(barType, bar);

        actor.unsubscribeBars(barType, null, null);
        fixture.publishBar(barType, bar);
        fixture.publishBar(barType, bar);

        assertThat(actor.receivedBars).hasSize(1);
    }

    @Test
    void unsubscribeInstruments() {
        actor.subscribeInstruments(btc.id().venue(), null, null);
        fixture.publishInstrument(btc);
        fixture.publishInstrument(eth);
        assertThat(actor.receivedInstruments).hasSize(2);

        actor.unsubscribeInstruments(btc.id().venue(), null, null);
        fixture.publishInstrument(btc);
        fixture.publishInstrument(eth);

        assertThat(actor.receivedInstruments).hasSize(2);
    }

    @Test
    void unsubscribeInstrument() {
        actor.subscribeInstrument(btc.id(), null, null);
        var topic = fixture.bus.switchboard().instrumentTopic(btc.id());
        fixture.bus.publishInstrument(topic, btc);
        fixture.bus.publishInstrument(topic, eth);
        assertThat(actor.receivedInstruments).hasSize(2);

        actor.unsubscribeInstrument(btc.id(), null, null);
        fixture.bus.publishInstrument(topic, btc);
        fixture.bus.publishInstrument(topic, eth);

        assertThat(actor.receivedInstruments).hasSize(2);
    }

    @Test
    void unsubscribeMarkPrices() {
        actor.subscribeMarkPrices(AUDUSD_SIM, null, null);
        fixture.publishMarkPrice(markPrice("1.00000", 1, 2));
        fixture.publishMarkPrice(markPrice("1.00010", 3, 4));
        assertThat(actor.receivedMarkPrices).hasSize(2);

        actor.unsubscribeMarkPrices(AUDUSD_SIM, null, null);
        fixture.publishMarkPrice(markPrice("1.00020", 5, 6));
        fixture.publishMarkPrice(markPrice("1.00030", 7, 8));

        assertThat(actor.receivedMarkPrices).hasSize(2);
    }

    @Test
    void unsubscribeIndexPrices() {
        actor.subscribeIndexPrices(AUDUSD_SIM, null, null);
        fixture.publishIndexPrice(indexPrice("1.00000", 1, 2));
        assertThat(actor.receivedIndexPrices).hasSize(1);

        actor.unsubscribeIndexPrices(AUDUSD_SIM, null, null);
        fixture.publishIndexPrice(indexPrice("1.00010", 3, 4));

        assertThat(actor.receivedIndexPrices).hasSize(1);
    }

    @Test
    void unsubscribeFundingRates() {
        actor.subscribeFundingRates(AUDUSD_SIM, null, null);
        fixture.publishFundingRate(fundingRate("0.0001", 1, 2));
        assertThat(actor.receivedFundingRates).hasSize(1);

        actor.unsubscribeFundingRates(AUDUSD_SIM, null, null);
        fixture.publishFundingRate(fundingRate("0.0002", 3, 4));

        assertThat(actor.receivedFundingRates).hasSize(1);
    }

    // -- Handler tracking ----------------------------------------------------------------------

    @Test
    void dataActorCoreTracksQuoteHandlers() {
        assertThat(actor.quoteHandlerCount()).isZero();

        actor.subscribeQuotes(AUDUSD_SIM, null, null);

        assertThat(actor.quoteHandlerCount()).isEqualTo(1);
        assertThat(actor.hasQuoteHandler(fixture.quotesTopic(AUDUSD_SIM))).isTrue();
    }

    @Test
    void dataActorCoreRemovesQuoteHandlerOnUnsubscribe() {
        actor.subscribeQuotes(AUDUSD_SIM, null, null);
        assertThat(actor.quoteHandlerCount()).isEqualTo(1);

        actor.unsubscribeQuotes(AUDUSD_SIM, null, null);

        assertThat(actor.quoteHandlerCount()).isZero();
        assertThat(actor.hasQuoteHandler(fixture.quotesTopic(AUDUSD_SIM))).isFalse();
    }

    @Test
    void dataActorCoreTracksTradeHandlers() {
        assertThat(actor.tradeHandlerCount()).isZero();

        actor.subscribeTrades(AUDUSD_SIM, null, null);

        assertThat(actor.tradeHandlerCount()).isEqualTo(1);
        assertThat(actor.hasTradeHandler(fixture.tradesTopic(AUDUSD_SIM))).isTrue();
    }

    @Test
    void dataActorCoreRemovesTradeHandlerOnUnsubscribe() {
        actor.subscribeTrades(AUDUSD_SIM, null, null);
        assertThat(actor.tradeHandlerCount()).isEqualTo(1);

        actor.unsubscribeTrades(AUDUSD_SIM, null, null);

        assertThat(actor.tradeHandlerCount()).isZero();
        assertThat(actor.hasTradeHandler(fixture.tradesTopic(AUDUSD_SIM))).isFalse();
    }

    @Test
    void dataActorCoreTracksBarHandlers() {
        assertThat(actor.barHandlerCount()).isZero();

        actor.subscribeBars(barType, null, null);

        assertThat(actor.barHandlerCount()).isEqualTo(1);
        assertThat(actor.hasBarHandler(fixture.bus.switchboard().barsTopic(barType).value()))
                .isTrue();
    }

    @Test
    void dataActorCoreRemovesBarHandlerOnUnsubscribe() {
        actor.subscribeBars(barType, null, null);
        assertThat(actor.barHandlerCount()).isEqualTo(1);

        actor.unsubscribeBars(barType, null, null);

        assertThat(actor.barHandlerCount()).isZero();
        assertThat(actor.hasBarHandler(fixture.bus.switchboard().barsTopic(barType).value()))
                .isFalse();
    }

    @Test
    void dataActorCoreMultipleSubscriptionsTracked() {
        actor.subscribeQuotes(AUDUSD_SIM, null, null);
        actor.subscribeQuotes(GBPUSD_SIM, null, null);
        actor.subscribeTrades(AUDUSD_SIM, null, null);

        assertThat(actor.quoteHandlerCount()).isEqualTo(2);
        assertThat(actor.tradeHandlerCount()).isEqualTo(1);

        actor.unsubscribeQuotes(AUDUSD_SIM, null, null);

        assertThat(actor.quoteHandlerCount()).isEqualTo(1);
        assertThat(actor.tradeHandlerCount()).isEqualTo(1);
        assertThat(actor.hasQuoteHandler(fixture.quotesTopic(AUDUSD_SIM))).isFalse();
        assertThat(actor.hasQuoteHandler(fixture.quotesTopic(GBPUSD_SIM))).isTrue();
    }

    @Test
    void releaseSubscriptionsRemovesEveryHandlerFamilyAndIsIdempotent() {
        actor.subscribeInstrument(AUDUSD_SIM, null, null);
        actor.subscribeQuotes(AUDUSD_SIM, null, null);
        actor.subscribeTrades(AUDUSD_SIM, null, null);
        actor.subscribeBars(barType, null, null);
        actor.subscribeMarkPrices(AUDUSD_SIM, null, null);
        actor.subscribeIndexPrices(AUDUSD_SIM, null, null);
        actor.subscribeFundingRates(AUDUSD_SIM, null, null);

        assertThat(busCounts()).containsOnly(1);

        actor.releaseSubscriptions();
        actor.releaseSubscriptions();

        assertThat(busCounts()).containsOnly(0);
        assertThat(List.of(actor.instrumentHandlerCount(), actor.quoteHandlerCount(),
                actor.tradeHandlerCount(), actor.barHandlerCount(), actor.markPriceHandlerCount(),
                actor.indexPriceHandlerCount(), actor.fundingRateHandlerCount()))
                .containsOnly(0);
    }

    private List<Integer> busCounts() {
        var bus = fixture.bus;
        return List.of(bus.patterns(Instrument.class).size(), bus.patterns(QuoteTick.class).size(),
                bus.patterns(TradeTick.class).size(), bus.patterns(Bar.class).size(),
                bus.patterns(MarkPriceUpdate.class).size(),
                bus.patterns(IndexPriceUpdate.class).size(),
                bus.patterns(FundingRateUpdate.class).size());
    }
}
