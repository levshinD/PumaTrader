// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/dispatch.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEvent;
import io.pumatrader.core.time.TimeEventHandler;
import io.pumatrader.model.identifiers.TraderId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code dispatch.rs} tests that apply to Java, then the added ones. */
class CallbackQueueTest {

    private static final UUID4 ID = UUID4.parse("00000000-0000-4000-8000-000000000001");

    private final CallbackQueue queue = new CallbackQueue();
    private final MessageBus bus = new MessageBus(new TraderId("TRADER-001"), ID, null, queue);
    private final List<Integer> received = new ArrayList<>();

    @BeforeEach
    void turnOn() {
        queue.setQueued(true);
    }

    private void add(int value) {
        queue.add(() -> received.add(value));
    }

    private void assertActive(Runnable call) {
        assertThatIllegalStateException().isThrownBy(call::run)
                .withMessage("Callback work or access is still active");
    }

    private void assertFailed(CallbackFailure failure) {
        assertThat(queue.failure()).isEqualTo(failure);
        assertThatThrownBy(() -> queue.drain(1))
                .isInstanceOfSatisfying(CallbackQueueException.class,
                        e -> assertThat(e.failure()).isEqualTo(failure))
                .hasMessage(failure.message());
    }

    /** {@code any_publication_orders_admissions_before_nested_raw_delivery}. */
    @Test
    void publicationsOrderCallbacksBeforeANestedPublication() {
        var synchronous = new ArrayList<Integer>();
        Pattern pattern = Pattern.of("dispatch.*");
        Topic topic = Topic.of("dispatch.outer");
        bus.subscribe(pattern, Handler.of("raw", message -> {
            synchronous.add((Integer) message);
            if (message.equals(1)) {
                bus.publish(topic, 2);
                synchronous.add(3);
            }
            assertActive(() -> queue.drain(1));
        }), 100);
        for (int recipient : new int[] {10, 20}) {
            bus.subscribe(pattern, Handler.of("queued-" + recipient,
                    message -> add(recipient + (Integer) message)), 30 - recipient);
        }

        bus.publish(topic, 1);

        assertThat(synchronous).containsExactly(1, 2, 3);
        assertThat(received).isEmpty();
        assertThat(queue.drain(1)).isTrue();
        assertThat(received).containsExactly(11);
        assertThat(queue.drain(2)).isTrue();
        assertThat(received).containsExactly(11, 21, 12);
        assertThat(queue.drain(1)).isFalse();
        assertThat(received).containsExactly(11, 21, 12, 22);
        assertThat(queue.failure()).isNull();
    }

    /** {@code bus_fanout_preserves_same_and_cross_topic_order}. */
    @ParameterizedTest
    @ValueSource(strings = {"outer", "nested"})
    void fanOutKeepsOrderOnTheSameAndAnotherTopic(String nestedTopic) {
        for (int recipient : new int[] {1, 2}) {
            bus.subscribe(Pattern.of("*"), Handler.of("r" + recipient, message -> {
                add((Integer) message * 10 + recipient);
                if (message.equals(1) && recipient == 1) {
                    bus.publish(Topic.of(nestedTopic), 2);
                }
            }), 3 - recipient);
        }

        bus.publish(Topic.of("outer"), 1);

        assertThat(queue.drain(10)).isFalse();
        assertThat(received).containsExactly(11, 12, 21, 22);
    }

    /** {@code mixed_publications_preserve_outer_recipient_order}. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void typedAndUntypedPublicationsShareOneOrder(boolean typedOuter) {
        Topic typed = Topic.of("dispatch.typed");
        Topic untyped = Topic.of("dispatch.any");
        var taps = new ArrayList<String>();
        bus.setTap(new BusTap() {
            @Override
            public void onPublish(Topic topic, Object message) {
                taps.add(topic.value());
                assertActive(() -> queue.drain(1));
            }

            @Override
            public void onSend(Endpoint endpoint, Object message) {}

            @Override
            public void onResponse(UUID4 correlationId, Object message) {}
        });
        bus.subscribe(String.class, typed.asPattern(), Handler.of("raw", message -> {
            if (typedOuter) {
                bus.publish(untyped, "b");
            }
        }), 100);
        bus.subscribe(untyped.asPattern(), Handler.of("raw", message -> {
            if (!typedOuter) {
                bus.publish(String.class, typed, "a");
            }
        }), 100);
        for (int recipient : new int[] {10, 20}) {
            bus.subscribe(String.class, typed.asPattern(),
                    Handler.of("q" + recipient, message -> add(recipient + 1)), 30 - recipient);
            bus.subscribe(untyped.asPattern(),
                    Handler.of("q" + recipient, message -> add(recipient + 2)), 30 - recipient);
        }

        if (typedOuter) {
            bus.publish(String.class, typed, "a");
        } else {
            bus.publish(untyped, "b");
        }

        assertThat(taps).hasSize(2);
        assertThat(queue.drain(4)).isFalse();
        assertThat(received).containsExactlyElementsOf(
                typedOuter ? List.of(11, 21, 12, 22) : List.of(12, 22, 11, 21));
    }

    /** {@code response_and_timer_admissions_follow_the_enclosing_publication}. */
    @Test
    void responsesAndTimersFollowTheEnclosingPublication() {
        bus.registerResponseHandler(ID, Handler.of("response", message -> add(2)));
        var timer = new TimeEventHandler(new TimeEvent("alert", ID, 1, 1), event -> add(3));
        bus.subscribe(Pattern.of("outer"), Handler.of("outer", message -> {
            bus.sendResponse(ID, "done");
            bus.dispatchTimeEvent(timer);
            add(1);
        }));

        bus.publish(Topic.of("outer"), "x");

        assertThat(received).isEmpty();
        assertThat(queue.drain(4)).isFalse();
        assertThat(received).containsExactly(1, 2, 3);
    }

