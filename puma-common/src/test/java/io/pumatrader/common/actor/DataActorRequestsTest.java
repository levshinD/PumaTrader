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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.actor.TestDataActor.ResponseAction;
import io.pumatrader.common.actor.TestDataActor.Seen;
import io.pumatrader.common.component.ComponentRegistry;
import io.pumatrader.common.messages.data.BarsResponse;
import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.common.messages.data.FundingRatesResponse;
import io.pumatrader.common.messages.data.InstrumentResponse;
import io.pumatrader.common.messages.data.InstrumentsResponse;
import io.pumatrader.common.messages.data.QuotesResponse;
import io.pumatrader.common.messages.data.RequestBars;
import io.pumatrader.common.messages.data.RequestCommand;
import io.pumatrader.common.messages.data.RequestFundingRates;
import io.pumatrader.common.messages.data.RequestInstrument;
import io.pumatrader.common.messages.data.RequestInstruments;
import io.pumatrader.common.messages.data.RequestQuotes;
import io.pumatrader.common.messages.data.RequestTrades;
import io.pumatrader.common.messages.data.TradesResponse;
import io.pumatrader.common.msgbus.Handler;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.instruments.InstrumentStubs;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Upstream's request and response tests from {@code actor/tests.rs} (step 6d), with the added
 * Java ones at the end. Upstream sends responses with {@code msgbus::send_response}; the
 * fixture's {@code respond} does the same on the Java bus.
 */
class DataActorRequestsTest {

    private static final ClientId CLIENT = new ClientId("TestClient");
    private static final long NOW = 1_700_000_000_123_456_789L;
    private static final long SECOND = 1_000_000_000L;

    private final ActorFixture fx = new ActorFixture();

    private TestDataActor started() {
        TestDataActor actor = fx.actor();
        actor.start();
        return actor;
    }

    private static QuotesResponse quotes(UUID4 requestId, InstrumentId id, List<QuoteTick> data) {
        return new QuotesResponse(requestId, new ClientId("SOURCE"), List.of(id), data, null,
                null, 47, null);
    }

    private static Seen seen(UUID4 id, boolean completed, @Nullable String reason, int quotes,
            boolean pending) {
        return new Seen(id, completed, reason, quotes, pending);
    }

    // -- Requests and their payloads -------------------------------------------------------------

    @Test
    void requestInstrument() {
        TestDataActor actor = started();
        Instrument instrument = InstrumentStubs.linearBtcusdt();

        UUID4 requestId = actor.requestInstrument(instrument.id(), null, null, null, null);
        fx.respond(requestId, new InstrumentResponse(requestId, CLIENT, instrument.id(),
                instrument, 946_684_800_000_000_000L, 946_771_200_000_000_000L, 0, null));

        assertThat(actor.receivedInstruments).containsExactly(instrument);
    }

    @Test
    void requestInstruments() {
        TestDataActor actor = started();
        Instrument first = InstrumentStubs.linearBtcusdt();
        Instrument second = InstrumentStubs.linearEthusdt();
        Venue venue = first.id().venue();

        UUID4 requestId = actor.requestInstruments(venue, null, null, null, null);
        fx.respond(requestId, new InstrumentsResponse(requestId, CLIENT, venue,
                List.of(first, second), 946_684_800_000_000_000L, 946_771_200_000_000_000L, 0,
                null));

        assertThat(actor.receivedInstruments).containsExactly(first, second);
    }

    @Test
    void requestQuotes() {
        TestDataActor actor = started();
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 0);

        UUID4 requestId = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        fx.respond(requestId, new QuotesResponse(requestId, CLIENT, List.of(AUDUSD_SIM),
                List.of(quote), 1_690_000_000_000_000_000L, 1_700_000_000_000_000_000L, 0,
                null));

