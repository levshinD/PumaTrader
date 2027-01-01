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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.actor.DataActor;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.data.BarsResponse;
import io.pumatrader.common.messages.data.DataResponse;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.FundingRatesResponse;
import io.pumatrader.common.messages.data.InstrumentResponse;
import io.pumatrader.common.messages.data.TradesResponse;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.position.PositionEvent;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import io.pumatrader.trading.Strategy;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Python actors, and the timers, requests and saved state that strategies share with them. */
class PythonActorTest {

    private static final long SECOND = 1_000_000_000;
    private static final ClientId CLIENT = new ClientId("DERIBIT");

    private final EngineFixture engine = new EngineFixture();
    private PythonHost host;

    @BeforeEach
    void open() {
        host = PythonHost.open(PythonRuntime.fromSystemProperty());
    }

    @AfterEach
    void close() {
        host.close();
    }

    private PythonActor actor(String name) {
        return host.loadActor(PythonSpec.of(strategyFile("actors.py"), name));
    }

    private PythonStrategy strategy(String name) {
        return host.load(PythonSpec.of(strategyFile("actors.py"), name));
    }

    /** Registers and starts a component, and forgets what it logged. */
    private <A extends DataActor> A started(A component) {
        engine.register(component);
        component.start();
        engine.drain();
        return component;
    }

    /** The component's own lines, without those of commands and states. */
    private List<String> said() {
        return engine.logged(LogLevel.INFO).stream()
                .filter(line -> !line.startsWith("[") && !line.startsWith("Start")).toList();
    }

