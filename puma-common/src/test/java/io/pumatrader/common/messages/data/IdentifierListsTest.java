// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/identifiers.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UUID4;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class IdentifierListsTest {

    private static List<InstrumentId> ids(String csv) {
        return Arrays.stream(csv.split(";")).map(String::strip).map(InstrumentId::parse).toList();
    }

    @Test
    void convertsSingleInputs() {
        var id = InstrumentId.parse("BTC/USD.SIM");
        var command = new SubscribeQuotes(id, null, id.venue(), UUID4.parse(
                "00000000-0000-4000-8000-000000000001"), 0, null, null);

        assertThat(IdentifierLists.instrumentIds(List.of(id))).containsExactly(id);
        assertThat(command.instrumentIds()).containsExactly(id);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "singleton | BTC/USD.SIM | BTC/USD.SIM",
        "repeated_single_id | ETH/USD.SIM; ETH/USD.SIM; ETH/USD.SIM | ETH/USD.SIM",
        "distinct_ids | SOL/USD.SIM; BTC/USD.SIM; ETH/USD.SIM"
                + " | SOL/USD.SIM; BTC/USD.SIM; ETH/USD.SIM",
        "interleaved_duplicates_two_ids | ETH/USD.SIM; BTC/USD.SIM; ETH/USD.SIM"
                + " | ETH/USD.SIM; BTC/USD.SIM",
        "interleaved_duplicates_three_ids | SOL/USD.SIM; ETH/USD.SIM; SOL/USD.SIM; BTC/USD.SIM;"
                + " ETH/USD.SIM; BTC/USD.SIM; SOL/USD.SIM | SOL/USD.SIM; ETH/USD.SIM; BTC/USD.SIM",
        "same_symbol_different_venues | BTC/USD.OTHER; BTC/USD.SIM; BTC/USD.OTHER"
                + " | BTC/USD.OTHER; BTC/USD.SIM",
    })
    void convertsCollectionInputsInFirstOccurrenceOrder(String name, String input,
            String expected) {
        var mutable = new ArrayList<>(ids(input));

        var normalized = IdentifierLists.instrumentIds(mutable);
        mutable.clear();

        assertThat(normalized).isEqualTo(ids(expected));
    }

    @Test
    void rejectsEmptyCollectionInputs() {
        assertThatThrownBy(() -> IdentifierLists.instrumentIds(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("instrument IDs cannot be empty");
        assertThatThrownBy(() -> IdentifierLists.instrumentIds(new ArrayList<>()))
                .hasMessage("instrument IDs cannot be empty");
    }

    @Test
    void normalizesFullBarTypesInFirstOccurrenceOrder() {
        var first = BarType.parse("BTC/USD.SIM-1-MINUTE-LAST-EXTERNAL");
        var second = BarType.parse("BTC/USD.SIM-5-MINUTE-LAST-EXTERNAL");
        var composite = BarType.parse("BTC/USD.SIM-5-MINUTE-LAST-INTERNAL@1-MINUTE-EXTERNAL");

        assertThat(IdentifierLists.barTypes(List.of(first))).containsExactly(first);
        assertThat(IdentifierLists.barTypes(List.of(second, first, composite, first, second)))
                .containsExactly(second, first, composite);
    }

    @Test
    void rejectsEmptyBarTypeInputs() {
        assertThatThrownBy(() -> IdentifierLists.barTypes(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("bar types cannot be empty");
    }

    // -- added: the routing checks the actor runs before subscribing (6c) ----------------------

    @Test
    void routableInstrumentListsAreUniqueAndOnOneVenueWithoutAClient() {
        var es = InstrumentId.parse("ESM4.GLBX");
        var nq = InstrumentId.parse("NQM4.GLBX");
        var btc = InstrumentId.parse("BTC-PERPETUAL.DERIBIT");

        IdentifierLists.ensureRoutableInstrumentIds(List.of(es, nq), false);
        IdentifierLists.ensureRoutableInstrumentIds(List.of(es, btc), true);
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableInstrumentIds(List.of(), true))
                .hasMessage("instrument IDs cannot be empty");
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableInstrumentIds(List.of(es, es),
                true)).hasMessage("instrument IDs must be unique");
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableInstrumentIds(List.of(es, btc),
                false)).hasMessage("multiple instrument venues require an explicit client ID");
    }

    @Test
    void routableBarListsAreUniqueAndOnOneVenueWithoutAClient() {
        var es = BarType.parse("ESM4.GLBX-1-MINUTE-LAST-EXTERNAL");
        var btc = BarType.parse("BTC-PERPETUAL.DERIBIT-1-MINUTE-LAST-EXTERNAL");

        IdentifierLists.ensureRoutableBarTypes(List.of(es), false);
        IdentifierLists.ensureRoutableBarTypes(List.of(es, btc), true);
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableBarTypes(List.of(), true))
                .hasMessage("bar types cannot be empty");
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableBarTypes(List.of(es, es), true))
                .hasMessage("bar types must be unique");
        assertThatThrownBy(() -> IdentifierLists.ensureRoutableBarTypes(List.of(es, btc), false))
                .hasMessage("multiple bar type venues require an explicit client ID");
    }
}
