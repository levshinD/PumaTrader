// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.common.messages.data.DataCommand;
import io.pumatrader.common.messages.data.InstrumentListCommand;
import io.pumatrader.common.messages.data.SubscribeCommand;
import io.pumatrader.common.messages.data.SubscribeQuotes;
import io.pumatrader.common.messages.data.SubscribeTrades;
import io.pumatrader.common.messages.data.UnsubscribeCommand;
import io.pumatrader.common.messages.data.UnsubscribeQuotes;
import io.pumatrader.common.messages.data.UnsubscribeTrades;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.statistics.Statistics;
import org.jspecify.annotations.Nullable;

/**
 * Random subscribe and unsubscribe calls for quotes and trades, over a few instruments, clients
 * and params, checked against a model that holds each held topic's retained identity.
 *
 * <p>After every call the bus subscriptions equal the held topics, a subscribe sends one command
 * holding only the members it newly acquired, and an unsubscribe sends, per acquisition, one
 * release with that acquisition's identity. A final {@code releaseSubscriptions} leaves the bus
 * empty and releases each held member exactly once.
 */
class DataActorSubscriptionPropertiesTest {

    private static final List<InstrumentId> INSTRUMENTS = List.of(
            InstrumentId.parse("BTC-PERPETUAL.DERIBIT"),
            InstrumentId.parse("ETH-PERPETUAL.DERIBIT"),
            InstrumentId.parse("BTC-27JUN25.DERIBIT"),
            InstrumentId.parse("ETH-27JUN25.DERIBIT"));
    private static final List<@Nullable ClientId> CLIENTS =
            java.util.Arrays.asList(null, new ClientId("CLIENT-A"), new ClientId("CLIENT-B"));
    private static final List<@Nullable Params> PARAMS = java.util.Arrays.asList(null,
            ActorFixture.params("route", 1), ActorFixture.params("route", 2));

    enum Family { QUOTES, TRADES }

    record Call(boolean subscribe, Family family, List<InstrumentId> ids, int client,
            int params) {}

    /** What the actor retains for a held topic. */
    record Identity(@Nullable ClientId clientId, @Nullable Params params, UUID4 acquisition) {}

    record Key(Family family, InstrumentId id) {}

    /**
     * Subscribes take one or two members, so that topics are acquired by different commands;
     * unsubscribes take up to all four, so that one release often spans several acquisitions.
     */
    @Provide
    Arbitrary<List<Call>> calls() {
        Arbitrary<Call> call = Arbitraries.of(true, true, false).flatMap(subscribe ->
                Combinators.combine(
                        Arbitraries.of(Family.values()),
                        Arbitraries.of(INSTRUMENTS).list().ofMinSize(1)
                                .ofMaxSize(subscribe ? 2 : 4).uniqueElements(),
                        Arbitraries.integers().between(0, CLIENTS.size() - 1),
                        Arbitraries.integers().between(0, PARAMS.size() - 1))
                        .as((family, ids, client, params) ->
                                new Call(subscribe, family, ids, client, params)));
        return call.list().ofMinSize(4).ofMaxSize(16);
    }

