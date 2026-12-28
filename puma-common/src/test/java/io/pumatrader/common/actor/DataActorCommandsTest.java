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
import static io.pumatrader.common.actor.ActorFixture.params;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.messages.data.DataCommand;
import io.pumatrader.common.messages.data.InstrumentListCommand;
import io.pumatrader.common.messages.data.SubscribeBars;
import io.pumatrader.common.messages.data.SubscribeCommand;
import io.pumatrader.common.messages.data.SubscribeFundingRates;
import io.pumatrader.common.messages.data.SubscribeIndexPrices;
import io.pumatrader.common.messages.data.SubscribeInstrument;
import io.pumatrader.common.messages.data.SubscribeInstruments;
import io.pumatrader.common.messages.data.SubscribeMarkPrices;
import io.pumatrader.common.messages.data.SubscribeQuotes;
import io.pumatrader.common.messages.data.SubscribeTrades;
import io.pumatrader.common.messages.data.UnsubscribeBars;
import io.pumatrader.common.messages.data.UnsubscribeCommand;
import io.pumatrader.common.messages.data.UnsubscribeFundingRates;
import io.pumatrader.common.messages.data.UnsubscribeIndexPrices;
import io.pumatrader.common.messages.data.UnsubscribeInstrument;
import io.pumatrader.common.messages.data.UnsubscribeInstruments;
import io.pumatrader.common.messages.data.UnsubscribeMarkPrices;
import io.pumatrader.common.messages.data.UnsubscribeQuotes;
import io.pumatrader.common.messages.data.UnsubscribeTrades;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The commands {@link DataActor} sends, and how it routes and releases them. */
class DataActorCommandsTest {

    private static final Venue SIM = new Venue("SIM");

    private final ActorFixture fixture = new ActorFixture();

    private static UUID4 commandId(DataCommand command) {
        return switch (command) {
            case SubscribeCommand c -> c.commandId();
            case UnsubscribeCommand c -> c.commandId();
            default -> throw new AssertionError("not a subscription command: " + command);
        };
    }

    private static @Nullable UUID4 correlationId(DataCommand command) {
        return switch (command) {
            case SubscribeCommand c -> c.correlationId();
            case UnsubscribeCommand c -> c.correlationId();
            default -> throw new AssertionError("not a subscription command: " + command);
        };
    }

    private static List<InstrumentId> members(DataCommand command) {
        return ((InstrumentListCommand<?>) command).instrumentIds();
    }

    // -- Commands ------------------------------------------------------------------------------