        assertThat(actor.receivedQuotes).containsExactly(quote);
    }

    @Test
    void requestQuotesAcceptsEqualStartAndEnd() {
        fx.clock.setTime(NOW);
        TestDataActor actor = started();
        ClientId client = new ClientId("POINT-CLIENT");

        UUID4 requestId = actor.requestQuotes(AUDUSD_SIM, NOW, NOW, 1, client, null);

        assertThat(fx.commands).containsExactly(new RequestQuotes(List.of(AUDUSD_SIM), NOW,
                NOW, 1, client, requestId, NOW, null));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "1, null, start was > now",
        "null, 1, end was > now",
        "-1, -2, start was > end",
    })
    void requestQuotesRejectsInvalidTimeRange(@Nullable Long startOffsetSecs,
            @Nullable Long endOffsetSecs, String expectedError) {
        fx.clock.setTime(NOW);
        TestDataActor actor = started();
        Long start = startOffsetSecs == null ? null : NOW + startOffsetSecs * SECOND;
        Long end = endOffsetSecs == null ? null : NOW + endOffsetSecs * SECOND;

        assertThatThrownBy(() -> actor.requestQuotes(AUDUSD_SIM, start, end, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expectedError);
        assertThat(fx.commands).isEmpty();
        assertThat(actor.pendingRequests()).isEmpty();
    }

    @Test
    void requestBarsRejectsCompositeTypeWithoutRegisteringOrSending() {
        TestDataActor actor = fx.actor();
        BarType barType = BarType.parse("AUD/USD.SIM-1-TICK-LAST-INTERNAL@1-TICK-EXTERNAL");

        assertThatThrownBy(() -> actor.requestBars(barType, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Composite bar types are not supported for `request_bars`, was "
                        + barType + "; request aggregation via the `bar_types` params instead");
        assertThat(fx.commands).isEmpty();
        assertThat(fx.bus.responseHandlerCount()).isZero();
    }

    /** Added: a completion belongs to the next request alone, and runs once, after the hook. */
    @Test
    void aCompletionRunsOnceAfterTheHookForTheNextRequestOnly() {
        List<String> order = new ArrayList<>();
        var actor = fx.register(new DataActor(DataActorConfig.defaults()) {
            @Override
            protected void onDataResponse(DataResponseEnvelope response) {
                order.add("hook " + response.completed());
                throw new IllegalStateException("bad hook");
            }

            UUID4 request(boolean withCompletion) {
                if (withCompletion) {
                    setNextCompletion(id -> {
                        order.add("completion " + isPendingRequest(id));
                        throw new IllegalStateException("bad completion");
                    });
                }
                return requestQuotes(AUDUSD_SIM, null, null, null, null, null);
            }
        });
        UUID4 first = actor.request(true);
        UUID4 second = actor.request(false);

        fx.bus.sendResponse(first, DataResponseEnvelope.of(quotes(first, AUDUSD_SIM, List.of()),
                false, null), false);
        fx.bus.sendResponse(first, DataResponseEnvelope.terminal(first, "failed"), true);
        fx.bus.sendResponse(second, DataResponseEnvelope.terminal(second, null), true);

        assertThat(order).containsExactly("hook false", "hook true", "completion false",
                "hook true");
        assertThat(fx.sink.lines()).extracting(line -> line.message())
                .filteredOn(line -> line.startsWith("bad"))
                .containsExactly("bad hook", "bad hook", "bad completion", "bad hook");
    }

    /** The families in scope; upstream's data and book requests are skipped (spec, 6d). */
    @Test
    void requestFacadeSendsExactCommandMatrix() {
        fx.clock.setTime(NOW);
        long start = NOW - 2 * SECOND;
        long end = NOW - SECOND;
        TestDataActor actor = fx.actor();
        InstrumentId id = AUDUSD_SIM;
        ClientId client = new ClientId("MATRIX-CLIENT");
        BarType barType = BarType.parse(id + "-3-MINUTE-LAST-EXTERNAL");
        Params params = ActorFixture.params("matrix", 23);

        UUID4 instrumentId = actor.requestInstrument(id, start, end, client, params);
        UUID4 instrumentsId = actor.requestInstruments(id.venue(), start, end, client, params);
        UUID4 tradesId = actor.requestTrades(id, start, end, 17, client, params);
        UUID4 fundingId = actor.requestFundingRates(id, start, end, 17, client, params);
        UUID4 barsId = actor.requestBars(barType, start, end, 17, client, params);

        assertThat(fx.commands).containsExactly(
                new RequestInstrument(List.of(id), start, end, client, instrumentId, NOW,
                        params),
                new RequestInstruments(start, end, client, id.venue(), instrumentsId, NOW,
                        params),
                new RequestTrades(List.of(id), start, end, 17, client, tradesId, NOW, params),
                new RequestFundingRates(List.of(id), start, end, 17, client, fundingId, NOW,
                        params),
                new RequestBars(List.of(barType), start, end, 17, client, barsId, NOW,
                        params));
        assertThat(fx.bus.reqCount()).isEqualTo(5);
        assertThat(actor.pendingRequests())
                .containsExactly(instrumentId, instrumentsId, tradesId, fundingId, barsId);
    }

    @Test
    void requestTrades() {
        TestDataActor actor = started();
        TradeTick trade = ActorFixture.trade(AUDUSD_SIM, 0);

        UUID4 requestId = actor.requestTrades(AUDUSD_SIM, null, null, null, null, null);
        fx.respond(requestId, new TradesResponse(requestId, CLIENT, List.of(AUDUSD_SIM),
                List.of(trade), 1_695_000_000_000_000_000L, 1_699_000_000_000_000_000L, 0,
                null));

        assertThat(actor.receivedTrades).containsExactly(trade);
    }

    @Test
    void requestFundingRates() {
        TestDataActor actor = started();
        var fundingRate = new FundingRateUpdate(AUDUSD_SIM, Decimal.parse("0.0001"), null, null,
                0, 0);

        UUID4 requestId = actor.requestFundingRates(AUDUSD_SIM, null, null, null, null, null);
        fx.respond(requestId, new FundingRatesResponse(requestId, CLIENT, AUDUSD_SIM,
                List.of(fundingRate), 1_695_000_000_000_000_000L, 1_699_000_000_000_000_000L,
                0, null));

        assertThat(actor.receivedFundingRates).containsExactly(fundingRate);
    }

    @Test
    void requestBars() {
        TestDataActor actor = started();
        BarType requested = BarType.parse(AUDUSD_SIM + "-1-MINUTE-LAST-INTERNAL");
        BarType returned = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-EXTERNAL");
        Bar bar = ActorFixture.bar(returned);

        UUID4 requestId = actor.requestBars(requested, null, null, null, null, null);
        fx.respond(requestId, new BarsResponse(requestId, CLIENT, returned, List.of(bar),
                1_700_000_000_000_000_000L, 1_705_000_000_000_000_000L, 0, null));

        assertThat(actor.receivedBars).containsExactly(bar);
    }

    // -- Envelopes and groups --------------------------------------------------------------------

    @Test
    void requestEnvelopesPreserveHandlerAndAllowCompletionChaining() {
        TestDataActor actor = fx.actor();
        actor.requestAfterCompletion = AUDUSD_SIM;
        UUID4 root = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        UUID4 group = actor.requestGroup(List.of(root), null);
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 0);
        UUID4 child = UUID4.parse("00000000-0000-4000-8000-0000000000c1");

        fx.respond(DataResponseEnvelope.of(quotes(root, AUDUSD_SIM, List.of(quote)), false,
                child));
        DataResponseEnvelope terminal =
                DataResponseEnvelope.terminal(root, "second source failed");
        fx.respond(terminal);
        fx.respond(terminal);

        List<RequestCommand> commands = fx.requests();
        assertThat(commands).hasSize(2);
        assertThat(commands.get(0)).isInstanceOf(RequestQuotes.class);
        assertThat(commands.get(0).requestId()).isEqualTo(root);
        RequestTrades next = (RequestTrades) commands.get(1);
        assertThat(next.instrumentIds()).containsExactly(AUDUSD_SIM);
        assertThat(actor.chainedRequest).isEqualTo(next.requestId());
        assertThat(actor.receivedQuotes).containsExactly(quote);
        assertThat(actor.responses).containsExactly(
                seen(root, false, null, 1, true),
                seen(root, true, "second source failed", 1, false),
                seen(group, true, "Request " + root + ": second source failed", 1, false));
        assertThat(actor.isPendingRequest(next.requestId())).isTrue();
        assertThat(actor.isPendingRequest(root)).isFalse();
        assertThat(actor.isPendingRequest(group)).isFalse();
        assertThat(fx.bus.responseHandler(root)).isNull();
    }

    @ParameterizedTest(name = "groupHook={0}")
    @ValueSource(booleans = {false, true})
    void requestGroupPreservesPayloadAndTerminalOrder(boolean groupHook) {
        TestDataActor actor = fx.actor();
        UUID4 child = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        UUID4 first = actor.requestGroup(List.of(child), null);
        UUID4 second = actor.requestGroup(List.of(child), null);
        actor.responseActionId = groupHook ? first : child;
        actor.responseAction = ResponseAction.GROUP;
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 0);
        var intermediate = DataResponseEnvelope.of(quotes(child, AUDUSD_SIM, List.of(quote)),
                false, UUID4.parse("00000000-0000-4000-8000-0000000000c2"));
        DataResponseEnvelope terminal = DataResponseEnvelope.terminal(child, null);

        fx.respond(intermediate);
        fx.respond(terminal);
        fx.respond(terminal);
        fx.respond(intermediate);

        UUID4 nested = actor.groupedRequest;
        assertThat(nested).isNotNull();
        UUID4 late = UUID4.parse("00000000-0000-4000-8000-0000000000c3");
        assertThat(actor.requestGroup(List.of(child), late)).isEqualTo(late);
        assertThatThrownBy(() -> actor.requestGroup(List.of(child), late))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Request ID already registered: " + late);
        assertThat(actor.receivedQuotes).containsExactly(quote);
        assertThat(actor.responses).containsExactly(
                seen(child, false, null, 1, true),
                seen(child, true, null, 1, false),
                seen(first, true, null, 1, false),
                seen(second, true, null, 1, false),
                seen(nested, true, null, 1, false),
                seen(late, true, null, 1, false));
    }

    @Test
    void requestGroupCleanupPreservesUnrelatedBusHandler() {
        TestDataActor actor = fx.actor();
        UUID4 child = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        UUID4 foreign = UUID4.parse("00000000-0000-4000-8000-0000000000f1");
        var received = new ArrayList<UUID4>();
        fx.bus.registerResponseHandler(foreign, Handler.of("foreign",
                response -> received.add(((DataResponseEnvelope) response).correlationId())));

        assertThat(actor.requestGroup(List.of(child), foreign)).isEqualTo(foreign);
        actor.reset();
        fx.respond(DataResponseEnvelope.terminal(foreign, null));

        assertThat(received).containsExactly(foreign);
        assertThat(fx.bus.responseHandler(child)).isNull();
    }

    @ParameterizedTest(name = "phase={0}")
    @ValueSource(strings = {"payload", "child", "group", "hook_error"})
    void requestGroupCleanupDuringDelivery(String phase) {
        TestDataActor actor = fx.actor();
        UUID4 child = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        UUID4 first = actor.requestGroup(List.of(child), null);
        UUID4 second = actor.requestGroup(List.of(child), null);
        switch (phase) {
            case "payload" -> actor.resetAfterQuotes = true;
            case "child" -> setAction(actor, child, ResponseAction.RESET);
            case "group" -> setAction(actor, first, ResponseAction.RESET);
            default -> setAction(actor, child, ResponseAction.FAIL);
        }
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 0);

        fx.respond(DataResponseEnvelope.of(quotes(child, AUDUSD_SIM, List.of(quote)), true,
                null));

        List<UUID4> expected = switch (phase) {
            case "payload" -> List.of();
            case "child" -> List.of(child);
            case "group" -> List.of(child, first);
            default -> List.of(child, first, second);
        };
        assertThat(actor.responses).containsExactlyElementsOf(
                expected.stream().map(id -> seen(id, true, null, 1, false)).toList());
        assertThat(actor.isPendingRequest(child)).isFalse();
        assertThat(actor.isPendingRequest(first)).isFalse();
        assertThat(actor.isPendingRequest(second)).isFalse();
        if (!phase.equals("hook_error")) {
            assertThatThrownBy(() -> actor.requestGroup(List.of(child), null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Unknown request ID: " + child);
        }
    }

    private static void setAction(TestDataActor actor, UUID4 id, ResponseAction action) {
        actor.responseActionId = id;
        actor.responseAction = action;
    }

    /**
     * Upstream queues commands through a synchronous command sender, then drains the queue,
     * answering each request with a terminal envelope. Java has no data command queue yet: the
     * fixture's recording endpoint is the queue, and each drain answers the requests queued
     * before it started.
     */
    @Test
    void requestGroupChainsThroughSyncCommandQueue() {
        TestDataActor actor = fx.actor();
        actor.requestAfterCompletion = AUDUSD_SIM;
        UUID4 child = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        UUID4 group = actor.requestGroup(List.of(child), null);
        assertThat(actor.responses).isEmpty();

        var queue = new CommandQueue();
        queue.drain();
        UUID4 chained = actor.chainedRequest;
        assertThat(chained).isNotNull();
        assertThat(actor.responses).containsExactly(seen(child, true, null, 0, false),
                seen(group, true, null, 0, false));
        assertThat(actor.isPendingRequest(chained)).isTrue();

        queue.drain();
        assertThat(actor.responses).containsExactly(seen(child, true, null, 0, false),
                seen(group, true, null, 0, false), seen(chained, true, null, 0, false));
        assertThat(actor.isPendingRequest(chained)).isFalse();
        assertThat(queue.isEmpty()).isTrue();
    }

    /** The recorded commands as a queue, read from a cursor. */
    private final class CommandQueue {
        private int next;

        void drain() {
            int end = fx.commands.size();
            while (next < end) {
                if (fx.commands.get(next++) instanceof RequestCommand request) {
                    fx.respond(DataResponseEnvelope.terminal(request.requestId(), null));
                }
            }
        }

        boolean isEmpty() {
            return next == fx.commands.size();
        }
    }

    // -- Cleanup ---------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource({"reset, false", "dispose, false", "stop, true", "fault, false"})
    void requestHandlerLifecycle(String operation, boolean retained) {
        TestDataActor actor = fx.actor();
        if (operation.equals("stop") || operation.equals("fault")) {
            actor.start();
        }
        UUID4 request = actor.requestInstrument(AUDUSD_SIM, null, null, null, null);

        switch (operation) {
            case "reset" -> actor.reset();
            case "dispose" -> actor.dispose();
            case "stop" -> actor.stop();
            default -> actor.fault();
        }

        assertThat(actor.isPendingRequest(request)).isEqualTo(retained);
        assertThat(fx.bus.responseHandler(request) != null).isEqualTo(retained);
        assertThat(actor.responses).isEmpty();
    }

    /** Upstream's {@code FailingRetirementActor}: reset, dispose and fault hooks fail. */
    private static final class FailingRetirementActor extends DataActor {
        @Override
        protected void onStart() {}

        @Override
        protected void onReset() {
            throw new IllegalStateException("reset failed");
        }

        @Override
        protected void onDispose() {
            throw new IllegalStateException("dispose failed");
        }

        @Override
        protected void onFault() {
            throw new IllegalStateException("fault failed");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"reset, reset failed, true", "dispose, dispose failed, true",
        "fault, fault failed, false"})
    void failedRetirementRequestCleanup(String operation, String expectedError,
            boolean retained) {
        FailingRetirementActor actor = fx.register(new FailingRetirementActor());
        var registry = new ComponentRegistry();
        registry.register(actor);
        if (operation.equals("fault")) {
            actor.start();
        }
        UUID4 request = actor.requestInstrument(AUDUSD_SIM, null, null, null, null);

        Runnable call = switch (operation) {
            case "reset" -> actor::reset;
            case "dispose" -> actor::dispose;
            default -> actor::fault;
        };
        assertThatThrownBy(call::run).hasMessage(expectedError);
        assertThat(actor.isPendingRequest(request)).isEqualTo(retained);
        assertThat(fx.bus.responseHandler(request) != null).isEqualTo(retained);

        registry.releaseSubscriptions(actor.componentId());

        assertThat(actor.isPendingRequest(request)).isFalse();
        assertThat(fx.bus.responseHandler(request)).isNull();
    }

    // -- Added -----------------------------------------------------------------------------------

    @Test
    void unregisteredActorRefusesToRequest() {
        var actor = new TestDataActor();

        assertThatThrownBy(() -> actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Actor has not been registered with a Trader");
        assertThatThrownBy(() -> actor.requestGroup(List.of(), null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void invalidRequestListsHaveNoEffects() {
        TestDataActor actor = fx.actor();
        InstrumentId other = InstrumentId.parse("AUD/USD.OTHER");

        assertThatThrownBy(() -> actor.requestQuotes(List.of(), null, null, null, null, null))
                .hasMessage("instrument IDs cannot be empty");
        assertThatThrownBy(() -> actor.requestTrades(List.of(AUDUSD_SIM, other), null, null,
                null, null, null))
                .hasMessage("multiple instrument venues require an explicit client ID");
        assertThatThrownBy(() -> actor.requestQuotes(List.of(AUDUSD_SIM, GBPUSD_SIM), null,
                null, 5, null, null))
                .hasMessage("A record limit is unsupported for multi-instrument quotes requests");
        assertThatThrownBy(() -> actor.requestTrades(List.of(AUDUSD_SIM, GBPUSD_SIM), null,
                null, 5, null, null))
                .hasMessage("A record limit is unsupported for multi-instrument trades requests");
        assertThatThrownBy(() -> actor.requestInstruments(null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(fx.commands).isEmpty();
        assertThat(fx.bus.responseHandlerCount()).isZero();
        assertThat(actor.pendingRequests()).isEmpty();
    }

    @Test
    void multiInstrumentRequestWithClientSpansVenues() {
        TestDataActor actor = fx.actor();
        InstrumentId other = InstrumentId.parse("AUD/USD.OTHER");

        UUID4 id = actor.requestQuotes(List.of(AUDUSD_SIM, other, AUDUSD_SIM), null, null, null,
                CLIENT, null);

        assertThat(fx.commands).containsExactly(new RequestQuotes(List.of(AUDUSD_SIM, other),
                null, null, null, CLIENT, id, 0, null));
    }

    @Test
    void requestBarsRefusesWarmup() {
        TestDataActor actor = fx.actor();
        BarType barType = BarType.parse(AUDUSD_SIM + "-1-MINUTE-LAST-EXTERNAL");
        Params params = Params.builder().put("update_subscriptions", true).build();

        assertThatThrownBy(() -> actor.requestBars(barType, null, null, null, null, params))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Bar warm-up (`update_subscriptions`) is not supported yet");
        assertThat(fx.commands).isEmpty();
        assertThat(fx.bus.responseHandlerCount()).isZero();
    }

    @Test
    void responsesArriveWhileNotRunning() {
        TestDataActor actor = fx.actor();
        QuoteTick quote = ActorFixture.quote(AUDUSD_SIM, 0);

        UUID4 id = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        fx.respond(id, quotes(id, AUDUSD_SIM, List.of(quote)));

        assertThat(actor.receivedQuotes).containsExactly(quote);
        assertThat(actor.responses).containsExactly(seen(id, true, null, 1, false));
    }

    @Test
    void lateResponseAfterResetIsDropped() {
        TestDataActor actor = fx.actor();
        UUID4 id = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        actor.reset();

        actor.handleResponse(DataResponseEnvelope.terminal(id, null));

        assertThat(actor.responses).isEmpty();
        assertThat(actor.pendingRequests()).isEmpty();
    }

    @Test
    void historicalHookErrorIsLoggedAndTheResponseCompletes() {
        TestDataActor actor = fx.register(new TestDataActor() {
            @Override
            protected void onHistoricalQuotes(List<QuoteTick> quotes) {
                throw new IllegalStateException("history failed");
            }
        });
        UUID4 id = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);

        fx.respond(id, quotes(id, AUDUSD_SIM, List.of(ActorFixture.quote(AUDUSD_SIM, 0))));

        assertThat(fx.sink.lines()).anyMatch(line -> line.message().equals("history failed"));
        assertThat(actor.responses).containsExactly(seen(id, true, null, 0, false));
    }

    @Test
    void sameSeedGivesTheSameRequestIds() {
        var other = new ActorFixture();
        TestDataActor first = fx.actor();
        TestDataActor second = other.actor();

        first.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        first.requestGroup(first.pendingRequests(), null);
        second.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        second.requestGroup(second.pendingRequests(), null);

        assertThat(fx.commands).isEqualTo(other.commands);
        assertThat(first.pendingRequests()).isEqualTo(second.pendingRequests());
    }

    @Test
    void requestsAreLoggedOnlyWithLogCommands() {
        TestDataActor quiet = fx.register(new TestDataActor(
                new DataActorConfig(DataActorConfig.defaults().componentId(), true, false)));
        quiet.requestQuotes(AUDUSD_SIM, null, null, null, null, null);
        var loud = new ActorFixture();
        TestDataActor actor = loud.actor();
        UUID4 id = actor.requestQuotes(AUDUSD_SIM, null, null, null, null, null);

        assertThat(fx.sink.lines()).noneMatch(line -> line.message().startsWith("[CMD]-->"));
        assertThat(loud.sink.lines()).anyMatch(line -> line.message().equals("[CMD]--> "
                + new RequestQuotes(List.of(AUDUSD_SIM), null, null, null, null, id, 0, null)));
    }
}
