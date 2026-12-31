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
import static io.pumatrader.common.actor.ActorFixture.TRADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.messages.system.ShutdownSystem;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.common.msgbus.Switchboard;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.core.time.TimeEventHandler;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.instruments.InstrumentStubs;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.OptionalLong;
import java.util.SequencedMap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Identity, registration and the lifecycle of {@link DataActor}. */
class DataActorTest {

    private final ActorFixture fixture = new ActorFixture();

    // -- Ported --------------------------------------------------------------------------------

    @Test
    void dataActorDefaultActorIdIsTheTypeName() {
        var first = new TestDataActor(DataActorConfig.defaults());
        var second = new TestDataActor(DataActorConfig.defaults());

        assertThat(first.componentId().value()).isEqualTo("DataActor");
        assertThat(second.componentId().value()).isEqualTo("DataActor");
    }

    @Test
    void dataActorComponentIdErasesActorId() {
        var actor = new TestDataActor(DataActorConfig.withId("COMPONENT-ID-ACTOR-001"));

        assertThat(actor.componentId().value()).isEqualTo("COMPONENT-ID-ACTOR-001");
    }

    @Test
    void registeredClockDispatchesTimeEventsOnlyWhileActorIsRunning() {
        TestDataActor actor = fixture.actor();
        actor.start();

        List<TimeEvent> expected = dispatchAlert("running-alert", 101);

        assertThat(actor.receivedTimeEvents).isEqualTo(expected);
        actor.stop();

        dispatchAlert("stopped-alert", 211);

        assertThat(actor.receivedTimeEvents).isEqualTo(expected);
    }

    /** Added: the base class's step runs first, and only while the actor does. */
    @Test
    void theBaseClassSeesATimeEventBeforeTheHook() {
        var order = new ArrayList<String>();
        TestDataActor actor = fixture.register(new TestDataActor() {
            @Override
            protected void beforeTimeEvent(TimeEvent event) {
                order.add("before " + receivedTimeEvents.size());
                throw new IllegalStateException("managed step failed");
            }
        });
        dispatchAlert("before-start", 101);
        assertThat(order).isEmpty();
        actor.start();

        List<TimeEvent> events = dispatchAlert("running", 102);

        assertThat(order).containsExactly("before 0");
        assertThat(actor.receivedTimeEvents).isEqualTo(events);
        assertThat(fixture.sink.at(LogLevel.ERROR)).extracting(LogLine::message)
                .containsExactly("managed step failed");
    }

    private List<TimeEvent> dispatchAlert(String name, long timeNs) {
        fixture.clock.setTimeAlertNs(name, timeNs);
        List<TimeEvent> events = fixture.clock.advanceTime(timeNs, true);
        for (TimeEventHandler handler : fixture.clock.matchHandlers(events)) {
            handler.callback().call(handler.event());
        }
        return events;
    }

    @Test
    void dataActorRejectsSecondRegistrationWithoutReplacingDependencies() {
        var actor = new TestDataActor(DataActorConfig.withId("REGISTER-ONCE-ACTOR"));
        fixture.register(actor);
        var replacementClock = new TestClock(2);
        var replacementCache = new Cache();
        var replacementTrader = new TraderId("REPLACEMENT-TRADER");
        var replacementBus = new MessageBus(replacementTrader,
                UUID4.parse("00000000-0000-4000-8000-000000000002"));

        assertThatThrownBy(() -> actor.register(replacementTrader, replacementClock,
                replacementCache, replacementBus, UuidSource.seeded(2), fixture.sink))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("DataActor REGISTER-ONCE-ACTOR already registered with trader "
                        + TRADER);
        assertThat(actor.actorTraderId()).isEqualTo(TRADER);
        assertThat(actor.actorClock()).isSameAs(fixture.clock);
        assertThat(actor.actorCache()).isSameAs(fixture.cache);
    }

