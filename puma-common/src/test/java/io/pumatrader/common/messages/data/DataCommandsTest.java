// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.messages.data.Families.Family;
import io.pumatrader.core.ParamValue;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class DataCommandsTest {

    private static final InstrumentId ESM4 = InstrumentId.parse("ESM4.GLBX");
    private static final InstrumentId NQM4 = InstrumentId.parse("NQM4.GLBX");
    private static final InstrumentId YMM4 = InstrumentId.parse("YMM4.GLBX");
    private static final List<String> ROUTE_FIELDS =
            List.of("client_id", "venue", "params", "command_id", "ts_init", "correlation_id");

    private final Families.Uuids uuids = new Families.Uuids(42);

    static Stream<Arguments> familiesAndDirections() {
        return Families.all().flatMap(f -> Stream.of(Arguments.of(f, true),
                Arguments.of(f, false)));
    }

    static Stream<Arguments> familiesAndRouteFields() {
        return Families.all().flatMap(f -> ROUTE_FIELDS.stream().map(x -> Arguments.of(f, x)));
    }

    // -- identifier_message_tests! (6 families) -------------------------------------------------

    /** {@code <family>_dispatch_preserves_original_intent}. */
    @ParameterizedTest(name = "{0}, subscribe={1}")
    @MethodSource("familiesAndDirections")
    void dispatchPreservesOriginalIntent(Family family, boolean subscribe) {
        var commandId = uuids.next();
        var correlationId = uuids.next();
        var params = Params.of("price_precision", ParamValue.of(3));
        var client = new ClientId("QUOTE-CLIENT");
        var subscription = family.subscribe().create(List.of(ESM4, NQM4), client, ESM4.venue(),
                commandId, 37, correlationId, params);

        Object command = subscribe
                ? subscription
                : subscription.toUnsubscribe(commandId, 37, correlationId);
        Object before = subscribe
                ? family.subscribe().create(List.of(ESM4, NQM4), client, ESM4.venue(), commandId,
                        37, correlationId, params)
                : family.unsubscribe().create(List.of(ESM4, NQM4), client, ESM4.venue(),
                        commandId, 37, correlationId, params);
        Object expected = subscribe
                ? family.subscribe().create(List.of(NQM4), client, ESM4.venue(), commandId, 37,
                        correlationId, params)
                : family.unsubscribe().create(List.of(NQM4), client, ESM4.venue(), commandId,
                        37, correlationId, params);
        Object dispatch = Families.project(command, NQM4);

        assertThat(command).isEqualTo(before);
        assertThat(dispatch).isEqualTo(expected);
        assertThatThrownBy(() -> ((InstrumentListCommand<?>) command).singleInstrumentId())
                .isInstanceOf(IdentifierCountException.class)
                .hasMessage("subscription requires one instrument ID on this adapter path, "
                        + "received 2");
        assertThat(((InstrumentListCommand<?>) dispatch).singleInstrumentId()).isEqualTo(NQM4);
    }

    /** {@code <family>_release_grouping_preserves_inputs_and_retained_routes}. */
    @ParameterizedTest(name = "{0}, {1}")
    @MethodSource("familiesAndRouteFields")
    void releaseGroupingPreservesInputsAndRetainedRoutes(Family family, String field) {
        var params = Params.of("route", ParamValue.of(59));
        var commandId = uuids.next();
        var correlationId = uuids.next();
        var first = family.unsubscribe().create(List.of(ESM4), new ClientId("FIRST"),
                ESM4.venue(), commandId, 41, correlationId, params);
        var other = otherRoute(family, field, List.of(YMM4), commandId, correlationId, params);
        var commands = List.of(first, other,
                (UnsubscribeCommand) Families.project(first, NQM4));
        var copy = List.copyOf(commands);

        var grouped = UnsubscribeCommand.group(commands);

        assertThat(commands).isEqualTo(copy);
        assertThat(grouped).containsExactly(
                (UnsubscribeCommand) Families.project(first, List.of(ESM4, NQM4)), other);
    }

    private UnsubscribeCommand otherRoute(Family family, String field, List<InstrumentId> ids,
            UUID4 commandId, UUID4 correlationId, Params params) {
        ClientId client = new ClientId("FIRST");
        Venue venue = ESM4.venue();
        long tsInit = 41;
        switch (field) {
            case "client_id" -> client = new ClientId("SECOND");
            case "venue" -> venue = new Venue("XCBO");
            case "params" -> params = Params.of("route", ParamValue.of(97));
            case "command_id" -> commandId = uuids.next();
            case "ts_init" -> tsInit = 43;
            case "correlation_id" -> correlationId = uuids.next();
            default -> throw new AssertionError(field);
        }
        return family.unsubscribe().create(ids, client, venue, commandId, tsInit, correlationId,
                params);
    }

    /**
     * {@code <family>_message_deserialization_normalizes_lists_and_rejects_empty}: the lists are
     * normalized when the command is built, not when it is deserialized.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("io.pumatrader.common.messages.data.Families#all")
    void messageConstructionNormalizesListsAndRejectsEmpty(Family family) {
        var commandId = uuids.next();
        var correlationId = uuids.next();
        var subscribe = family.subscribe().create(List.of(NQM4, ESM4, NQM4), null, ESM4.venue(),
                commandId, 53, correlationId, null);
        var unsubscribe = family.unsubscribe().create(List.of(NQM4, ESM4, NQM4), null,
                ESM4.venue(), commandId, 53, correlationId, null);

        assertThat(Families.ids(subscribe)).containsExactly(NQM4, ESM4);
        assertThat(Families.ids(unsubscribe)).containsExactly(NQM4, ESM4);
        assertThat(subscribe).isEqualTo(family.subscribe().create(List.of(NQM4, ESM4), null,
                ESM4.venue(), commandId, 53, correlationId, null));
        assertThatThrownBy(() -> family.subscribe().create(List.of(), null, ESM4.venue(),
                commandId, 53, correlationId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("instrument IDs cannot be empty");
        assertThatThrownBy(() -> family.unsubscribe().create(List.of(), null, ESM4.venue(),
                commandId, 53, correlationId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("instrument IDs cannot be empty");
    }

    // -- bars ------------------------------------------------------------------------------------

    private static final BarType AUD_1M = BarType.parse("AUD/USD.SIM-1-MINUTE-LAST-EXTERNAL");
    private static final BarType AUD_5M = BarType.parse("AUD/USD.SIM-5-MINUTE-LAST-EXTERNAL");

    @ParameterizedTest(name = "subscribe={0}")
    @ValueSource(booleans = {true, false})
    void barListsSerializeNormalizeAndProjectMetadata(boolean subscribe) {
        var params = Params.of("route", ParamValue.of(59));
        var command = new SubscribeBars(List.of(AUD_5M, AUD_1M, AUD_5M), new ClientId("BARS"),
                new Venue("SIM"), uuids.next(), 37, uuids.next(), params);
        var release = (UnsubscribeBars) command.toUnsubscribe(uuids.next(), 41, uuids.next());
        BarTypeListCommand<?> before = subscribe ? command : release;

        BarTypeListCommand<?> projected = before.withBarTypes(AUD_1M);

        assertThat(projected.barTypes()).containsExactly(AUD_1M);
        assertThat(projected).isEqualTo(subscribe
                ? new SubscribeBars(AUD_1M, command.clientId(), command.venue(),
                        command.commandId(), 37, command.correlationId(), params)
                : new UnsubscribeBars(AUD_1M, release.clientId(), release.venue(),
                        release.commandId(), 41, release.correlationId(), params));
        assertThat(before.barTypes()).containsExactly(AUD_5M, AUD_1M);
        assertThatThrownBy(command::singleBarType)
                .isInstanceOf(IdentifierCountException.class)
                .hasMessage("subscription requires one bar type on this adapter path, received 2");
        assertThat(release.withBarTypes(AUD_1M).singleBarType()).isEqualTo(AUD_1M);
        assertThat(before.withBarTypes(List.of(AUD_5M, AUD_1M, AUD_5M))).isEqualTo(before);
        assertThatThrownBy(() -> before.withBarTypes(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("bar types cannot be empty");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"client_id", "venue", "params", "command_id", "ts_init",
            "correlation_id"})
    void barReleaseGroupingPreservesMetadataBoundaries(String field) {
        var params = Params.of("route", ParamValue.of(59));
        var command = new UnsubscribeBars(AUD_1M, new ClientId("FIRST"), new Venue("SIM"),
                uuids.next(), 41, uuids.next(), params);
        var same = command.withBarTypes(List.of(AUD_5M, AUD_1M));
        var o = command.withBarTypes(AUD_5M);
        var other = switch (field) {
            case "client_id" -> new UnsubscribeBars(o.barTypes(), new ClientId("SECOND"),
                    o.venue(), o.commandId(), o.tsInit(), o.correlationId(), o.params());
            case "venue" -> new UnsubscribeBars(o.barTypes(), o.clientId(), new Venue("OTHER"),
                    o.commandId(), o.tsInit(), o.correlationId(), o.params());
            case "params" -> new UnsubscribeBars(o.barTypes(), o.clientId(), o.venue(),
                    o.commandId(), o.tsInit(), o.correlationId(),
                    Params.of("route", ParamValue.of(97)));
            case "command_id" -> new UnsubscribeBars(o.barTypes(), o.clientId(), o.venue(),
                    uuids.next(), o.tsInit(), o.correlationId(), o.params());
            case "ts_init" -> new UnsubscribeBars(o.barTypes(), o.clientId(), o.venue(),
                    o.commandId(), 43, o.correlationId(), o.params());
            case "correlation_id" -> new UnsubscribeBars(o.barTypes(), o.clientId(), o.venue(),
                    o.commandId(), o.tsInit(), uuids.next(), o.params());
            default -> throw new AssertionError(field);
        };

        var grouped = UnsubscribeCommand.group(List.of(command, same, other));

        assertThat(grouped).containsExactly(command.withBarTypes(List.of(AUD_1M, AUD_5M)), other);
    }

    // -- requests and envelopes ------------------------------------------------------------------

    /**
     * {@code test_bar_request_uses_first_venue}. Upstream also clears the list and expects no
     * venue; a Java request cannot hold an empty list.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "AUD/USD.SIM-1-MINUTE-LAST-EXTERNAL, SIM",
        "ESM4.GLBX-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL, GLBX",
    })
    void barRequestUsesFirstVenue(String barType, String venue) {
        var request = new RequestBars(List.of(BarType.parse(barType),
                BarType.parse("AAPL.XNAS-1-MINUTE-LAST-EXTERNAL")), null, null, null, null,
                uuids.next(), 0, null);

        assertThat(((RequestCommand) request).venue()).isEqualTo(new Venue(venue));
        assertThatThrownBy(() -> new RequestBars(List.of(), null, null, null, null,
                uuids.next(), 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("bar types cannot be empty");
    }

    @Test
    void failureEnvelopesCompleteTheRequest() {
        var response = new QuotesResponse(uuids.next(), new ClientId("SOURCE"),
                InstrumentId.parse("AUD/USD.SIM"), List.of(), 3L, 17L, 29, null);
        var source = uuids.next();
        var intermediate = DataResponseEnvelope.of(response, false, source);

        var failure = intermediate.withFailure("Missing dataset");

        assertThat(intermediate.completed()).isFalse();
        assertThat(intermediate.correlationId()).isEqualTo(response.correlationId());
        assertThat(failure).isEqualTo(new DataResponseEnvelope(response.correlationId(),
                response, true, source, "Missing dataset"));
    }

    /**
     * {@code deserialized_failure_envelopes_complete_the_request}: an envelope built incomplete
     * with a failure reason is complete, and a payload-free incomplete one is refused.
     */
    @Test
    void failureReasonsCompleteEnvelopesWhenBuilt() {
        var expected = DataResponseEnvelope.terminal(uuids.next(), "Missing dataset");

        var actual = new DataResponseEnvelope(expected.correlationId(), null, false, null,
                "Missing dataset");

        assertThat(actual).isEqualTo(expected);
        assertThat(actual.completed()).isTrue();
        assertThat(actual.response()).isNull();
        assertThatThrownBy(() -> new DataResponseEnvelope(uuids.next(), null, false, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a payload-free response must complete its request");
    }

    @Test
    void envelopeWithCorrelationIdKeepsThePayloadCorrelation() {
        var response = new QuotesResponse(uuids.next(), new ClientId("SOURCE"), ESM4, List.of(),
                null, null, 29, null);
        var root = uuids.next();

        var envelope = DataResponseEnvelope.of(response, true, null).withCorrelationId(root);

        assertThat(envelope.correlationId()).isEqualTo(root);
        assertThat(envelope.response()).isNotNull();
        assertThat(envelope.response().correlationId()).isEqualTo(response.correlationId());
    }

    // -- added: routes and the subscribe-to-unsubscribe map --------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("io.pumatrader.common.messages.data.Families#all")
    void listCommandsRefuseAMissingClientAndVenue(Family family) {
        assertThatThrownBy(() -> family.subscribe().create(List.of(ESM4), null, null,
                uuids.next(), 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Both `client_id` and `venue` were None");
        assertThatThrownBy(() -> family.unsubscribe().create(List.of(ESM4), null, null,
                uuids.next(), 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Both `client_id` and `venue` were None");
        var byClient = family.subscribe().create(List.of(ESM4), new ClientId("C"), null,
                uuids.next(), 1, null, null);
        assertThat(byClient.venue()).isNull();
    }

    @Test
    void barCommandsAndInstrumentRequestsRefuseAMissingClientAndVenue() {
        assertThatThrownBy(() -> new SubscribeBars(AUD_1M, null, null, uuids.next(), 1, null,
                null)).hasMessage("Both `client_id` and `venue` were None");
        assertThatThrownBy(() -> new UnsubscribeBars(AUD_1M, null, null, uuids.next(), 1, null,
                null)).hasMessage("Both `client_id` and `venue` were None");
        assertThatThrownBy(() -> new RequestInstruments(null, null, null, null, uuids.next(), 1,
                null)).hasMessage("Both `client_id` and `venue` were None");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("io.pumatrader.common.messages.data.Families#all")
    void toUnsubscribeKeepsMembersRouteAndParams(Family family) {
        var params = Params.of("route", ParamValue.of(1));
        var subscription = family.subscribe().create(List.of(ESM4, NQM4), new ClientId("C"),
                ESM4.venue(), uuids.next(), 5, uuids.next(), params);
        var commandId = uuids.next();
        var correlationId = uuids.next();

        var release = subscription.toUnsubscribe(commandId, 9, correlationId);

        assertThat(release).isEqualTo(family.unsubscribe().create(List.of(ESM4, NQM4),
                new ClientId("C"), ESM4.venue(), commandId, 9, correlationId, params));
    }

    @Test
    void toUnsubscribeMapsInstrumentsAndBars() {
        var commandId = uuids.next();
        var instruments = new SubscribeInstruments(null, new Venue("DERIBIT"), uuids.next(), 5,
                null, null);
        var bars = new SubscribeBars(List.of(AUD_1M, AUD_5M), null, new Venue("SIM"),
                uuids.next(), 5, null, null);

        assertThat(instruments.toUnsubscribe(commandId, 9, null))
                .isEqualTo(new UnsubscribeInstruments(null, new Venue("DERIBIT"), commandId, 9,
                        null, null));
        assertThat(bars.toUnsubscribe(commandId, 9, null))
                .isEqualTo(new UnsubscribeBars(List.of(AUD_1M, AUD_5M), null, new Venue("SIM"),
                        commandId, 9, null, null));
    }

    @Test
    void groupNeverMergesVenueWideReleases() {
        var commandId = uuids.next();
        var release = new UnsubscribeInstruments(null, new Venue("DERIBIT"), commandId, 9, null,
                null);
        var quotes = new UnsubscribeQuotes(ESM4, null, ESM4.venue(), commandId, 9, null, null);

        var grouped = UnsubscribeCommand.group(List.of(release, quotes, release,
                quotes.withInstrumentIds(NQM4)));

        assertThat(grouped).containsExactly(release,
                quotes.withInstrumentIds(List.of(ESM4, NQM4)), release);
    }

    @Test
    void parentSubscriptionsAreMarkedByParams() {
        assertThat(DataCommand.isParentSubscription(null)).isFalse();
        assertThat(DataCommand.isParentSubscription(Params.empty())).isFalse();
        assertThat(DataCommand.isParentSubscription(Params.of("is_parent", ParamValue.of(true))))
                .isTrue();
        assertThat(DataCommand.isParentSubscription(Params.of("is_parent", ParamValue.of(1))))
                .isFalse();
    }
}
