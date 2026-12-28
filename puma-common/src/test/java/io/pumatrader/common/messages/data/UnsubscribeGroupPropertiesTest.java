// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.ParamValue;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;
import org.jspecify.annotations.Nullable;

/**
 * {@link UnsubscribeCommand#group} over random releases drawn from one to four routes per run,
 * so that many share one. Each group keeps its members once and in input order, groups appear
 * in the order of their first command, commands whose metadata differs are never merged,
 * venue-wide releases pass through, and grouping twice changes nothing.
 */
class UnsubscribeGroupPropertiesTest {

    private static final List<InstrumentId> INSTRUMENTS = List.of(
            InstrumentId.parse("BTC-PERPETUAL.DERIBIT"),
            InstrumentId.parse("ETH-PERPETUAL.DERIBIT"),
            InstrumentId.parse("BTC-27JUN25.DERIBIT"),
            InstrumentId.parse("ESM4.GLBX"));
    private static final List<BarType> BAR_TYPES = List.of(
            BarType.parse("BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL"),
            BarType.parse("BTC-PERPETUAL.DERIBIT-5-MINUTE-LAST-EXTERNAL"),
            BarType.parse("ETH-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL"));
    private static final List<UUID4> IDS = List.of(
            UUID4.parse("00000000-0000-4000-8000-000000000001"),
            UUID4.parse("00000000-0000-4000-8000-000000000002"));

    enum Kind { QUOTES, TRADES, BARS, INSTRUMENTS }

    /** The metadata that decides merging. */
    record Route(Kind kind, @Nullable ClientId clientId, Venue venue, UUID4 commandId,
            long tsInit, @Nullable UUID4 correlationId, @Nullable Params params) {}

    record Spec(Route route, List<Integer> members) {}

    @Provide
    Arbitrary<List<Spec>> releases() {
        Arbitrary<Route> route = Combinators.combine(
                Arbitraries.frequencyOf(
                        Tuple.of(4, Arbitraries.just(Kind.QUOTES)),
                        Tuple.of(2, Arbitraries.just(Kind.TRADES)),
                        Tuple.of(3, Arbitraries.just(Kind.BARS)),
                        Tuple.of(1, Arbitraries.just(Kind.INSTRUMENTS))),
                Arbitraries.of(true, false),
                Arbitraries.of("DERIBIT", "GLBX"),
                Arbitraries.of(IDS),
                Arbitraries.of(1L, 2L),
                Arbitraries.integers().between(0, 2),
                Arbitraries.integers().between(0, 2))
                .as((kind, client, venue, id, ts, corr, params) -> new Route(kind,
                        client ? new ClientId("CLIENT") : null, new Venue(venue), id, ts,
                        corr == 0 ? null : IDS.get(corr - 1),
                        params == 0 ? null : Params.of("route", ParamValue.of(params))));
        Arbitrary<List<Integer>> members = Arbitraries.integers().between(0, 3).list()
                .ofMinSize(1).ofMaxSize(3);
        // A few routes per run, so that releases often share one.
        return route.list().ofMinSize(1).ofMaxSize(4).flatMap(routes ->
                Combinators.combine(Arbitraries.of(routes), members).as(Spec::new).list()
                        .ofMinSize(1).ofMaxSize(20));
    }

    private static UnsubscribeCommand build(Spec spec) {
        Route r = spec.route();
        List<InstrumentId> ids = spec.members().stream().map(INSTRUMENTS::get).toList();
        return switch (r.kind()) {
            case QUOTES -> new UnsubscribeQuotes(ids, r.clientId(), r.venue(), r.commandId(),
                    r.tsInit(), r.correlationId(), r.params());
            case TRADES -> new UnsubscribeTrades(ids, r.clientId(), r.venue(), r.commandId(),
                    r.tsInit(), r.correlationId(), r.params());
            case BARS -> new UnsubscribeBars(spec.members().stream()
                    .map(i -> BAR_TYPES.get(i % BAR_TYPES.size())).toList(), r.clientId(),
                    r.venue(), r.commandId(), r.tsInit(), r.correlationId(), r.params());
            case INSTRUMENTS -> new UnsubscribeInstruments(r.clientId(), r.venue(),
                    r.commandId(), r.tsInit(), r.correlationId(), r.params());
        };
    }

    private static Route routeOf(UnsubscribeCommand c) {
        Kind kind = switch (c) {
            case UnsubscribeQuotes q -> Kind.QUOTES;
            case UnsubscribeTrades t -> Kind.TRADES;
            case UnsubscribeBars b -> Kind.BARS;
            case UnsubscribeInstruments i -> Kind.INSTRUMENTS;
            default -> throw new AssertionError(c);
        };
        return new Route(kind, c.clientId(), Objects.requireNonNull(c.venue()),
                c.commandId(), c.tsInit(), c.correlationId(), c.params());
    }

    private static List<Object> members(UnsubscribeCommand c) {
        return switch (c) {
            case InstrumentListCommand<?> l -> List.copyOf(l.instrumentIds());
            case BarTypeListCommand<?> l -> List.copyOf(l.barTypes());
            default -> List.of();
        };
    }

    @Property(tries = 1000)
    void groupMergesExactlyTheReleasesOfOneRoute(@ForAll("releases") List<Spec> specs) {
        List<UnsubscribeCommand> commands = specs.stream()
                .map(UnsubscribeGroupPropertiesTest::build).toList();

        List<UnsubscribeCommand> grouped = UnsubscribeCommand.group(commands);

        // The expected groups: list routes in order of first appearance, members in input order
        // and deduplicated; venue-wide releases in place, one each.
        var expected = new ArrayList<Object>();
        var byRoute = new LinkedHashMap<Route, LinkedHashSet<Object>>();
        for (UnsubscribeCommand c : commands) {
            Route route = routeOf(c);
            if (route.kind() == Kind.INSTRUMENTS) {
                expected.add(route);
                continue;
            }
            var set = byRoute.get(route);
            if (set == null) {
                set = new LinkedHashSet<>();
                byRoute.put(route, set);
                expected.add(route);
            }
            set.addAll(members(c));
        }
        assertThat(grouped.stream().map(UnsubscribeGroupPropertiesTest::routeOf).toList())
                .isEqualTo(expected);
        for (UnsubscribeCommand c : grouped) {
            Route route = routeOf(c);
            if (route.kind() != Kind.INSTRUMENTS) {
                assertThat(members(c)).as("%s", route)
                        .containsExactlyElementsOf(byRoute.get(route));
            }
        }
        assertThat(UnsubscribeCommand.group(grouped)).isEqualTo(grouped);

        Statistics.label("merged").collect(grouped.size() < commands.size());
        Statistics.label("routes").collect(Math.min(byRoute.size(), 4));
    }
}
