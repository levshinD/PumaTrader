// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.BTC;
import static io.pumatrader.python.EngineFixture.strategyFile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.core.Decimal;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Python strategies in the engine: the path from a quote to an order, hooks and failures. */
class PythonStrategyTest {

    private PythonHost host;

    @BeforeEach
    void open() {
        host = PythonHost.open(PythonRuntime.fromSystemProperty());
    }

    @AfterEach
    void close() {
        host.close();
    }

    private PythonStrategy load(String name) {
        return host.load(PythonStrategySpec.of(strategyFile("cases.py"), name));
    }

    /** The strategy of {@code quote_buyer.py}, in Java. */
    private static final class QuoteBuyer extends Strategy {

        private int quotes;

        QuoteBuyer() {
            super(StrategyConfig.defaults());
        }

        @Override
        protected void onStart() {
            log().info("starting");
            subscribeQuotes(BTC, null, null);
        }

        @Override
        protected void onQuote(QuoteTick quote) {
            quotes++;
            Price spread = quote.askPrice().subtract(quote.bidPrice());
            log().info("quote " + quotes + " spread " + spread);
            if (spread.compareTo(Price.parse("0.5")) <= 0) {
                Order order = orderFactory().market(BTC, OrderSide.BUY, Quantity.parse("10"))
                        .tags(List.of("narrow")).build();
                submitOrder(order);
                log().info("submitted " + order.clientOrderId() + " " + order.quantity());
            }
        }

        @Override
        protected void onStop() {
            unsubscribeQuotes(BTC, null, null);
            log().info("stopped after " + quotes);
        }
    }

    private PythonStrategy quoteBuyer() {
        return host.load(new PythonStrategySpec(strategyFile("quote_buyer.py"), "QuoteBuyer",
                "QuoteBuyerConfig", Map.of("instrument_id", BTC, "trade_size",
                        Quantity.parse("10"), "max_spread", Decimal.parse("0.5"))));
    }