    @Test
    void subscriptionFacadeSendsExactCommandMatrix() {
        long nowNs = 1_700_000_000_123_456_789L;
        fixture.clock.setTime(nowNs);
        TestDataActor actor = fixture.actor();
        InstrumentId instrumentId = AUDUSD_SIM;
        var clientId = new ClientId("MATRIX-CLIENT");
        BarType barType = BarType.parse(instrumentId + "-3-MINUTE-LAST-EXTERNAL");
        Params params = params("matrix", 23);
        var callerClientId = new ClientId("CALLER-MATRIX-CLIENT");
        Params callerParams = params("matrix", 29);

        for (var call : List.of(List.of(clientId, params), List.of(callerClientId, callerParams))) {
            var client = (ClientId) call.get(0);
            var p = (Params) call.get(1);
            actor.subscribeInstrument(instrumentId, client, p);
            actor.subscribeInstruments(SIM, client, p);
            actor.subscribeQuotes(instrumentId, client, p);
            actor.subscribeTrades(instrumentId, client, p);
            actor.subscribeBars(barType, client, p);
            actor.subscribeMarkPrices(instrumentId, client, p);
            actor.subscribeIndexPrices(instrumentId, client, p);
            actor.subscribeFundingRates(instrumentId, client, p);
        }

        actor.unsubscribeInstrument(instrumentId, callerClientId, callerParams);
        actor.unsubscribeInstruments(SIM, callerClientId, callerParams);
        actor.unsubscribeQuotes(instrumentId, callerClientId, callerParams);
        actor.unsubscribeTrades(instrumentId, callerClientId, callerParams);
        actor.unsubscribeBars(barType, callerClientId, callerParams);
        actor.unsubscribeMarkPrices(instrumentId, callerClientId, callerParams);
        actor.unsubscribeIndexPrices(instrumentId, callerClientId, callerParams);
        actor.unsubscribeFundingRates(instrumentId, callerClientId, callerParams);

        List<DataCommand> commands = fixture.commands;
        assertThat(commands).extracting(Object::getClass).containsExactly(
                SubscribeInstrument.class, SubscribeInstruments.class, SubscribeQuotes.class,
                SubscribeTrades.class, SubscribeBars.class, SubscribeMarkPrices.class,
                SubscribeIndexPrices.class, SubscribeFundingRates.class,
                UnsubscribeInstrument.class, UnsubscribeInstruments.class, UnsubscribeQuotes.class,
                UnsubscribeTrades.class, UnsubscribeBars.class, UnsubscribeMarkPrices.class,
                UnsubscribeIndexPrices.class, UnsubscribeFundingRates.class);
        assertThat(commands).extracting(DataCommand::clientId).containsOnly(clientId);
        assertThat(commands).extracting(DataCommand::tsInit).containsOnly(nowNs);
        assertThat(commands).extracting(DataActorCommandsTest::correlationId).containsOnlyNulls();
        assertThat(commands).extracting(DataCommand::params).containsOnly(params);
        assertThat(commands).extracting(DataCommand::venue).containsOnly(SIM);
        assertThat(commands.stream().map(DataActorCommandsTest::commandId).distinct())
                .hasSize(16);

        for (DataCommand command : commands) {
            switch (command) {
                case InstrumentListCommand<?> c ->
                        assertThat(c.singleInstrumentId()).isEqualTo(instrumentId);
                case SubscribeBars c -> assertThat(c.barTypes()).containsExactly(barType);
                case UnsubscribeBars c -> assertThat(c.barTypes()).containsExactly(barType);
                case SubscribeInstruments c -> assertThat(c.venue()).isEqualTo(SIM);
                case UnsubscribeInstruments c -> assertThat(c.venue()).isEqualTo(SIM);
                default -> throw new AssertionError("unexpected command " + command);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"OTHER", "SYNTH"})
    void tradeListsPreserveExplicitClientAndSyntheticRoutes(String secondVenue) {
        long now = 47;
        fixture.clock.setTime(now);
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("BTC/USD.SIM");
        InstrumentId second = InstrumentId.parse("ETH/USD." + secondVenue);
        InstrumentId third = InstrumentId.parse("SOL/USD.SIM");
        var clientId = new ClientId("ORIGINAL");
        Params params = params("route", 59);

        actor.subscribeTrades(List.of(third, second, first, third), clientId, params);
        actor.subscribeTrades(List.of(first, second), clientId, null);
        actor.unsubscribeTrades(List.of(first, third, second), new ClientId("FALLBACK"), null);

        record Expected(boolean subscribe, List<InstrumentId> ids, @Nullable Venue venue) {}
        List<Expected> expected = secondVenue.equals("SYNTH")
                ? List.of(
                        new Expected(true, List.of(third, first), first.venue()),
                        new Expected(true, List.of(second), second.venue()),
                        new Expected(false, List.of(first, third), first.venue()),
                        new Expected(false, List.of(second), second.venue()))
                : List.of(
                        new Expected(true, List.of(third, second, first), null),
                        new Expected(false, List.of(first, third, second), null));

        List<DataCommand> commands = fixture.commands;
        assertThat(commands).hasSize(expected.size());
        for (int i = 0; i < commands.size(); i++) {
            DataCommand command = commands.get(i);
            Expected e = expected.get(i);
            UUID4 id = commandId(command);
            DataCommand want = e.subscribe()
                    ? new SubscribeTrades(e.ids(), clientId, e.venue(), id, now, null, params)
                    : new UnsubscribeTrades(e.ids(), clientId, e.venue(), id, now, null, params);
            assertThat(command).isEqualTo(want);
        }
        assertThat(commands.stream().map(DataActorCommandsTest::commandId).distinct())
                .hasSize(commands.size());
    }

    @Test
    void quoteListReleasePreservesAcquisitionBoundaries() {
        long now = 23;
        fixture.clock.setTime(now);
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("(1)ESM4___((1))ESU4.GLBX");
        InstrumentId second = InstrumentId.parse("ESM4.GLBX");
        Params params = Params.builder().put("aggregate_spread_quotes", true).build();

        actor.subscribeQuotes(first, null, params);
        actor.subscribeQuotes(second, null, params);
        actor.unsubscribeQuotes(List.of(first, second), null, params);

        List<DataCommand> commands = fixture.commands;
        assertThat(commands).extracting(Object::getClass).containsExactly(SubscribeQuotes.class,
                SubscribeQuotes.class, UnsubscribeQuotes.class, UnsubscribeQuotes.class);
        var firstSubscribe = (SubscribeQuotes) commands.get(0);
        var secondSubscribe = (SubscribeQuotes) commands.get(1);
        var firstRelease = (UnsubscribeQuotes) commands.get(2);
        var secondRelease = (UnsubscribeQuotes) commands.get(3);
        assertThat(firstSubscribe.instrumentIds()).containsExactly(first);
        assertThat(secondSubscribe.instrumentIds()).containsExactly(second);
        assertThat(firstRelease.instrumentIds()).containsExactly(first);
        assertThat(secondRelease.instrumentIds()).containsExactly(second);
        assertThat(firstRelease.clientId()).isNull();
        assertThat(secondRelease.clientId()).isNull();
        assertThat(firstRelease.venue()).isEqualTo(first.venue());
        assertThat(secondRelease.venue()).isEqualTo(second.venue());
        assertThat(firstRelease.params()).isEqualTo(params);
        assertThat(secondRelease.params()).isEqualTo(params);
        assertThat(firstRelease.tsInit()).isEqualTo(now);
        assertThat(secondRelease.tsInit()).isEqualTo(now);
        assertThat(firstRelease.correlationId()).isNull();
        assertThat(secondRelease.correlationId()).isNull();
        assertThat(firstRelease.commandId()).isNotEqualTo(secondRelease.commandId());
        assertThat(firstRelease.commandId()).isNotEqualTo(firstSubscribe.commandId());
        assertThat(secondRelease.commandId()).isNotEqualTo(secondSubscribe.commandId());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void identifierListSubscriptionsRetainEachInstrumentRoute(boolean quotes) {
        long now = 123_456_789;
        fixture.clock.setTime(now);
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("BTC/USD.SIM");
        InstrumentId second = InstrumentId.parse("ETH/USD.OTHER");
        InstrumentId third = InstrumentId.parse("SOL/USD.SIM");
        var firstClient = new ClientId("FIRST-CLIENT");
        var secondClient = new ClientId("SECOND-CLIENT");
        Params firstParams = params("route", 37);
        Params secondParams = params("route", 59);

        if (quotes) {
            actor.subscribeQuotes(List.of(second, first, second), firstClient, firstParams);
            actor.subscribeQuotes(first, secondClient, secondParams);
            actor.unsubscribeQuotes(List.of(second, second), secondClient, secondParams);
            actor.subscribeQuotes(List.of(first, third), secondClient, secondParams);
            actor.unsubscribeQuotes(List.of(third, second, first, third), secondClient,
                    secondParams);
        } else {
            actor.subscribeTrades(List.of(second, first, second), firstClient, firstParams);
            actor.subscribeTrades(first, secondClient, secondParams);
            actor.unsubscribeTrades(List.of(second, second), secondClient, secondParams);
            actor.subscribeTrades(List.of(first, third), secondClient, secondParams);
            actor.unsubscribeTrades(List.of(third, second, first, third), secondClient,
                    secondParams);
        }

        record Expected(boolean subscribe, List<InstrumentId> ids, ClientId client,
                @Nullable Venue venue, Params params) {}
        List<Expected> expected = List.of(
                new Expected(true, List.of(second, first), firstClient, null, firstParams),
                new Expected(false, List.of(second), firstClient, null, firstParams),
                new Expected(true, List.of(third), secondClient, first.venue(), secondParams),
                new Expected(false, List.of(third), secondClient, first.venue(), secondParams),
                new Expected(false, List.of(first), firstClient, null, firstParams));

        List<DataCommand> commands = fixture.commands;
        assertThat(commands).hasSize(expected.size());
        for (int i = 0; i < commands.size(); i++) {
            DataCommand command = commands.get(i);
            Expected e = expected.get(i);
            UUID4 id = commandId(command);
            DataCommand want;
            if (quotes) {
                want = e.subscribe()
                        ? new SubscribeQuotes(e.ids(), e.client(), e.venue(), id, now, null,
                                e.params())
                        : new UnsubscribeQuotes(e.ids(), e.client(), e.venue(), id, now, null,
                                e.params());
            } else {
                want = e.subscribe()
                        ? new SubscribeTrades(e.ids(), e.client(), e.venue(), id, now, null,
                                e.params())
                        : new UnsubscribeTrades(e.ids(), e.client(), e.venue(), id, now, null,
                                e.params());
            }
            assertThat(command).isEqualTo(want);
        }
        assertThat(commandId(commands.get(3))).isNotEqualTo(commandId(commands.get(4)));
        assertThat(commands.stream().map(DataActorCommandsTest::commandId).distinct())
                .hasSize(5);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void identifierListSubscriptionDeliversAndReleasesEachTopic(boolean quotes) {
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("BTC/USD.SIM");
        InstrumentId second = InstrumentId.parse("ETH/USD.SIM");
        actor.start();
        if (quotes) {
            actor.subscribeQuotes(List.of(second, first, second), null, null);
        } else {
            actor.subscribeTrades(List.of(second, first, second), null, null);
        }
        QuoteTick quoteFirst = ActorFixture.quote(first, 17);
        QuoteTick quoteSecond = ActorFixture.quote(second, 23);
        TradeTick tradeFirst = ActorFixture.trade(first, 31);
        TradeTick tradeSecond = ActorFixture.trade(second, 41);
        Runnable publishBoth = () -> {
            if (quotes) {
                fixture.publishQuote(first, quoteFirst);
                fixture.publishQuote(second, quoteSecond);
            } else {
                fixture.publishTrade(first, tradeFirst);
                fixture.publishTrade(second, tradeSecond);
            }
        };

        publishBoth.run();
        if (quotes) {
            actor.unsubscribeQuotes(first, null, null);
        } else {
            actor.unsubscribeTrades(first, null, null);
        }
        publishBoth.run();
        if (quotes) {
            actor.unsubscribeQuotes(List.of(first, second), null, null);
            fixture.publishQuote(second, quoteSecond);
        } else {
            actor.unsubscribeTrades(List.of(first, second), null, null);
            fixture.publishTrade(second, tradeSecond);
        }

        assertThat(actor.receivedQuotes)
                .isEqualTo(quotes ? List.of(quoteFirst, quoteSecond, quoteSecond) : List.of());
        assertThat(actor.receivedTrades)
                .isEqualTo(quotes ? List.of() : List.of(tradeFirst, tradeSecond, tradeSecond));
    }

    @ParameterizedTest(name = "quotes={0} subscribe={1} mixedVenues={2}")
    @CsvSource({
        "true, true, false", "true, true, true", "true, false, false", "true, false, true",
        "false, true, false", "false, true, true", "false, false, false", "false, false, true"})
    void invalidIdentifierListHasNoSubscriptionEffects(boolean quotes, boolean subscribe,
            boolean mixedVenues) {
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("BTC/USD.SIM");
        InstrumentId second = InstrumentId.parse("ETH/USD.OTHER");
        List<InstrumentId> ids = mixedVenues ? List.of(first, second) : List.of();

        if (mixedVenues && !subscribe) {
            var clientId = new ClientId("ORIGINAL");
            if (quotes) {
                actor.subscribeQuotes(ids, clientId, null);
            } else {
                actor.subscribeTrades(ids, clientId, null);
            }
        }

        Runnable call = () -> {
            if (quotes && subscribe) {
                actor.subscribeQuotes(ids, null, null);
            } else if (quotes) {
                actor.unsubscribeQuotes(ids, null, null);
            } else if (subscribe) {
                actor.subscribeTrades(ids, null, null);
            } else {
                actor.unsubscribeTrades(ids, null, null);
            }
        };
        String kind = quotes ? "quote" : "trade";
        assertThatThrownBy(call::run)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(mixedVenues
                        ? "invalid " + kind + " subscription identifier list: multiple "
                                + "instrument venues require an explicit client ID"
                        : "invalid " + kind + " subscription identifier list: instrument IDs "
                                + "cannot be empty");
        int held = mixedVenues && !subscribe ? 1 : 0;
        assertThat(fixture.commands).hasSize(held);
        for (InstrumentId id : List.of(first, second)) {
            assertThat(fixture.bus.exactSubscriberCount(QuoteTick.class,
                    fixture.bus.switchboard().quotesTopic(id))).isEqualTo(quotes ? held : 0);
            assertThat(fixture.bus.exactSubscriberCount(TradeTick.class,
                    fixture.bus.switchboard().tradesTopic(id))).isEqualTo(quotes ? 0 : held);
        }
    }

    // -- Release -------------------------------------------------------------------------------

    @Test
    void releaseSubscriptionsEmitsRetainedUnsubscribeCommands() {
        long subscribeNs = 1_700_000_000_123_456_789L;
        long releaseNs = 1_700_000_001_987_654_321L;
        fixture.clock.setTime(subscribeNs);
        TestDataActor actor = fixture.actor();
        InstrumentId instrumentId = AUDUSD_SIM;
        var barClientId = new ClientId("RETAINED-BAR-CLIENT");
        var remainingClientId = new ClientId("RETAINED-REMAINING-CLIENT");
        BarType barType = BarType.parse(instrumentId + "-3-MINUTE-LAST-EXTERNAL");
        Params barParams = params("bar-route", 41);
        Params remainingParams = params("remaining-route", 47);

        actor.subscribeBars(barType, barClientId, barParams);
        actor.subscribeInstrument(instrumentId, remainingClientId, remainingParams);
        actor.subscribeInstruments(instrumentId.venue(), remainingClientId, remainingParams);
        actor.subscribeQuotes(instrumentId, remainingClientId, remainingParams);
        actor.subscribeTrades(instrumentId, remainingClientId, remainingParams);
        actor.subscribeMarkPrices(instrumentId, remainingClientId, remainingParams);
        actor.subscribeIndexPrices(instrumentId, remainingClientId, remainingParams);
        actor.subscribeFundingRates(instrumentId, remainingClientId, remainingParams);

        var subscribeIds = new HashSet<UUID4>();
        fixture.subscribes().forEach(c -> subscribeIds.add(c.commandId()));
        assertThat(subscribeIds).hasSize(8);

        fixture.commands.clear();
        fixture.clock.setTime(releaseNs);
        actor.releaseSubscriptions();
        actor.releaseSubscriptions();

        List<UnsubscribeCommand> commands = fixture.unsubscribes();
        assertThat(fixture.commands).hasSize(8).hasSameSizeAs(commands);
        var releaseIds = new HashSet<UUID4>();
        commands.forEach(c -> releaseIds.add(c.commandId()));
        assertThat(releaseIds).hasSize(8).doesNotContainAnyElementsOf(subscribeIds);

        var released = new ArrayList<String>();
        for (UnsubscribeCommand command : commands) {
            String name = switch (command) {
                case UnsubscribeBars c -> "bars";
                case UnsubscribeInstrument c -> "instrument";
                case UnsubscribeInstruments c -> "instruments";
                case UnsubscribeQuotes c -> "quotes";
                case UnsubscribeTrades c -> "trades";
                case UnsubscribeMarkPrices c -> "mark_prices";
                case UnsubscribeIndexPrices c -> "index_prices";
                case UnsubscribeFundingRates c -> "funding_rates";
            };
            released.add(name);
            if (!(command instanceof UnsubscribeBars)) {
                assertThat(command.clientId()).isEqualTo(remainingClientId);
                assertThat(command.params()).isEqualTo(remainingParams);
            }
        }
        assertThat(released).containsExactlyInAnyOrder("bars", "funding_rates", "index_prices",
                "instrument", "instruments", "mark_prices", "quotes", "trades");

        var bars = commands.stream().filter(UnsubscribeBars.class::isInstance)
                .map(UnsubscribeBars.class::cast).findFirst().orElseThrow();
        assertThat(bars.singleBarType()).isEqualTo(barType);
        assertThat(bars.clientId()).isEqualTo(barClientId);
        assertThat(bars.venue()).isEqualTo(instrumentId.venue());
        assertThat(bars.tsInit()).isEqualTo(releaseNs);
        assertThat(bars.correlationId()).isNull();
        assertThat(bars.params()).isEqualTo(barParams);
    }

    @Test
    void releaseSubscriptionsEmitsCommandsInTopicOrder() {
        TestDataActor actor = fixture.actor();
        List<InstrumentId> instrumentIds = List.of("AUD/USD.SIM", "CAD/USD.SIM", "CHF/USD.SIM",
                "EUR/USD.SIM", "GBP/USD.SIM", "JPY/USD.SIM", "NZD/USD.SIM", "SGD/USD.SIM")
                .stream().map(InstrumentId::parse).toList();
        for (InstrumentId id : instrumentIds.reversed()) {
            actor.subscribeQuotes(id, null, null);
        }
        fixture.commands.clear();

        actor.releaseSubscriptions();

        List<InstrumentId> released = fixture.commands.stream()
                .map(c -> ((UnsubscribeQuotes) c).singleInstrumentId()).toList();
        List<InstrumentId> expected = instrumentIds.stream()
                .sorted((a, b) -> fixture.quotesTopic(a).compareTo(fixture.quotesTopic(b)))
                .toList();
        assertThat(released).isEqualTo(expected);
    }

    @Test
    void duplicateSubscriptionKeepsFirstIdentity() {
        TestDataActor actor = fixture.actor();
        var firstClientId = new ClientId("FIRST-QUOTE-CLIENT");
        var secondClientId = new ClientId("SECOND-QUOTE-CLIENT");
        Params firstParams = params("route", 53);
        Params secondParams = params("route", 59);

        actor.subscribeQuotes(AUDUSD_SIM, firstClientId, firstParams);
        actor.subscribeQuotes(AUDUSD_SIM, secondClientId, secondParams);

        assertThat(fixture.commands).hasSize(1);
        fixture.commands.clear();
        actor.unsubscribeQuotes(AUDUSD_SIM, secondClientId, secondParams);

        assertThat(fixture.commands).singleElement().isInstanceOfSatisfying(
                UnsubscribeQuotes.class, command -> {
                    assertThat(command.instrumentIds()).containsExactly(AUDUSD_SIM);
                    assertThat(command.clientId()).isEqualTo(firstClientId);
                    assertThat(command.venue()).isEqualTo(AUDUSD_SIM.venue());
                    assertThat(command.params()).isEqualTo(firstParams);
                });
    }

    @Test
    void repeatedUnsubscribeDoesNotEmitFallbackCommand() {
        TestDataActor actor = fixture.actor();
        var clientId = new ClientId("QUOTE-CLIENT");
        actor.subscribeQuotes(AUDUSD_SIM, clientId, null);
        fixture.commands.clear();

        actor.unsubscribeQuotes(AUDUSD_SIM, clientId, null);
        actor.unsubscribeQuotes(AUDUSD_SIM, clientId, null);

        assertThat(fixture.commands).singleElement().isInstanceOfSatisfying(
                UnsubscribeQuotes.class, command -> {
                    assertThat(command.instrumentIds()).containsExactly(AUDUSD_SIM);
                    assertThat(command.clientId()).isEqualTo(clientId);
                });
    }

    @Test
    void resetReleasesSubscriptionBeforeRestart() {
        TestDataActor actor = fixture.actor();
        BarType barType = BarType.parse(AUDUSD_SIM + "-1-MINUTE-LAST-INTERNAL");

        actor.start();
        actor.subscribeBars(barType, null, null);
        assertThat(actor.barHandlerCount()).isEqualTo(1);
        fixture.commands.clear();

        actor.stop();
        actor.reset();

        assertThat(fixture.commands).singleElement().isInstanceOfSatisfying(UnsubscribeBars.class,
                command -> assertThat(command.barTypes()).containsExactly(barType));
        assertThat(actor.barHandlerCount()).isZero();
        fixture.commands.clear();

        actor.start();
        actor.subscribeBars(barType, null, null);

        assertThat(fixture.commands).singleElement().isInstanceOfSatisfying(SubscribeBars.class,
                command -> assertThat(command.barTypes()).containsExactly(barType));
        assertThat(actor.barHandlerCount()).isEqualTo(1);
    }

    /** Upstream's {@code FailingRetirementActor}. */
    private static final class FailingRetirementActor extends TestDataActor {
        @Override
        protected void onReset() {
            throw new IllegalStateException("reset failed");
        }

        @Override
        protected void onFault() {
            throw new IllegalStateException("fault failed");
        }

        @Override
        protected void onDispose() {
            throw new IllegalStateException("dispose failed");
        }
    }

    private int quoteSubscriptions() {
        return fixture.bus.patterns(QuoteTick.class).size();
    }

    @Test
    void failedResetRetainsSubscriptions() {
        FailingRetirementActor actor = fixture.register(new FailingRetirementActor());
        actor.subscribeQuotes(AUDUSD_SIM, null, null);

        assertThatThrownBy(actor::reset).hasMessage("reset failed");
        assertThat(quoteSubscriptions()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"fault, fault failed, 0", "dispose, dispose failed, 1"})
    void failedRetirementSubscriptionRelease(String retirement, String expectedError,
            int expectedSubscriptions) {
        FailingRetirementActor actor = fixture.register(new FailingRetirementActor());
        if (retirement.equals("fault")) {
            actor.start();
        }
        actor.subscribeQuotes(AUDUSD_SIM, null, null);
        assertThat(quoteSubscriptions()).isEqualTo(1);

        Runnable retire = retirement.equals("fault") ? actor::fault : actor::dispose;
        assertThatThrownBy(retire::run).hasMessage(expectedError);
        assertThat(quoteSubscriptions()).isEqualTo(expectedSubscriptions);
    }

    // -- Routes --------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0} mixedVenues={1} disposal={2}")
    @CsvSource({
        "Instrument, false, false", "Instrument, false, true", "Instrument, true, false",
        "Instrument, true, true", "MarkPrices, false, false", "MarkPrices, false, true",
        "MarkPrices, true, false", "MarkPrices, true, true", "IndexPrices, false, false",
        "IndexPrices, false, true", "IndexPrices, true, false", "IndexPrices, true, true",
        "FundingRates, false, false", "FundingRates, false, true", "FundingRates, true, false",
        "FundingRates, true, true"})
    void instrumentListsAcquireAndReleaseOriginalRoutes(String family, boolean mixedVenues,
            boolean disposal) {
        TestDataActor actor = fixture.actor();
        InstrumentId first = InstrumentId.parse("BTC/USD.SIM");
        InstrumentId second = InstrumentId.parse(mixedVenues ? "ETH/USD.OTHER" : "ETH/USD.SIM");
        List<InstrumentId> ids = List.of(second, first, second);
        var clientId = new ClientId("ORIGINAL");
        Params params = params("route", 59);
        var fallback = new ClientId("FALLBACK");

        switch (family) {
            case "Instrument" -> actor.subscribeInstrument(ids, clientId, params);
            case "MarkPrices" -> actor.subscribeMarkPrices(ids, clientId, params);
            case "IndexPrices" -> actor.subscribeIndexPrices(ids, clientId, params);
            case "FundingRates" -> actor.subscribeFundingRates(ids, clientId, params);
            default -> throw new AssertionError(family);
        }
        if (disposal) {
            actor.releaseSubscriptions();
        } else {
            Consumer<InstrumentId> unsubscribe = switch (family) {
                case "Instrument" -> id -> actor.unsubscribeInstrument(id, fallback, null);
                case "MarkPrices" -> id -> actor.unsubscribeMarkPrices(id, fallback, null);
                case "IndexPrices" -> id -> actor.unsubscribeIndexPrices(id, fallback, null);
                case "FundingRates" -> id -> actor.unsubscribeFundingRates(id, fallback, null);
                default -> throw new AssertionError(family);
            };
            List.of(first, second, first, second).forEach(unsubscribe);
        }

        List<DataCommand> commands = fixture.commands;
        assertThat(commands).hasSize(disposal ? 2 : 3);
        DataCommand command = commands.getFirst();
        assertThat(command).isInstanceOf(SubscribeCommand.class);
        assertThat(members(command)).containsExactly(second, first);
        assertThat(command.clientId()).isEqualTo(clientId);
        assertThat(command.params()).isEqualTo(params);
        assertThat(command.venue()).isEqualTo(mixedVenues ? null : first.venue());
        var commandIds = new HashSet<UUID4>();
        commandIds.add(commandId(command));

        List<List<InstrumentId>> expectedIds = disposal
                ? List.of(mixedVenues ? List.of(second, first) : List.of(first, second))
                : List.of(List.of(first), List.of(second));
        for (int i = 0; i < expectedIds.size(); i++) {
            DataCommand release = commands.get(i + 1);
            assertThat(release).isInstanceOf(UnsubscribeCommand.class);
            assertThat(members(release)).isEqualTo(expectedIds.get(i));
            assertThat(release.clientId()).isEqualTo(clientId);
            assertThat(release.venue()).isEqualTo(command.venue());
            assertThat(release.params()).isEqualTo(params);
            assertThat(commandIds.add(commandId(release))).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"full_type_release", "standard_alias_release", "disposal"})
    void barListsPreserveStandardOwnershipAndOriginalRoutes(String release) {
        TestDataActor actor = fixture.actor();
        BarType composite = BarType.parse("AUD/USD.SIM-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL");
        BarType standard = composite.standard();
        BarType other = BarType.parse("AUD/USD.SIM-1-MINUTE-BID-EXTERNAL");
        var clientId = new ClientId("BAR-CLIENT");
        Params params = params("route", 73);

        actor.subscribeBars(List.of(composite, standard, composite), clientId, params);
        actor.subscribeBars(List.of(standard, other), new ClientId("OTHER-CLIENT"), null);

        assertThat(fixture.commands).hasSize(2);
        var first = (SubscribeBars) fixture.commands.get(0);
        var second = (SubscribeBars) fixture.commands.get(1);
        assertThat(first.barTypes()).containsExactly(composite);
        assertThat(second.barTypes()).containsExactly(other);
        assertThat(first.commandId()).isNotEqualTo(second.commandId());
        assertThat(actor.barHandlerCount()).isEqualTo(2);
        fixture.commands.clear();

        if (release.equals("disposal")) {
            actor.releaseSubscriptions();
        } else {
            BarType barType = release.equals("standard_alias_release") ? standard : composite;
            actor.unsubscribeBars(barType, new ClientId("FALLBACK"), null);
            assertThat(actor.barHandlerCount()).isEqualTo(1);
            actor.unsubscribeBars(List.of(composite, standard, other), null, null);
            actor.unsubscribeBars(List.of(standard, other), null, null);
        }

        var expected = new ArrayList<>(List.of(List.of(composite), List.of(other)));
        assertThat(fixture.commands).hasSize(expected.size());
        for (DataCommand command : fixture.commands) {
            var bars = (UnsubscribeBars) command;
            int index = expected.indexOf(bars.barTypes());
            assertThat(index).as("each retained subscription releases once").isNotNegative();
            List<BarType> barTypes = expected.remove(index);
            SubscribeBars retained = barTypes.equals(List.of(other)) ? second : first;
            assertThat(bars).isEqualTo(retained.withBarTypes(barTypes)
                    .toUnsubscribe(bars.commandId(), bars.tsInit(), null));
        }
        assertThat(expected).isEmpty();
        assertThat(actor.barHandlerCount()).isZero();
    }

    @Test
    void actorBarListsRejectInvalidVenuesBeforeEffects() {
        TestDataActor actor = fixture.actor();
        BarType first = BarType.parse("AUD/USD.SIM-1-MINUTE-LAST-EXTERNAL");
        BarType second = BarType.parse("AUD/USD.OTHER-1-MINUTE-LAST-EXTERNAL");

        for (List<BarType> barTypes : List.of(List.<BarType>of(), List.of(first, second))) {
            assertThatThrownBy(() -> actor.subscribeBars(barTypes, null, null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> actor.unsubscribeBars(barTypes, null, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        assertThat(actor.barHandlerCount()).isZero();
        assertThat(fixture.commands).isEmpty();
        actor.subscribeBars(List.of(first, second), new ClientId("CROSS-VENUE"), null);

        assertThat(fixture.commands).singleElement().isInstanceOfSatisfying(SubscribeBars.class,
                command -> {
                    assertThat(command.barTypes()).containsExactly(first, second);
                    assertThat(command.venue()).isNull();
                });
        assertThat(actor.barHandlerCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0} external={1} invalidFirst={2}")
    @CsvSource({
        "Quotes, false, false", "Quotes, false, true", "Quotes, true, false",
        "Quotes, true, true", "Instrument, false, false", "Instrument, false, true",
        "Instrument, true, false", "Instrument, true, true"})
    void actorListsValidateRoutesBeforeRetainingMembers(String family, boolean external,
            boolean invalidFirst) {
        long now = 47;
        fixture.clock.setTime(now);
        var clientId = new ClientId("ROUTED");
        if (external) {
            fixture.cache.addExternalDataClient(clientId);
        }
        fixture.cache.reset();
        TestDataActor actor = fixture.actor();
        InstrumentId real = InstrumentId.parse("AUD/USD.SIM");
        InstrumentId synthetic = InstrumentId.parse("SYNTH.SYNTH");
        List<InstrumentId> ids = invalidFirst ? List.of(synthetic, real) : List.of(real, synthetic);
        Params params = params("route", 59);
        Consumer<List<InstrumentId>> subscribe = members -> {
            if (family.equals("Quotes")) {
                actor.subscribeQuotes(members, clientId, params);
            } else {
                actor.subscribeInstrument(members, clientId, params);
            }
        };

        if (external) {
            subscribe.accept(ids);
        } else {
            String expected = family.equals("Quotes")
                    ? "quote identifier lists cannot mix client, synthetic, and spread routes"
                    : "Cannot subscribe synthetic instruments for this data type";
            assertThatThrownBy(() -> subscribe.accept(ids))
                    .isInstanceOf(IllegalArgumentException.class)
                    .cause().hasMessage(expected);
            actor.releaseSubscriptions();
            assertThat(fixture.commands).isEmpty();
            subscribe.accept(List.of(real));
        }

        actor.releaseSubscriptions();
        List<DataCommand> commands = fixture.commands;
        assertThat(commands).hasSize(2);
        var acquired = (SubscribeCommand) commands.get(0);
        var released = (UnsubscribeCommand) commands.get(1);
        List<InstrumentId> expectedIds = external ? ids : List.of(real);
        Venue venue = external ? null : real.venue();
        if (family.equals("Quotes")) {
            assertThat(acquired).isEqualTo(new SubscribeQuotes(expectedIds, clientId, venue,
                    acquired.commandId(), now, null, params));
        } else {
            assertThat(acquired).isEqualTo(new SubscribeInstrument(expectedIds, clientId, venue,
                    acquired.commandId(), now, null, params));
        }
        List<InstrumentId> releasedIds = external ? List.of(real, synthetic) : List.of(real);
        if (family.equals("Quotes")) {
            assertThat(released).isEqualTo(new UnsubscribeQuotes(releasedIds, clientId, venue,
                    released.commandId(), now, null, params));
        } else {
            assertThat(released).isEqualTo(new UnsubscribeInstrument(releasedIds, clientId,
                    venue, released.commandId(), now, null, params));
        }
        assertThat(acquired.commandId()).isNotEqualTo(released.commandId());
        assertThat(fixture.cache.isExternalDataClient(clientId)).isEqualTo(external);
    }
}