    @Test
    void dataActorClockApi() {
        TestDataActor actor = fixture.actor();
        var clock = actor.actorClock();

        clock.setTimer("TEST-TIMER", Duration.ofSeconds(1), null, null, null, true, false);

        assertThat(clock.timestampNs()).isZero();
        assertThat(clock.timestampUs()).isZero();
        assertThat(clock.timestampMs()).isZero();
        assertThat(clock.timestamp()).isZero();
        assertThat(clock.timerCount()).isEqualTo(1);
        assertThat(clock.timerNames()).containsExactly("TEST-TIMER");
        assertThat(clock.timerExists("TEST-TIMER")).isTrue();
        assertThat(clock.timerExists("MISSING-TIMER")).isFalse();
        assertThat(clock.nextTimeNs("TEST-TIMER")).isEqualTo(OptionalLong.of(1_000_000_000L));

        clock.cancelTimer("TEST-TIMER");

        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
        assertThat(clock.timerExists("TEST-TIMER")).isFalse();

        clock.setTimerNs("TEST-TIMER-NS", 2_000_000_000L, 0, null, null, true, false);

        assertThat(clock.nextTimeNs("TEST-TIMER-NS")).isEqualTo(OptionalLong.of(2_000_000_000L));

        clock.cancelTimers();

        assertThat(clock.timerCount()).isZero();
        assertThat(clock.timerNames()).isEmpty();
    }

    /** Upstream's {@code SaveLoadActor}. */
    private static final class SaveLoadActor extends TestDataActor {
        @Nullable SequencedMap<String, byte[]> loadedState;

        @Override
        public SequencedMap<String, byte[]> onSave() {
            var state = new LinkedHashMap<String, byte[]>();
            state.put("answer", new byte[] {4, 2});
            return state;
        }

        @Override
        public void onLoad(SequencedMap<String, byte[]> state) {
            loadedState = state;
        }
    }

    @Test
    void onSaveAndOnLoad() {
        SaveLoadActor actor = fixture.register(new SaveLoadActor());

        SequencedMap<String, byte[]> snapshot = actor.onSave();
        assertThat(snapshot).containsKey("answer");

        actor.onLoad(snapshot);

        assertThat(actor.loadedState).isSameAs(snapshot);
        assertThat(Arrays.equals(actor.loadedState.get("answer"), new byte[] {4, 2})).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "graceful exit")
    void shutdownSystemPublishesCommand(@Nullable String reason) {
        TestDataActor actor = fixture.actor();
        var received = new ArrayList<ShutdownSystem>();
        fixture.bus.subscribe(Switchboard.SHUTDOWN_SYSTEM_TOPIC.asPattern(),
                Handler.of("shutdown", m -> received.add((ShutdownSystem) m)));

        actor.shutdownSystem(reason);

        assertThat(received).hasSize(1);
        ShutdownSystem command = received.getFirst();
        assertThat(command.traderId()).isEqualTo(TRADER);
        assertThat(command.componentId()).isEqualTo(actor.componentId());
        assertThat(command.reason()).isEqualTo(reason);
        assertThat(command.tsInit()).isEqualTo(fixture.clock.timestampNs());
        assertThat(command.correlationId()).isNull();
    }

    // -- Added ---------------------------------------------------------------------------------

    @Test
    void registerInitializesTheActor() {
        var actor = new TestDataActor();
        assertThat(actor.state()).isEqualTo(ComponentState.PRE_INITIALIZED);

        fixture.register(actor);

        assertThat(actor.state()).isEqualTo(ComponentState.READY);
        assertThat(actor.isRegistered()).isTrue();
    }