    private static List<String> session(Strategy strategy, boolean queued) {
        EngineFixture engine = new EngineFixture();
        engine.bus.callbacks().setQueued(queued);
        engine.register(strategy);
        strategy.start();
        Random random = new Random(11);
        for (int i = 0; i < 200; i++) {
            int bid = 60_000_00 + random.nextInt(100);
            engine.quote(Decimal.of(bid, 2).toString(),
                    Decimal.of(bid + random.nextInt(100), 2).toString());
        }
        strategy.stop();
        engine.quote("60000.0", "60000.1");
        assertThat(engine.risk).hasSizeBetween(50, 150);
        return engine.timeline;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aPythonStrategyActsExactlyAsTheSameOneInJava(boolean queued) {
        List<String> python = session(quoteBuyer(), queued);

        assertThat(python).isEqualTo(session(new QuoteBuyer(), queued));
        assertThat(session(quoteBuyer(), queued)).isEqualTo(python);
    }

    @Test
    void namesTheStrategyAfterItsPythonClass() {
        assertThat(quoteBuyer().strategyId()).isEqualTo(new StrategyId("QuoteBuyer-000"));
    }

    @Test
    void runsEveryLifecycleHookInItsState() {
        EngineFixture engine = new EngineFixture();
        PythonStrategy strategy = engine.register(load("Lifecycle"));
        strategy.start();
        strategy.stop();
        strategy.resume();
        strategy.degrade();
        strategy.stop();
        strategy.reset();
        strategy.dispose();
        PythonStrategy faulted = engine.register(load("Lifecycle"));
        faulted.start();
        faulted.fault();

        assertThat(engine.logged(LogLevel.INFO).stream().filter(line -> !line.startsWith("Start")))
                .containsExactly("on_start STARTING",
                        "(None, ComponentState.PRE_INITIALIZED, False) TRADER-001 Lifecycle-000",
                        "on_stop STOPPING", "on_resume RESUMING", "on_degrade DEGRADING",
                        "on_stop STOPPING", "on_reset RESETTING", "on_dispose DISPOSING",
                        "on_start STARTING",
                        "(None, ComponentState.PRE_INITIALIZED, False) TRADER-001 Lifecycle-000",
                        "on_fault FAULTING");
        assertThat(strategy.state()).isEqualTo(ComponentState.DISPOSED);
    }

    @Test
    void warnsForAHookThatIsNotOverriddenAsAJavaStrategyDoes() {
        EngineFixture python = new EngineFixture();
        PythonStrategy quiet = python.register(load("Quiet"));
        quiet.start();
        python.quote("1", "2");
        quiet.stop();

        assertThat(python.logged(LogLevel.WARN)).hasSize(2)
                .satisfiesExactly(line -> assertThat(line).contains("`on_start`"),
                        line -> assertThat(line).contains("`on_stop`"));
        assertThat(python.logged(LogLevel.ERROR)).isEmpty();
    }

    /** The engine and a running {@code Failing} strategy, after a quote that chooses a failure. */
    private EngineFixture failing(int kind) {
        EngineFixture engine = new EngineFixture();
        PythonStrategy strategy = engine.register(load("Failing"));
        strategy.start();
        engine.quote(kind + ".00", "20.00");
        return engine;
    }

    private static void assertStillRuns(EngineFixture engine) {
        engine.quote("10.00", "20.00");
        assertThat(engine.logged(LogLevel.INFO)).last().isEqualTo("fine 10");
    }

    @Test
    void logsAPythonErrorWithItsTracebackAndGoesOn() {
        EngineFixture engine = failing(1);

        assertThat(engine.logged(LogLevel.ERROR)).singleElement().asString()
                .startsWith("""
                        Failing-000.on_quote failed: ValueError: bad value \u20ac \uD83D\uDE00
                        Traceback (most recent call last):
                        """)
                .contains("cases.py\", line ", "in on_quote",
                        "raise ValueError(\"bad value \\u20ac \\U0001F600\")")
                .doesNotContain("_host.py")
                .endsWith("ValueError: bad value \u20ac \uD83D\uDE00");
        assertStillRuns(engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 SystemExit: 3", "3 SystemExit", "4 KeyboardInterrupt",
            "5 ValueError: outer", "6 RecursionError: maximum recursion depth exceeded",
            "7 ValueError: lone surrogate \\ud800"})
    void noPythonErrorEndsTheEngine(String text) {
        int space = text.indexOf(' ');
        EngineFixture engine = failing(Integer.parseInt(text.substring(0, space)));

        assertThat(engine.logged(LogLevel.ERROR)).singleElement().asString()
                .startsWith("Failing-000.on_quote failed: " + text.substring(space + 1));
        assertStillRuns(engine);
    }

    @Test
    void showsTheCauseOfAPythonError() {
        assertThat(failing(5).logged(LogLevel.ERROR)).singleElement().asString()
                .contains("KeyError: 'inner'", "direct cause of the following exception");
    }

    @Test
    void aRefusedCommandRaisesTheEnginesMessageInPython() {
        EngineFixture engine = failing(8);

        assertThat(engine.risk).isEmpty();
        assertThat(engine.logged(LogLevel.ERROR)).singleElement().asString()
                .startsWith("Failing-000.on_quote failed: RuntimeError: ")
                .contains("algorithm")
                .doesNotContain("java.lang", "During handling");
    }

    @Test
    void aJavaErrorPassesThroughPythonUnchanged() {
        EngineFixture engine = new EngineFixture();
        AssertionError error = new AssertionError("engine fault");
        engine.riskEngine = _ -> {
            throw error;
        };
        engine.register(load("Failing")).start();

        assertThatThrownBy(() -> engine.quote("9.00", "20.00")).isSameAs(error);
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    @Test
    void anErrorInOnStartReachesTheCaller() {
        PythonStrategy strategy = new EngineFixture().register(load("FailingStart"));

        assertThatThrownBy(strategy::start).isInstanceOf(PythonExecutionException.class)
                .hasMessageStartingWith("FailingStart-000.on_start failed: SystemExit: no start");
        assertThat(strategy.state()).isEqualTo(ComponentState.STARTING);
    }

    @Test
    void aPlainConfigGivesTheStrategyItsIdentityAndEveryValueKind() {
        EngineFixture engine = new EngineFixture();
        Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("text", "a");
        values.put("flag", true);
        values.put("count", 3L);
        values.put("small", 4);
        values.put("ratio", 0.5);
        values.put("exact", Decimal.parse("1.10"));
        values.put("side", OrderSide.SELL);
        values.put("ids", new ArrayList<>(List.of(BTC, Price.parse("1.50"))));
        PythonStrategy strategy = host.load(new PythonStrategySpec(strategyFile("cases.py"),
                "Configured", "AnyConfig", values));
        engine.register(strategy).start();

        assertThat(strategy.strategyId()).isEqualTo(new StrategyId("Configured-007"));
        assertThat(strategy.strategyConfig().logCommands()).isFalse();
        assertThat(engine.logged(LogLevel.INFO)).last().isEqualTo("{'text': 'a', 'flag': True, "
                + "'count': 3, 'small': 4, 'ratio': 0.5, 'exact': Decimal('1.10'), "
                + "'side': OrderSide.SELL, 'ids': [InstrumentId('BTC-PERPETUAL.DERIBIT'), "
                + "Price(1.50)]}");
    }

    private List<String> factoryProbe(Map<String, Object> config) {
        EngineFixture engine = new EngineFixture();
        engine.register(host.load(new PythonStrategySpec(strategyFile("cases.py"), "FactoryProbe",
                "StrategyConfig", config))).start();
        return engine.logged(LogLevel.INFO);
    }

    /**
     * {@code test_strategy_order_factory_returns_registered_factory},
     * {@code test_order_factory_exposes_read_only_identity} and
     * {@code test_registered_strategy_order_factory_uses_configured_identity_and_id_format}.
     */
    @Test
    void theOrderFactoryHasTheStrategysIdentityAndIdFormat() {
        Map<String, Object> plain = Map.of("strategy_id", new StrategyId("FORMAT-007"),
                "use_hyphens_in_client_order_ids", false);
        assertThat(factoryProbe(plain)).contains("trader_id TRADER-001",
                "strategy_id FORMAT-007", "MarketOrder OrderSide.BUY Quantity(5)")
                .anyMatch(line -> line.startsWith("ValueError") && line.contains("GTD"))
                .last().asString().matches("O19700101000000001007\\d O19700101000000001007\\d 3 0");

        Map<String, Object> uuids = new java.util.HashMap<>(plain);
        uuids.put("use_uuid_client_order_ids", true);
        assertThat(factoryProbe(uuids)).last().asString()
                .matches("[0-9a-f]{32} [0-9a-f]{32} \\d 0");
    }

    /** {@code test_python_stop_stops_immediately_when_manage_stop_disabled}. */
    @Test
    void stopStopsAtOnce() {
        EngineFixture engine = new EngineFixture();
        PythonStrategy strategy = engine.register(load("Stops"));
        strategy.start();
        engine.quote("1", "2");

        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertThat(engine.logged(LogLevel.INFO)).containsSubsequence("on_stop STOPPING",
                "after stop() STOPPED False");
    }

    /** {@code test_python_stop_defers_when_manage_stop_enabled}. */
    @Test
    void aManagedStopWaitsForTheMarketExit() {
        EngineFixture engine = new EngineFixture();
        PythonStrategy strategy = engine.register(host.load(new PythonStrategySpec(
                strategyFile("cases.py"), "Stops", "ManagedStop", Map.of())));
        strategy.start();
        engine.quote("1", "2");

        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
        assertThat(strategy.isExiting()).isTrue();
        assertThat(engine.logged(LogLevel.INFO)).contains("after stop() RUNNING True")
                .doesNotContain("on_stop STOPPING");
    }

    /** {@code test_python_stop_from_registered_start_runs_hook}. */
    @Test
    void stopInOnStartStopsAndFailsTheStart() {
        EngineFixture engine = new EngineFixture();
        PythonStrategy strategy = engine.register(load("StopsInStart"));

        assertThatThrownBy(strategy::start).isInstanceOf(IllegalStateException.class);
        assertThat(strategy.state()).isEqualTo(ComponentState.STOPPED);
        assertThat(engine.logged(LogLevel.INFO)).contains("on_stop STOPPING");
    }

    /** Native packages must survive closing the host and opening another. */
    @Test
    void numpyWorksInEveryHost() {
        for (int i = 0; i < 3; i++) {
            EngineFixture engine = new EngineFixture();
            engine.register(load("UsesNumpy")).start();
            assertThat(engine.logged(LogLevel.INFO)).last().isEqualTo("3.0 5.787918");
            host.close();
            host = PythonHost.open(PythonRuntime.fromSystemProperty());
        }
    }

    /** {@code test_registering_a_strategy_with_a_separator_in_its_order_id_tag_is_rejected}. */
    @Test
    void refusesASeparatorInAPlainConfigsTag() {
        assertThatThrownBy(() -> host.load(new PythonStrategySpec(strategyFile("cases.py"),
                "Configured", "PlainTag", Map.of("order_id_tag", "A-B"))))
                .isInstanceOf(PythonExecutionException.class)
                .hasMessageContaining("cannot contain the '-' strategy ID separator, was 'A-B'");
    }

    @Test
    void refusesAnUnknownConfigValue() {
        assertThatThrownBy(() -> host.load(new PythonStrategySpec(strategyFile("cases.py"),
                "Configured", "AnyConfig", Map.of("thread", Thread.currentThread()))))
                .isInstanceOf(PythonExecutionException.class)
                .hasMessageContaining("Unsupported config value of type java.lang.Thread");
    }

    @Test
    void refusesHooksTheEngineDoesNotCallYet() {
        assertThatThrownBy(() -> load("WantsBars")).isInstanceOf(PythonExecutionException.class)
                .hasMessageContaining("NotImplementedError: WantsBars overrides hooks that are not "
                        + "supported yet: on_bar, on_order_filled");
    }

    @Test
    void theStrategyOutlivesItsHostOnlyAsADeadObject() {
        PythonStrategy strategy = new EngineFixture().register(load("Lifecycle"));
        host.close();

        assertThatThrownBy(strategy::start).isInstanceOf(RuntimeException.class);
        assertThatIllegalStateException().isThrownBy(() -> load("Quiet"))
                .withMessage("The Python host is closed");
    }
}