    /** {@code nested_publication_reserves_all_outer_recipients}. */
    @Test
    void aLateCallbackJoinsItsOwnPublication() {
        long outer = queue.enterPublication();
        add(11);
        long nested = queue.enterPublication();
        add(21);
        queue.exitPublication(nested);
        add(12);
        assertActive(() -> queue.drain(10));
        assertThat(queue.failure()).isNull();
        queue.exitPublication(outer);

        assertThat(queue.drain(10)).isFalse();
        assertThat(received).containsExactly(11, 12, 21);
    }

    /** {@code any_publication_unwind_retains_work_until_safe_cleanup}. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anErrorInAPublicationFailsTheQueueUntilCleared(boolean adds) {
        bus.subscribe(Pattern.of("unwind"), Handler.of("panics", message -> {
            if (adds) {
                add(17);
            }
            throw new AssertionError("subscriber failed");
        }));

        assertThatThrownBy(() -> bus.publish(Topic.of("unwind"), 17))
                .isInstanceOf(AssertionError.class).hasMessage("subscriber failed");

        assertFailed(CallbackFailure.PUBLICATION_UNWOUND);
        assertThat(received).isEmpty();
        assertThat(queue.pendingCount()).isEqualTo(adds ? 1 : 0);
        queue.clear();
        assertThat(queue.failure()).isNull();
        assertThat(queue.pendingCount()).isZero();
        assertThat(queue.drain(1)).isFalse();
    }

    /** {@code nested_publication_unwind_restores_frames}, with an exception instead. */
    @Test
    void anExceptionInAPublicationLeavesTheQueueWorking() {
        bus.subscribe(Pattern.of("inner"), Handler.of("inner", message -> {
            add(2);
            throw new IllegalStateException("refused");
        }));
        bus.subscribe(Pattern.of("outer"), Handler.of("outer", message -> {
            assertThatIllegalStateException()
                    .isThrownBy(() -> bus.publish(Topic.of("inner"), message));
            add(1);
        }));

        bus.publish(Topic.of("outer"), "x");

        assertThat(queue.failure()).isNull();
        assertThat(queue.drain(10)).isFalse();
        assertThat(received).containsExactly(1, 2);
    }

    /** {@code any_publication_failure_preserves_synchronous_fanout} and the count limit. */
    @Test
    void overflowStopsCallbacksButNotSynchronousHandlers() {
        for (int i = 0; i < CallbackQueue.MAX_PENDING; i++) {
            add(i);
        }
        assertThat(queue.failure()).isNull();
        var synchronous = new ArrayList<Object>();
        bus.subscribe(Pattern.of("late"), Handler.of("queued", message -> add(-1)), 100);
        bus.subscribe(Pattern.of("late"), Handler.of("raw", synchronous::add));

        bus.publish(Topic.of("late"), 5);

        assertThat(synchronous).containsExactly(5);
        assertThat(queue.pendingCount()).isEqualTo(CallbackQueue.MAX_PENDING);
        assertFailed(CallbackFailure.OVERFLOW);
        assertThat(received).isEmpty();
    }

    @Test
    void theRunningCallbackCountsTowardsThePendingLimit() {
        queue.add(() -> {
            for (int i = 1; i < CallbackQueue.MAX_PENDING; i++) {
                add(i);
            }
            assertThat(queue.failure()).isNull();
            add(-1);
            assertThat(queue.failure()).isEqualTo(CallbackFailure.OVERFLOW);
        });

        assertThatThrownBy(() -> queue.drain(10)).isInstanceOf(CallbackQueueException.class);
        assertThat(received).isEmpty();
    }