    private void respond(UUID4 id, DataResponse response) {
        engine.respond(DataResponseEnvelope.of(response, true, null));
        assertThat(response.correlationId()).isEqualTo(id);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anActorReceivesEveryKindOfData(boolean queued) {
        engine.bus.callbacks().setQueued(queued);
        PythonActor actor = started(actor("Recorder"));
        assertThat(actor.componentId()).isEqualTo(new ComponentId("Recorder"));
        var topics = engine.bus.switchboard();
        Price price = Price.parse("1.0");
        BarType type = BarType.parse(BTC + "-1-MINUTE-LAST-EXTERNAL");
        var trade = new TradeTick(BTC, price, Quantity.of(1), AggressorSide.BUY, new TradeId("1"),
                1, 2);
        var bar = new Bar(type, price, price, price, price, Quantity.of(1), 1, 2);
        var funding = new FundingRateUpdate(BTC, Decimal.parse("0.1"), null, null, 1, 2);

        engine.quote("1.0", "2.0");
        engine.bus.publishTrade(topics.tradesTopic(BTC), trade);
        engine.bus.publishBar(topics.barsTopic(type), bar);
        engine.bus.publishMarkPrice(topics.markPriceTopic(BTC),
                new MarkPriceUpdate(BTC, price, 1, 2));
        engine.bus.publishIndexPrice(topics.indexPriceTopic(BTC),
                new IndexPriceUpdate(BTC, price, 1, 2));
        engine.bus.publishFundingRate(topics.fundingRateTopic(BTC), funding);
        engine.bus.publishInstrument(topics.instrumentTopic(BTC), PythonSessionTest.perpetual());
        engine.drain();
        engine.advance(SECOND);
        List<UUID4> ids = engine.requests().stream().map(r -> r.requestId()).toList();
        engine.respondWithQuotes(ids.get(0), quoteOf("1.0", "2.0", 1));
        respond(ids.get(1), new TradesResponse(ids.get(1), CLIENT, BTC, List.of(trade), null, null,
                3, null));
        respond(ids.get(2), new FundingRatesResponse(ids.get(2), CLIENT, BTC, List.of(funding),
                null, null, 3, null));
        respond(ids.get(3), new BarsResponse(ids.get(3), CLIENT, type, List.of(bar), null, null,
                3, null));
        respond(ids.get(4), new InstrumentResponse(ids.get(4), CLIENT, BTC,
                PythonSessionTest.perpetual(), null, null, 3, null));
        actor.stop();

        assertThat(said()).containsExactly("on_quote QuoteTick QuoteTick",
                "on_trade TradeTick TradeTick", "on_bar Bar Bar",
                "on_mark_price MarkPriceUpdate MarkPriceUpdate",
                "on_index_price IndexPriceUpdate IndexPriceUpdate",
                "on_funding_rate FundingRateUpdate FundingRateUpdate",
                "on_instrument CryptoPerpetual CryptoPerpetual",
                "on_time_event TimeEvent TimeEvent", "on_historical_quotes list QuoteTick",
                "on_historical_trades list TradeTick",
                "on_historical_funding_rates list FundingRateUpdate",
                "on_historical_bars list Bar", "on_instrument CryptoPerpetual CryptoPerpetual",
                "on_stop");
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    @Test
    void anActorTakesItsIdAndLogSettingsFromItsConfig() {
        var values = new LinkedHashMap<String, Object>();
        values.put("size", 3);
        values.put("actor_id", new ComponentId("MINE"));
        values.put("log_commands", false);
        PythonActor actor = started(host.loadActor(new PythonSpec(strategyFile("actors.py"),
                "Configured", "SmallConfig", values)));

        assertThat(actor.config().logCommands()).isFalse();
        assertThat(actor.config().logEvents()).isTrue();
        assertThat(said()).containsExactly("3 ActorId('MINE') TraderId('TRADER-001')");
    }

    @Test
    void refusesHooksThatAnActorNeverGets() {
        assertThatThrownBy(() -> actor("HasOrderHook"))
                .isInstanceOf(PythonExecutionException.class)
                .hasMessageContaining("HasOrderHook overrides hooks that the engine does not call "
                        + "on a DataActor: on_block, on_order_filled");
        assertThatThrownBy(() -> actor("Timers")).hasMessageContaining("is not a DataActor class");
        assertThatThrownBy(() -> strategy("Recorder"))
                .hasMessageContaining("is not a Strategy class");
    }

    // -- Requests --------------------------------------------------------------------------------

    private UUID4 requestId(int index) {
        return engine.requests().get(index).requestId();
    }

    @Test
    void aResponseShowsItsDataAndHowItEnded() {
        started(actor("Responses"));
        UUID4 id = requestId(0);
        UUID4 child = UUID4.parse("00000000-0000-4000-8000-0000000000c1");
        engine.respond(DataResponseEnvelope.of(new TradesResponse(id, CLIENT, BTC, List.of(), null,
                null, 3, null), false, child));
        engine.respondWithQuotes(id, quoteOf("1.0", "2.0", 1));
        engine.respond(DataResponseEnvelope.terminal(id, "again"));

        assertThat(said()).containsExactly(
                "DataResponse(correlation_id=" + id + ", kind=TradeTick, completed=False, "
                        + "failure_reason=None) DERIBIT None None None 3 " + child + " 0",
                "DataResponse(correlation_id=" + id + ", kind=QuoteTick, completed=True, "
                        + "failure_reason=None) DERIBIT {'page': 3} 1 2 0 None 1",
                "ended " + id + " False");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Callbacks        | false |
            Callbacks        | true  |
            PayloadCallbacks | false | on_historical_quotes failed: ValueError: bad payload
            HookCallbacks    | false | on_data_response failed: ValueError: bad hook
            FailingCallbacks | false | failed: SystemExit: bad callback
            FailingCallbacks | true  | failed: SystemExit: bad callback
            """)
    void aCallbackRunsOnceItsRequestHasEndedWhateverElseFails(String name, boolean queued,
            String error) {
        engine.bus.callbacks().setQueued(queued);
        PythonActor actor = started(actor(name));
        String group = actor.pendingRequests().get(1).toString();
        engine.respondWithQuotes(requestId(0), quoteOf("1.0", "2.0", 1));

        assertThat(said()).containsExactly("response False", "ended False {'" + group + "'}",
                "response True", "group ended True");
        if (error == null) {
            assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
        } else {
            assertThat(engine.logged(LogLevel.ERROR)).isNotEmpty()
                    .allSatisfy(line -> assertThat(line).contains(error, "Traceback"));
        }
        assertThat(actor.pendingRequests()).isEmpty();
    }

    @Test
    void aResetDropsTheCallbacks() {
        PythonActor actor = started(actor("ResetCallbacks"));
        engine.respondWithQuotes(requestId(0), quoteOf("1.0", "2.0", 1));

        assertThat(said()).containsExactly("response False");
        assertThat(actor.state()).isEqualTo(ComponentState.READY);
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    @Test
    void aCallbackCanMakeTheNextRequest() {
        started(actor("ChainedCallbacks"));
        engine.respondWithQuotes(requestId(0), quoteOf("1.0", "2.0", 1));
        engine.respond(DataResponseEnvelope.terminal(requestId(1), null));

        assertThat(said()).filteredOn(line -> line.startsWith("ended")).hasSize(2);
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    @Test
    void aGroupOfEndedRequestsEndsAtOnce() {
        started(actor("LateJoin"));
        engine.respondWithQuotes(requestId(0), quoteOf("1.0", "2.0", 1));

        assertThat(said()).containsExactlyInAnyOrder("group ended", "joined");
    }

    @Test
    void aRefusedRequestSendsNothingAndKeepsNoCallback() {
        started(actor("RefusedCallbacks"));

        assertThat(said()).containsExactly("TypeError: 'int' object is not callable",
                "ValueError: start was > now",
                "ValueError: " + said().get(2).substring("ValueError: ".length()),
                "TypeError: 'str' object is not an instance of 'InstrumentId'",
                "TypeError: expected a datetime with non-None tzinfo",
                "OverflowError: can't convert negative int to unsigned",
                "TypeError: Unsupported params value of type 'object'",
                "ValueError: Request group must not be empty",
                said().get(8),
                "TypeError: request_ids must be a list of request IDs, not one string");
        assertThat(said().get(8)).startsWith("ValueError: ");
        assertThat(engine.requests()).hasSize(1);
        engine.respond(DataResponseEnvelope.terminal(requestId(0), null));
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    // -- Timers ----------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aTimerCallbackFailsAloneAndRunsInAnyState(boolean queued) {
        engine.bus.callbacks().setQueued(queued);
        PythonStrategy strategy = started(strategy("Timers"));
        engine.advance(SECOND);
        List<String> errors = engine.logged(LogLevel.ERROR);
        assertThat(said()).containsExactlyInAnyOrder("good 1000000000 1970-01-01T00:00:01+00:00",
                "hook plain");
        assertThat(errors).hasSize(2)
                .anySatisfy(line -> assertThat(line).startsWith("Timers-000 timer bad failed: "
                        + "ValueError: bad timer").contains("in fail"))
                .anySatisfy(line -> assertThat(line).startsWith("Timers-000 timer exit failed: "
                        + "SystemExit: 5"));
        strategy.stop();
        engine.log.clear();
        engine.advance(SECOND);
        // As upstream: a callback does not wait for the strategy to run, and the hook does.
        assertThat(said()).containsExactly("good 2000000000 1970-01-01T00:00:02+00:00");
    }

    @Test
    void theClockChecksItsArgumentsAsUpstreamDoes() {
        engine.clock.advanceTime(1_234_567_891);
        started(strategy("ClockRules"));

        assertThat(said()).containsExactly(
                "TypeError: expected a datetime with non-None tzinfo",
                "ValueError: DateTime timestamp cannot be negative: -315619200000000000",
                "ValueError: invalid string for 'name', was empty",
                "OverflowError: can't convert negative int to unsigned",
                "ValueError: Timer 'a' alert time 1970-01-01T00:00:00.000000001+00:00 was in the "
                        + "past (current time is 1234567891)",
                "TypeError: 'int' object is not callable",
                "ValueError: Interval must be positive", "ValueError: Interval must be positive",
                "TypeError: 'str' object is not an instance of 'timedelta'",
                "ValueError: invalid long for 'interval_ns' not positive, was 0",
                "ValueError: Timer 'a' stop time 2029-12-31T23:59:59+00:00 must be after "
                        + "start time 2030-01-01T00:00:00+00:00",
                "NotImplementedError: set_timer_zoned is not supported yet: the engine has no "
                        + "timers in a time zone",
                "NotImplementedError: set_time is not supported yet: the engine has no clock that "
                        + "a strategy can control",
                "1893448800000001000 None 1234567891 1234567 1234 1.234567891 "
                        + "datetime.datetime(1970, 1, 1, 0, 0, 1, 234567, "
                        + "tzinfo=datetime.timezone.utc)",
                "left [] 0");
        assertThat(engine.logged(LogLevel.ERROR)).isEmpty();
    }

    // -- Saved state -----------------------------------------------------------------------------

    @Test
    void savedStateCrossesBothWaysByteForByte() {
        PythonStrategy saved = engine.register(strategy("Saved"));
        var state = saved.onSave();
        byte[] every = new byte[256];
        for (int i = 0; i < every.length; i++) {
            every[i] = (byte) i;
        }

        assertThat(state.keySet()).containsExactly("b", "a", "\u20ac");
        assertThat(state.get("b")).isEqualTo(every);
        assertThat(state.get("a")).isEmpty();
        saved.onLoad(state);
        assertThat(said()).singleElement().asString().startsWith("{'b': b'\\x00\\x01")
                .endsWith("\\xfe\\xff', 'a': b'', '\u20ac': b'x'}");
        assertThat(engine.register(strategy("Timers")).onSave()).isEmpty();
    }

    @Test
    void aFailureToSaveOrLoadReachesTheCaller() {
        assertThatThrownBy(() -> strategy("BadSave").onSave())
                .isInstanceOf(PythonExecutionException.class).hasMessageContaining(
                        "BadSave-000.on_save failed: TypeError: 'str' object is not an instance");
        assertThatThrownBy(() -> strategy("FailingLoad").onLoad(new LinkedHashMap<>()))
                .isInstanceOf(PythonExecutionException.class)
                .hasMessageContaining("FailingLoad-000.on_load failed: SystemExit: bad state");
    }

    // -- Every hook ------------------------------------------------------------------------------

    @Test
    void anErrorInAnyOrderOrPositionHookIsLoggedAndTheNextHookRuns() {
        PythonStrategy strategy = started(strategy("FailingHooks"));
        for (OrderEvent event : TestEvents.everyOrderEvent(strategy.strategyId())) {
            assertBothHooksFail(event.typeName(), "on_order_event",
                    () -> strategy.handleOrderEvent(event));
        }
        for (PositionEvent event : TestEvents.everyPositionEvent(strategy.strategyId())) {
            assertBothHooksFail(event.getClass().getSimpleName(), "on_position_event",
                    () -> strategy.handlePositionEvent(event));
        }
        assertThat(strategy.state()).isEqualTo(ComponentState.RUNNING);
    }

    private void assertBothHooksFail(String event, String aggregate, Runnable handle) {
        engine.log.clear();
        handle.run();
        String hook = "on" + snakeCase(event);
        assertThat(engine.logged(LogLevel.ERROR)).as(event).satisfiesExactly(
                line -> assertThat(line).contains(hook + " failed: ValueError: from " + hook),
                line -> assertThat(line).contains(aggregate + " failed: ValueError: from "));
    }

    /** {@code OrderFilled} as {@code _order_filled}. */
    private static String snakeCase(String name) {
        return name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
    }

    private static Set<String> hooksOf(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(method -> !method.isSynthetic() && !method.isBridge())
                .map(Method::getName)
                .filter(name -> name.matches("on[A-Z].*|postMarketExit"))
                .map(PythonActorTest::snakeCase).collect(Collectors.toSet());
    }

    @Test
    void everyJavaHookReachesPython() {
        Set<String> lifecycle = Set.of("on_start", "on_stop", "on_resume", "on_reset",
                "on_dispose", "on_degrade", "on_fault");
        Set<String> shared = Stream.concat(hooksOf(DataActor.class).stream(), lifecycle.stream())
                .collect(Collectors.toSet());
        Set<String> all = Stream.concat(shared.stream(), hooksOf(Strategy.class).stream())
                .collect(Collectors.toSet());

        assertThat(hooksOf(PythonActor.class)).isEqualTo(shared);
        assertThat(hooksOf(PythonStrategy.class)).isEqualTo(all);
        assertThat(names(true)).isEqualTo(all);
        assertThat(names(false)).isEqualTo(shared);
    }

    private static Set<String> names(boolean strategy) {
        return Arrays.stream(PythonHook.values()).filter(hook -> strategy || !hook.strategyOnly())
                .map(PythonHook::pythonName).collect(Collectors.toSet());
    }

    @Test
    void aRefusedCommandIsAPythonErrorAndSendsNothing() {
        started(strategy("CommandErrors"));

        List<String> said = said().stream().filter(line -> !line.startsWith("No ")).toList();
        assertThat(said).hasSize(13);
        assertThat(said.get(0)).isEqualTo(
                "RuntimeError: Cannot cancel order: order not found in cache: O-MISSING");
        assertThat(said.get(2)).isEqualTo(
                "RuntimeError: Cannot modify order: order not found in cache: O-MISSING");
        assertThat(said.get(5))
                .isEqualTo("TypeError: 'str' object is not an instance of 'Order'");
        // There are no positions to close, so the engine only logs that.
        assertThat(said.get(6)).isEqualTo("accepted");
        assertThat(said.get(1)).isEqualTo("RuntimeError: Cannot batch cancel empty order list");
        assertThat(said.get(3)).isEqualTo("RuntimeError: Cannot batch modify empty order list");
        assertThat(said.get(4))
                .isEqualTo("RuntimeError: OrderList denied: no orders to submit");
        assertThat(said.get(7))
                .isEqualTo("TypeError: Unsupported params value of type 'object'");
        assertThat(said.get(8)).startsWith("RuntimeError: Invalid state trigger");
        assertThat(said.subList(9, 13))
                .allMatch(line -> line.startsWith("NotImplementedError: "));
        assertThat(engine.risk).isEmpty();
    }

    /** Each field of a Java event or value is a property of its Python wrapper. */
    @Test
    void everyFieldOfAnEventIsAPythonProperty() {
        host.python().exec("""
                from pumatrader import _events, _java
                def _read(java, name):
                    value = getattr(_events.event_from_java(java), name)
                    if isinstance(value, _java.Wrapper):
                        return value._java
                    return None if value is None else str(value)
                """);
        var id = strategy("Saved").strategyId();
        Stream.concat(TestEvents.everyOrderEvent(id).stream(),
                TestEvents.everyPositionEvent(id).stream()).forEach(this::assertFieldsMatch);
    }

    private void assertFieldsMatch(Object event) {
        Map<String, String> renamed = Map.of("duration_ns", "duration");
        for (var component : event.getClass().getRecordComponents()) {
            String name = snakeCase(component.getName());
            Object expected;
            try {
                expected = component.getAccessor().invoke(event);
            } catch (ReflectiveOperationException e) {
                throw new LinkageError(e.getMessage(), e);
            }
            Object actual = host.python().invoke("_read", event,
                    renamed.getOrDefault(name, name));
            String what = event.getClass().getSimpleName() + "." + name;
            if (expected instanceof List<?> || expected instanceof Map<?, ?>) {
                assertThat(actual).as(what).isNotNull();
            } else if (actual instanceof String text) {
                assertThat(text).as(what).isEqualToIgnoringCase(String.valueOf(expected));
            } else {
                assertThat(actual).as(what).isEqualTo(expected);
            }
        }
    }

    @Test
    void anOrderThatAStrategyKeepsShowsLaterChanges() {
        // Order wrappers are live: one made before an event shows what the event changed.
        new SimulatedVenue(engine, PythonSessionTest.perpetual());
        PythonStrategy strategy = started(strategy("Saved"));
        Order order = strategy.factory().limit(BTC, OrderSide.BUY, Quantity.of(1),
                Price.parse("1.0")).build();
        host.python().exec("""
                from pumatrader import _orders
                _held = []
                def _hold(java):
                    _held.append(_orders.order_from_java(java))
                    return _show()
                def _show():
                    return f"{_held[0].status} {_held[0].is_open} {_held[0].venue_order_id}"
                """);
        assertThat(host.python().invoke("_hold", order)).isEqualTo("INITIALIZED False None");
        strategy.submitOrder(order);
        assertThat(host.python().invoke("_show"))
                .isEqualTo("ACCEPTED True V-" + order.clientOrderId());
    }
}
