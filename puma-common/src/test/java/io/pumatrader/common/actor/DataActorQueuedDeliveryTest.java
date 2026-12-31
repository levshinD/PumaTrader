// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/tests.rs @ 3bc9d273
//               nautilus_trader/crates/common/src/actor/registry.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import static io.pumatrader.common.actor.ActorFixture.AUDUSD_SIM;
import static io.pumatrader.common.actor.ActorFixture.quote;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.actor.TestDataActor.Seen;
import io.pumatrader.common.component.ComponentRegistry;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.QuotesResponse;
import io.pumatrader.common.msgbus.CallbackFailure;
import io.pumatrader.common.msgbus.CallbackQueue;
import io.pumatrader.common.msgbus.CallbackQueueException;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.ClientId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Actors behind the callback queue: upstream's queued-delivery tests, then the added ones. */
class DataActorQueuedDeliveryTest {

    private final ActorFixture fx = new ActorFixture();
    private final CallbackQueue queue = fx.bus.callbacks();
    private final ComponentRegistry registry = new ComponentRegistry();

    private <A extends DataActor> A started(A actor) {
        fx.register(actor);
        registry.register(actor);
        actor.start();
        actor.subscribeQuotes(List.of(AUDUSD_SIM), null, null);
        return actor;
    }

    private List<String> errors() {
        return fx.sink.at(LogLevel.ERROR).stream().map(LogLine::message).toList();
    }

    private void publish(QuoteTick quote) {
        fx.publishQuote(AUDUSD_SIM, quote);
    }

    private static QuotesResponse quotes(UUID4 request, QuoteTick quote) {
        return new QuotesResponse(request, new ClientId("SOURCE"), AUDUSD_SIM, List.of(quote),
                null, null, 47, null);
    }

    /** {@code test_queued_delivery_runs_route_handlers_at_the_drain}, without the signal. */
    @Test
    void hooksRunAtTheDrain() {
        TestDataActor actor = started(new TestDataActor());
        queue.setQueued(true);
        QuoteTick quote = quote(AUDUSD_SIM, 1);
        publish(quote);
        fx.clock.setTimeAlertNs("alert", 101);
        var events = fx.clock.advanceTime(101, true);
        fx.clock.matchHandlers(events).forEach(fx.bus::dispatchTimeEvent);

        assertThat(actor.receivedQuotes).isEmpty();
        assertThat(actor.receivedTimeEvents).isEmpty();
        assertThat(queue.drain(8)).isFalse();
        assertThat(actor.receivedQuotes).containsExactly(quote);
        assertThat(actor.receivedTimeEvents).isEqualTo(events);
    }

    /** {@code test_queued_delivery_reserves_nothing_for_a_missing_actor}. */
    @Test
    void aRemovedActorQueuesNothing() {
        TestDataActor actor = started(new TestDataActor());
        queue.setQueued(true);
        registry.deregister(actor.componentId());

        publish(quote(AUDUSD_SIM, 1));

        assertThat(queue.pendingCount()).isZero();
        assertThat(actor.receivedQuotes).isEmpty();
        assertThat(errors()).containsExactly(
                "Actor " + actor.componentId() + " not found for quote handling");
    }

    /** {@code owned_delivery_waits_for_access_and_cancels_same_allocation_registration}. */
    @ParameterizedTest
    @ValueSource(strings = {"removed", "replaced", "registered again"})
    void aCallbackIsDroppedWhenItsRegistrationEnds(String how) {
        TestDataActor actor = started(new TestDataActor());
        queue.setQueued(true);
        publish(quote(AUDUSD_SIM, 1));
        if (how.equals("replaced")) {
            registry.register(new TestDataActor(
                    DataActorConfig.withId(actor.componentId().value())));
        } else {
            registry.deregister(actor.componentId());
            if (how.equals("registered again")) {
                registry.register(actor);
            }
        }

        assertThat(queue.drain(8)).isFalse();

        assertThat(actor.receivedQuotes).isEmpty();
        if (how.equals("registered again")) {
            QuoteTick next = quote(AUDUSD_SIM, 2);
            publish(next);
            queue.drain(8);
            assertThat(actor.receivedQuotes).containsExactly(next);
        }
    }

    /** {@code test_queued_delivery_skips_the_hook_after_a_lifecycle_change}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aHookIsSkippedAfterALifecycleChange(boolean arrivesWhileStopped) {
        TestDataActor actor = started(new TestDataActor());
        queue.setQueued(true);
        if (arrivesWhileStopped) {
            actor.stop();
            publish(quote(AUDUSD_SIM, 1));
        } else {
            publish(quote(AUDUSD_SIM, 1));
            actor.stop();
        }
        actor.resume();

        assertThat(queue.drain(8)).isFalse();

        assertThat(actor.receivedQuotes).isEmpty();
        assertThat(actor.isRunning()).isTrue();
        QuoteTick current = quote(AUDUSD_SIM, 7);
        publish(current);
        queue.drain(8);
        assertThat(actor.receivedQuotes).containsExactly(current);
    }

    /** {@code test_queued_delivery_runs_a_response_in_publication_order}. */
    @Test
    void aResponseKeepsItsPlaceAmongPublications() {
        TestDataActor actor = started(new TestDataActor());
        UUID4 request = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        QuoteTick first = quote(AUDUSD_SIM, 1);
        QuoteTick historical = quote(AUDUSD_SIM, 2);
        QuoteTick second = quote(AUDUSD_SIM, 3);
        queue.setQueued(true);

        publish(first);
        fx.respond(DataResponseEnvelope.of(quotes(request, historical), false, null));
        publish(second);
        fx.respond(DataResponseEnvelope.terminal(request, null));

        assertThat(actor.receivedQuotes).isEmpty();
        assertThat(actor.isPendingRequest(request)).isTrue();
        assertThat(queue.drain(8)).isFalse();
        assertThat(actor.receivedQuotes).containsExactly(first, historical, second);
        assertThat(actor.responses).containsExactly(new Seen(request, false, null, 2, true),
                new Seen(request, true, null, 3, false));
        assertThat(actor.isPendingRequest(request)).isFalse();
    }