    @Test
    void unregisteredActorRefusesToSubscribe() {
        var actor = new TestDataActor();

        assertThatThrownBy(() -> actor.subscribeQuotes(AUDUSD_SIM, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Actor has not been registered with a Trader");
        assertThatThrownBy(() -> actor.unsubscribeQuotes(AUDUSD_SIM, null, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> actor.shutdownSystem(null))
                .isInstanceOf(IllegalStateException.class);
        actor.releaseSubscriptions();
        assertThat(fixture.commands).isEmpty();
    }

    /** An actor whose quote hook throws on its first quote. */
    private static final class ThrowingActor extends TestDataActor {
        @Override
        protected void onQuote(QuoteTick quote) {
            super.onQuote(quote);
            if (receivedQuotes.size() == 1) {
                throw new IllegalStateException("quote hook failed");
            }
        }
    }

    @Test
    void hookThatThrowsIsLoggedAndDoesNotStopTheNextDelivery() {
        ThrowingActor actor = fixture.register(new ThrowingActor());
        actor.start();
        actor.subscribeQuotes(AUDUSD_SIM, null, null);

        fixture.publishQuote(AUDUSD_SIM, ActorFixture.quote(AUDUSD_SIM, 1));
        fixture.publishQuote(AUDUSD_SIM, ActorFixture.quote(AUDUSD_SIM, 2));

        assertThat(actor.receivedQuotes).hasSize(2);
        assertThat(fixture.sink.at(LogLevel.ERROR)).extracting(LogLine::message)
                .containsExactly("quote hook failed");
    }

    /** An actor whose quote hook throws an {@link Error}. */
    private static final class ErrorActor extends TestDataActor {
        @Override
        protected void onQuote(QuoteTick quote) {
            throw new AssertionError("fatal");
        }
    }

    @Test
    void errorFromHookPropagates() {
        ErrorActor actor = fixture.register(new ErrorActor());
        actor.start();

        assertThatThrownBy(() -> actor.handleQuote(ActorFixture.quote(AUDUSD_SIM, 1)))
                .isInstanceOf(AssertionError.class).hasMessage("fatal");
    }

    @Test
    void dataIsDroppedUnlessRunning() {
        TestDataActor actor = fixture.actor();
        actor.subscribeQuotes(AUDUSD_SIM, null, null);

        fixture.publishQuote(AUDUSD_SIM, ActorFixture.quote(AUDUSD_SIM, 1));
        actor.start();
        fixture.publishQuote(AUDUSD_SIM, ActorFixture.quote(AUDUSD_SIM, 2));
        actor.stop();
        fixture.publishQuote(AUDUSD_SIM, ActorFixture.quote(AUDUSD_SIM, 3));

        assertThat(actor.receivedQuotes).extracting(QuoteTick::tsInit).containsExactly(2L);
    }

    @Test
    void actorReadsTheCacheItWasRegisteredWith() {
        TestDataActor actor = fixture.actor();
        var instrument = InstrumentStubs.linearBtcusdt();
        fixture.cache.addInstrument(instrument);

        assertThat(actor.actorCache().instrument(instrument.id())).isEqualTo(instrument);
    }

    @Test
    void commandsAreLoggedWhenLogCommandsIsSet() {
        TestDataActor logging = fixture.actor();
        var quiet = fixture.register(
                new TestDataActor(new DataActorConfig(
                        new ComponentId("QUIET"), true, false)));

        logging.subscribeQuotes(AUDUSD_SIM, null, null);
        quiet.subscribeTrades(AUDUSD_SIM, null, null);

        assertThat(fixture.sink.at(LogLevel.INFO)).extracting(LogLine::message)
                .singleElement().asString().startsWith("[CMD]--> SubscribeQuotes[");
        assertThat(fixture.commands).hasSize(2);
    }

    @Test
    void sameSeedGivesTheSameCommandIds() {
        var other = new ActorFixture();
        TestDataActor first = fixture.actor();
        TestDataActor second = other.actor();

        first.subscribeQuotes(AUDUSD_SIM, null, null);
        first.unsubscribeQuotes(AUDUSD_SIM, null, null);
        second.subscribeQuotes(AUDUSD_SIM, null, null);
        second.unsubscribeQuotes(AUDUSD_SIM, null, null);

        assertThat(other.commands).isEqualTo(fixture.commands);
    }

    @Test
    void compositeAndStandardBarTypeShareOneSubscription() {
        TestDataActor actor = fixture.actor();
        actor.start();
        var composite = BarType.parse(
                "AUD/USD.SIM-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL");
        var standard = composite.standard();

        actor.subscribeBars(composite, null, null);
        actor.subscribeBars(standard, null, null);
        fixture.publishBar(standard, ActorFixture.bar(standard));

        assertThat(fixture.commands).hasSize(1);
        assertThat(actor.barHandlerCount()).isEqualTo(1);
        assertThat(actor.receivedBars).hasSize(1);
    }
}