    /** {@code busy_head_and_recursive_drain_do_not_overtake}, without the busy head. */
    @Test
    void aDrainInsideACallbackIsRefused() {
        queue.add(() -> {
            assertActive(() -> queue.drain(1));
            assertActive(queue::clear);
            received.add(1);
        });
        add(2);

        assertThat(queue.drain(1)).isTrue();
        assertThat(received).containsExactly(1);
        assertThat(queue.drain(1)).isFalse();
        assertThat(received).containsExactly(1, 2);
        assertThat(queue.failure()).isNull();
    }

    /** {@code runtime_drain_reports_queued_slots_without_counting_retained_roots}. */
    @Test
    void drainReportsWhetherCallbacksAreLeft() {
        assertThat(queue.drain(0)).isFalse();
        add(23);
        assertThat(queue.drain(0)).isTrue();
        assertThat(received).isEmpty();
        assertThat(queue.drain(1)).isFalse();
        assertThat(received).containsExactly(23);
        assertThatIllegalArgumentException().isThrownBy(() -> queue.drain(-1));
    }

    /** {@code delivery_and_unwind_release_capture_outside_access}: the failing callback goes. */
    @Test
    void whateverEscapesACallbackFailsTheQueue() {
        for (Throwable escaped : List.of(new AssertionError("e"), new IllegalStateException("r"))) {
            queue.add(() -> {
                if (escaped instanceof Error e) {
                    throw e;
                }
                throw (RuntimeException) escaped;
            });
            add(2);

            assertThatThrownBy(() -> queue.drain(5)).isSameAs(escaped);

            assertFailed(CallbackFailure.DELIVERY_UNWOUND);
            assertThat(queue.pendingCount()).isEqualTo(1);
            add(3);
            assertThat(queue.pendingCount()).isEqualTo(1);
            queue.clear();
        }
        assertThat(received).isEmpty();
    }

    /** {@code nested_callback_publication_inherits_root} and the progress limit. */
    @Test
    void aChainThatFeedsItselfStopsAtTheLimit() {
        int[] delivered = {0};
        Topic topic = Topic.of("loop");
        bus.subscribe(topic.asPattern(), Handler.of("loop", message -> queue.add(() -> {
            delivered[0]++;
            bus.publish(topic, message);
        })));
        bus.publish(topic, "x");

        assertThatThrownBy(() -> {
            while (queue.drain(1024)) {
                assertThat(delivered[0]).isLessThanOrEqualTo(CallbackQueue.MAX_CHAIN);
            }
        }).isInstanceOf(CallbackQueueException.class);

        assertThat(delivered[0]).isEqualTo(CallbackQueue.MAX_CHAIN);
        assertFailed(CallbackFailure.RUNAWAY);
        assertThat(queue.pendingCount()).isEqualTo(1);
    }

    /** {@code independent_roots_have_separate_budgets}. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void separateEventsHaveSeparateChains(boolean publication) {
        int half = CallbackQueue.MAX_CHAIN / 2 + 1;
        Topic topic = Topic.of("tick");
        bus.subscribe(topic.asPattern(), Handler.of("tick", message -> add(0)));
        for (int i = 0; i < 2 * half; i++) {
            if (publication) {
                bus.publish(topic, "x");
            } else {
                add(0);
            }
            queue.drain(1);
        }

        assertThat(queue.failure()).isNull();
        assertThat(received).hasSize(2 * half);
    }

    @Test
    void queueingCannotChangeWhileWorkIsOpen() {
        add(1);
        assertThatIllegalStateException().isThrownBy(() -> queue.setQueued(false))
                .withMessage("Cannot change callback delivery with callbacks pending: 1");
        queue.drain(1);
        long enclosing = queue.enterPublication();
        assertActive(() -> queue.setQueued(false));
        assertActive(queue::clear);
        queue.exitPublication(enclosing);

        queue.setQueued(false);

        assertThat(queue.isQueued()).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> add(2))
                .withMessage("Callbacks are not queued");
    }

    @Test
    void aSendOpensNoPublication() {
        Endpoint endpoint = Endpoint.of("Engine.process");
        bus.registerEndpoint(endpoint, Handler.of("engine", message -> add((Integer) message)));
        bus.subscribe(Pattern.of("outer"), Handler.of("first", message -> {
            bus.publish(Topic.of("nested"), "x");
            bus.send(endpoint, 1);
        }));
        bus.subscribe(Pattern.of("nested"), Handler.of("nested", message -> add(2)));

        bus.publish(Topic.of("outer"), "x");
        queue.drain(10);

        assertThat(received).containsExactly(1, 2);
    }
}