    /** {@code test_queued_delivery_drops_a_response_for_a_cleared_request}. */
    @Test
    void aResponseToAClearedRequestIsDropped() {
        TestDataActor actor = started(new TestDataActor());
        UUID4 request = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        queue.setQueued(true);

        fx.respond(request, quotes(request, quote(AUDUSD_SIM, 1)));
        actor.stop();
        actor.reset();

        assertThat(queue.drain(8)).isFalse();
        assertThat(actor.receivedQuotes).isEmpty();
        assertThat(actor.responses).isEmpty();
    }

    @Test
    void aResponseIsDeliveredAfterAStop() {
        TestDataActor actor = started(new TestDataActor());
        UUID4 request = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        QuoteTick historical = quote(AUDUSD_SIM, 1);
        queue.setQueued(true);

        fx.respond(request, quotes(request, historical));
        actor.stop();
        queue.drain(8);

        assertThat(actor.receivedQuotes).containsExactly(historical);
        assertThat(actor.responses).hasSize(1);
    }

    /** What a hook that publishes shows: the trace of who saw what, and whether hooks nest. */
    private final List<String> trace = new ArrayList<>();

    private final class Reentrant extends TestDataActor {
        private final String name;

        Reentrant(String name) {
            super(DataActorConfig.withId(name + "-001"));
            this.name = name;
        }

        @Override
        protected void onQuote(QuoteTick quote) {
            trace.add(name + ":" + quote.tsInit() + ":enter");
            if (name.equals("A") && quote.tsInit() == 1) {
                publish(quote(AUDUSD_SIM, 2));
            }
            trace.add(name + ":" + quote.tsInit() + ":exit");
        }
    }

    /** {@code test_reentrant_signal_publication_preserves_callback_order}, with quotes. */
    @Test
    void everyoneSeesTheCauseBeforeTheEffect() {
        started(new Reentrant("A"));
        started(new Reentrant("B"));
        queue.setQueued(true);

        publish(quote(AUDUSD_SIM, 1));
        assertThat(queue.drain(8)).isFalse();

        assertThat(trace).containsExactly("A:1:enter", "A:1:exit", "B:1:enter", "B:1:exit",
                "A:2:enter", "A:2:exit", "B:2:enter", "B:2:exit");
    }

    @Test
    void withTheQueueOffDeliveryNests() {
        started(new Reentrant("A"));
        started(new Reentrant("B"));

        publish(quote(AUDUSD_SIM, 1));

        assertThat(trace).containsExactly("A:1:enter", "A:2:enter", "A:2:exit", "B:2:enter",
                "B:2:exit", "A:1:exit", "B:1:enter", "B:1:exit");
    }

    private enum Thrown { EXCEPTION, ERROR }

    @ParameterizedTest
    @EnumSource(Thrown.class)
    void aHookExceptionIsLoggedAndAnErrorStopsTheQueue(Thrown thrown) {
        started(new TestDataActor(DataActorConfig.withId("A-001")) {
            @Override
            protected void onQuote(QuoteTick quote) {
                if (thrown == Thrown.ERROR) {
                    throw new AssertionError("hook failed");
                }
                throw new IllegalStateException("hook failed");
            }
        });
        TestDataActor other =
                started(new TestDataActor(DataActorConfig.withId("B-001")));
        queue.setQueued(true);
        publish(quote(AUDUSD_SIM, 1));

        if (thrown == Thrown.EXCEPTION) {
            assertThat(queue.drain(8)).isFalse();
            assertThat(other.receivedQuotes).hasSize(1);
            assertThat(errors()).containsExactly("hook failed");
        } else {
            assertThatThrownBy(() -> queue.drain(8)).isInstanceOf(AssertionError.class);
            assertThat(queue.failure()).isEqualTo(CallbackFailure.DELIVERY_UNWOUND);
            assertThatThrownBy(() -> queue.drain(8)).isInstanceOf(CallbackQueueException.class);
            assertThat(other.receivedQuotes).isEmpty();
        }
    }

    @Test
    void aTimerWithItsOwnCallbackRunsAtOnce() {
        started(new TestDataActor());
        queue.setQueued(true);
        var ran = new ArrayList<String>();
        fx.clock.setTimeAlertNs("alert", 101, event -> ran.add(event.name()), true);

        fx.clock.matchHandlers(fx.clock.advanceTime(101, true))
                .forEach(fx.bus::dispatchTimeEvent);

        assertThat(ran).containsExactly("alert");
        assertThat(queue.pendingCount()).isZero();
    }
}