    @Property(tries = 500)
    void subscriptionsMatchTheModel(@ForAll("calls") List<Call> calls) {
        var fixture = new ActorFixture();
        TestDataActor actor = fixture.actor();
        // Membership and lookup only; the model's order is never read.
        Map<Key, Identity> held = new HashMap<>();
        boolean sawDuplicate = false;
        boolean sawSplitRelease = false;

        for (Call call : calls) {
            ClientId client = CLIENTS.get(call.client());
            Params params = PARAMS.get(call.params());
            int before = fixture.commands.size();
            List<InstrumentId> ids = List.copyOf(new LinkedHashSet<>(call.ids()));
            if (call.subscribe()) {
                subscribe(actor, call.family(), call.ids(), client, params);
                List<DataCommand> sent = fixture.commands.subList(before, fixture.commands.size());
                List<InstrumentId> fresh = ids.stream()
                        .filter(id -> !held.containsKey(new Key(call.family(), id))).toList();
                sawDuplicate |= fresh.size() < ids.size();
                if (fresh.isEmpty()) {
                    assertThat(sent).isEmpty();
                } else {
                    assertThat(sent).hasSize(1);
                    DataCommand command = sent.getFirst();
                    assertThat(command).isInstanceOf(call.family() == Family.QUOTES
                            ? SubscribeQuotes.class : SubscribeTrades.class);
                    assertThat(members(command)).isEqualTo(fresh);
                    assertThat(command.clientId()).isEqualTo(client);
                    assertThat(command.params()).isEqualTo(params);
                    UUID4 acquisition = ((SubscribeCommand) command).commandId();
                    for (InstrumentId id : fresh) {
                        held.put(new Key(call.family(), id),
                                new Identity(client, params, acquisition));
                    }
                }
            } else {
                unsubscribe(actor, call.family(), call.ids(), client, params);
                List<DataCommand> sent = fixture.commands.subList(before, fixture.commands.size());
                var expected = new LinkedHashMap<UUID4, List<InstrumentId>>();
                var identities = new HashMap<UUID4, Identity>();
                for (InstrumentId id : ids) {
                    Identity identity = held.remove(new Key(call.family(), id));
                    if (identity != null) {
                        expected.computeIfAbsent(identity.acquisition(), k -> new ArrayList<>())
                                .add(id);
                        identities.put(identity.acquisition(), identity);
                    }
                }
                sawSplitRelease |= expected.size() > 1;
                assertReleases(sent, call.family(), expected, identities);
            }
            assertBusMatches(fixture, actor, held);
        }

        int before = fixture.commands.size();
        actor.releaseSubscriptions();
        List<DataCommand> released = fixture.commands.subList(before, fixture.commands.size());
        var releasedKeys = new ArrayList<Key>();
        for (DataCommand command : released) {
            assertThat(command).isInstanceOf(UnsubscribeCommand.class);
            Family family = command instanceof UnsubscribeQuotes ? Family.QUOTES : Family.TRADES;
            for (InstrumentId id : members(command)) {
                Key key = new Key(family, id);
                Identity identity = held.get(key);
                assertThat(identity).as("released %s was held", key).isNotNull();
                assertThat(command.clientId()).isEqualTo(identity.clientId());
                assertThat(command.params()).isEqualTo(identity.params());
                releasedKeys.add(key);
            }
        }
        assertThat(releasedKeys).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(held.keySet());
        assertBusMatches(fixture, actor, Map.of());

        Statistics.label("duplicate subscribe").collect(sawDuplicate);
        Statistics.label("release split by acquisition").collect(sawSplitRelease);
    }

    private static void subscribe(TestDataActor actor, Family family, List<InstrumentId> ids,
            @Nullable ClientId client, @Nullable Params params) {
        switch (family) {
            case QUOTES -> actor.subscribeQuotes(ids, client, params);
            case TRADES -> actor.subscribeTrades(ids, client, params);
        }
    }

    private static void unsubscribe(TestDataActor actor, Family family, List<InstrumentId> ids,
            @Nullable ClientId client, @Nullable Params params) {
        switch (family) {
            case QUOTES -> actor.unsubscribeQuotes(ids, client, params);
            case TRADES -> actor.unsubscribeTrades(ids, client, params);
        }
    }

    private static List<InstrumentId> members(DataCommand command) {
        return ((InstrumentListCommand<?>) command).instrumentIds();
    }

    private static void assertReleases(List<DataCommand> sent, Family family,
            SequencedMap<UUID4, List<InstrumentId>> expected, Map<UUID4, Identity> identities) {
        assertThat(sent).hasSize(expected.size());
        int i = 0;
        Set<UUID4> ids = new HashSet<>();
        for (Map.Entry<UUID4, List<InstrumentId>> group : expected.entrySet()) {
            DataCommand command = sent.get(i++);
            assertThat(command).isInstanceOf(family == Family.QUOTES
                    ? UnsubscribeQuotes.class : UnsubscribeTrades.class);
            Identity identity = identities.get(group.getKey());
            assertThat(members(command)).isEqualTo(group.getValue());
            assertThat(command.clientId()).isEqualTo(identity.clientId());
            assertThat(command.params()).isEqualTo(identity.params());
            UUID4 id = ((UnsubscribeCommand) command).commandId();
            assertThat(id).isNotEqualTo(group.getKey());
            assertThat(ids.add(id)).isTrue();
        }
    }

    private static void assertBusMatches(ActorFixture fixture, TestDataActor actor,
            Map<Key, Identity> held) {
        for (InstrumentId id : INSTRUMENTS) {
            assertThat(fixture.bus.exactSubscriberCount(QuoteTick.class,
                    fixture.bus.switchboard().quotesTopic(id)))
                    .isEqualTo(held.containsKey(new Key(Family.QUOTES, id)) ? 1 : 0);
            assertThat(fixture.bus.exactSubscriberCount(TradeTick.class,
                    fixture.bus.switchboard().tradesTopic(id)))
                    .isEqualTo(held.containsKey(new Key(Family.TRADES, id)) ? 1 : 0);
        }
        long quotes = held.keySet().stream().filter(k -> k.family() == Family.QUOTES).count();
        assertThat(actor.quoteHandlerCount()).isEqualTo(quotes);
        assertThat(actor.tradeHandlerCount()).isEqualTo(held.size() - quotes);
    }
}
