// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.BTC;
import static io.pumatrader.python.EngineFixture.quoteOf;
import static io.pumatrader.python.EngineFixture.strategyFile;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** One long session, in Java and in Python, that uses the whole strategy API. */
class PythonSessionTest {

    private static final long SECOND = 1_000_000_000;

    static CryptoPerpetual perpetual() {
        return CryptoPerpetual.builder().instrumentId(BTC).rawSymbol(new Symbol("BTC-PERPETUAL"))
                .baseCurrency(Currency.BTC).quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC).isInverse(true).pricePrecision(1)
                .sizePrecision(0).priceIncrement(Price.parse("0.5"))
                .sizeIncrement(Quantity.parse("1")).tsEvent(0).tsInit(0).build();
    }

    private static List<String> session(Strategy strategy, boolean queued) {
        EngineFixture engine = new EngineFixture();
        engine.clock.advanceTime(10_000);
        engine.bus.callbacks().setQueued(queued);
        CryptoPerpetual instrument = perpetual();
        new SimulatedVenue(engine, instrument);
        engine.register(strategy);
        strategy.start();
        engine.drain();
        publishOneOfEach(engine, instrument);
        answerRequests(engine);
        for (int i = 0; i < 14; i++) {
            engine.advance(SECOND / 2);
            engine.quote("60000.0", "60000.5");
        }
        strategy.stop();
        engine.drain();
        engine.quote("1.0", "2.0");
        engine.advance(10 * SECOND);
        return engine.timeline;
    }

    private static void publishOneOfEach(EngineFixture engine, CryptoPerpetual instrument) {
        var topics = engine.bus.switchboard();
        Price price = Price.parse("60000.5");
        engine.bus.publishTrade(topics.tradesTopic(BTC), new TradeTick(BTC, price,
                Quantity.of(10), AggressorSide.SELL, new TradeId("7"), 1, 2));
        BarType type = BarType.parse(BTC + "-1-MINUTE-LAST-EXTERNAL");
        engine.bus.publishBar(topics.barsTopic(type), new Bar(type, price, price,
                Price.parse("59999.5"), price, Quantity.of(3), 1, 2));
        engine.bus.publishMarkPrice(topics.markPriceTopic(BTC),
                new MarkPriceUpdate(BTC, price, 1, 2));
        engine.bus.publishIndexPrice(topics.indexPriceTopic(BTC),
                new IndexPriceUpdate(BTC, price, 1, 2));
        engine.bus.publishFundingRate(topics.fundingRateTopic(BTC), new FundingRateUpdate(BTC,
                Decimal.parse("0.000125"), 480, 5L, 1, 2));
        engine.bus.publishInstrument(topics.instrumentTopic(BTC), instrument);
        engine.drain();
    }

    private static void answerRequests(EngineFixture engine) {
        UUID4 quotes = engine.requests().get(0).requestId();
        UUID4 trades = engine.requests().get(1).requestId();
        engine.respondWithQuotes(quotes, quoteOf("1.0", "2.0", 1), quoteOf("1.5", "2.5", 2));
        engine.respond(DataResponseEnvelope.terminal(trades, "no such data"));
    }

    private static Strategy python(PythonHost host) {
        return host.load(PythonSpec.of(strategyFile("everything.py"), "EverythingStrategy"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theWholeApiActsExactlyAsInJava(boolean queued) {
        List<String> java = session(new EverythingStrategy(StrategyConfig.defaults()), queued);
        List<String> first;
        List<String> second;
        try (PythonHost host = PythonHost.open(PythonRuntime.fromSystemProperty())) {
            first = session(python(host), queued);
            second = session(python(host), queued);
        }

        assertThat(first).isEqualTo(java);
        assertThat(second).isEqualTo(java);
        assertThat(java).noneMatch(line -> line.contains("ERROR"));
        // Each of these shows that a part of the session did run.
        for (String part : List.of("time beat", "own ", "once", "past [", "no such data", "ended ",
                "updated ", "canceled ", "opened ", "changed ", "closed ", "exit starts",
                "exit ends", "trade ", "bar ", "mark ", "index ", "funding ", "instrument ",
                "SubmitOrderList", "QueryOrder", "QueryAccount", "CancelAllOrders",
                "BatchModifyOrders", "BatchCancelOrders")) {
            assertThat(java).as(part).anyMatch(line -> line.contains(part));
        }
    }
}
