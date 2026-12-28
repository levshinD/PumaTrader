// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/request.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class RequestCommandsTest {

    private static final InstrumentId ESM4 = InstrumentId.parse("ESM4.GLBX");
    private static final InstrumentId NQM4 = InstrumentId.parse("NQM4.GLBX");
    private static final long SECOND = 1_000_000_000L;

    private final Families.Uuids uuids = new Families.Uuids(7);

    /** Builds an instrument request, with start 11 s, end 19 s and limit 3 where it has them. */
    @FunctionalInterface
    interface Factory {
        RequestCommand create(List<InstrumentId> ids, @Nullable ClientId clientId,
                UUID4 requestId, long tsInit, @Nullable Params params);
    }

    record Kind(String name, Factory factory, boolean hasLimit) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Kind> instrumentRequests() {
        return Stream.of(
                new Kind("instrument", (ids, c, r, t, p) -> new RequestInstrument(ids,
                        11 * SECOND, 19 * SECOND, c, r, t, p), false),
                new Kind("quotes", (ids, c, r, t, p) -> new RequestQuotes(ids, 11 * SECOND,
                        19 * SECOND, 3, c, r, t, p), true),
                new Kind("trades", (ids, c, r, t, p) -> new RequestTrades(ids, 11 * SECOND,
                        19 * SECOND, 3, c, r, t, p), true),
                new Kind("funding_rates", (ids, c, r, t, p) -> new RequestFundingRates(ids,
                        11 * SECOND, 19 * SECOND, 3, c, r, t, p), true));
    }

    private static List<InstrumentId> ids(RequestCommand request) {
        return switch (request) {
            case RequestInstrument r -> r.instrumentIds();
            case RequestQuotes r -> r.instrumentIds();
            case RequestTrades r -> r.instrumentIds();
            case RequestFundingRates r -> r.instrumentIds();
            default -> throw new AssertionError(request);
        };
    }

    private static InstrumentId single(RequestCommand request) {
        return switch (request) {
            case RequestInstrument r -> r.singleInstrumentId();
            case RequestQuotes r -> r.singleInstrumentId();
            case RequestTrades r -> r.singleInstrumentId();
            case RequestFundingRates r -> r.singleInstrumentId();
            default -> throw new AssertionError(request);
        };
    }

    /** {@code instrument_request_tests!}: instrument, quotes, trades and funding rates. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("instrumentRequests")
    void instrumentRequestIdentifierLists(Kind kind) {
        var client = new ClientId("HISTORY");
        var requestId = uuids.next();
        var params = Params.builder().put("source", "history").build();

        var request = kind.factory().create(List.of(NQM4, ESM4, NQM4), client, requestId, 29,
                params);
        var single = kind.factory().create(List.of(ESM4), client, requestId, 29, params);

        assertThat(ids(request)).containsExactly(NQM4, ESM4);
        assertThat(request.clientId()).isEqualTo(client);
        assertThat(request.requestId()).isEqualTo(requestId);
        assertThat(request.tsInit()).isEqualTo(29);
        assertThat(request.params()).isEqualTo(params);
        assertThat(request.venue()).isEqualTo(NQM4.venue());
        if (kind.hasLimit()) {
            assertThat(request).extracting("start", "end", "limit")
                    .containsExactly(11 * SECOND, 19 * SECOND, 3);
        } else {
            assertThat(request).extracting("start", "end")
                    .containsExactly(11 * SECOND, 19 * SECOND);
        }
        assertThatThrownBy(() -> single(request))
                .isInstanceOf(IdentifierCountException.class)
                .hasMessage("request requires one instrument ID on this adapter path, received 2");
        assertThat(single(single)).isEqualTo(ESM4);
        assertThatThrownBy(() -> kind.factory().create(List.of(), client, requestId, 29, params))
                .hasMessage("instrument IDs cannot be empty");
    }

    @Test
    void barsRequestIdentifierLists() {
        var first = BarType.parse("ESM4.GLBX-1-MINUTE-LAST-EXTERNAL");
        var second = BarType.parse("ESM4.GLBX-5-MINUTE-LAST-EXTERNAL");
        var client = new ClientId("HISTORY");
        var requestId = uuids.next();
        var params = Params.builder().put("source", "history").build();

        var request = new RequestBars(List.of(second, first, second), 11 * SECOND, 19 * SECOND,
                3, client, requestId, 29, params);

        assertThat(request.barTypes()).containsExactly(second, first);
        assertThat(request.start()).isEqualTo(11 * SECOND);
        assertThat(request.end()).isEqualTo(19 * SECOND);
        assertThat(request.limit()).isEqualTo(3);
        assertThat(request.clientId()).isEqualTo(client);
        assertThat(request.requestId()).isEqualTo(requestId);
        assertThat(request.tsInit()).isEqualTo(29);
        assertThat(request.params()).isEqualTo(params);
        assertThatThrownBy(request::singleBarType)
                .isInstanceOf(IdentifierCountException.class)
                .hasMessage("request requires one bar type on this adapter path, received 2");
        assertThat(new RequestBars(first, null, null, null, client, requestId, 29, null)
                .singleBarType()).isEqualTo(first);
        assertThatThrownBy(() -> new RequestBars(List.of(), null, null, null, client, requestId,
                29, params)).hasMessage("bar types cannot be empty");
    }

    @Test
    void requestLimitsMustBePositive() {
        assertThatThrownBy(() -> new RequestQuotes(ESM4, null, null, 0, null, uuids.next(), 1,
                null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `limit`, was 0: must be positive");
        assertThat(new RequestQuotes(ESM4, null, null, null, null, uuids.next(), 1, null).limit())
                .isNull();
    }

    // -- RequestJoin ------------------------------------------------------------------------

    private static final UUID4 LEG_1 = UUID4.parse("00000000-0000-4000-8000-000000000001");
    private static final UUID4 LEG_2 = UUID4.parse("00000000-0000-4000-8000-000000000002");
    private static final UUID4 JOIN = UUID4.parse("00000000-0000-4000-8000-000000000003");

    private static RequestJoin joinRequest() {
        return new RequestJoin(List.of(LEG_1, LEG_2), 1_700_000_000L * SECOND,
                1_700_003_600L * SECOND, JOIN, 7, Params.builder().put("venue", "SIM").build(),
                null);
    }

    @Test
    void newAssignsEveryField() {
        var request = joinRequest();

        assertThat(request.requestIds()).containsExactly(LEG_1, LEG_2);
        assertThat(request.requestId()).isEqualTo(JOIN);
        assertThat(request.start()).isEqualTo(1_700_000_000L * SECOND);
        assertThat(request.end()).isEqualTo(1_700_003_600L * SECOND);
        assertThat(request.tsInit()).isEqualTo(7);
        assertThat(request.params()).isNotNull();
        assertThat(request.params().getString("venue")).contains("SIM");
        assertThat(request.correlationId()).isNull();
        assertThat(request.clientId()).isNull();
        assertThat(request.venue()).isNull();
    }

    @Test
    void newRejectsEmptyRequestIds() {
        assertThatThrownBy(() -> new RequestJoin(List.of(), null, null, uuids.next(), 1, null,
                null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("request_ids must not be empty");
    }

    @Test
    void withDatesCorrelatesTheLegBackToTheParent() {
        var parent = joinRequest();
        long start = 1_700_010_000L * SECOND;
        long end = 1_700_013_600L * SECOND;

        var leg = parent.withDates(start, end, 11, uuids.next());

        assertThat(leg.correlationId()).isEqualTo(parent.requestId());
        assertThat(leg.requestId()).isNotEqualTo(parent.requestId());
        assertThat(leg.requestIds()).isEqualTo(parent.requestIds());
        assertThat(leg.params()).isEqualTo(parent.params());
        assertThat(leg.start()).isEqualTo(start);
        assertThat(leg.end()).isEqualTo(end);
        assertThat(leg.tsInit()).isEqualTo(11);
    }

    @Test
    void withDatesReplacesRatherThanMergesTheParentWindow() {
        var parent = joinRequest();

        var leg = parent.withDates(null, null, 13, uuids.next());

        assertThat(leg.start()).isNull();
        assertThat(leg.end()).isNull();
        assertThat(leg.correlationId()).isEqualTo(parent.requestId());
    }

    /** Upstream mints a random ID per call; here each call takes the next seeded ID. */
    @Test
    void withDatesAlwaysMintsAFreshRequestId() {
        var parent = joinRequest();

        var first = parent.withDates(null, null, 1, uuids.next());
        var second = parent.withDates(null, null, 1, uuids.next());

        assertThat(first.requestId()).isNotEqualTo(second.requestId());
        assertThat(first.correlationId()).isEqualTo(second.correlationId());
    }
}
