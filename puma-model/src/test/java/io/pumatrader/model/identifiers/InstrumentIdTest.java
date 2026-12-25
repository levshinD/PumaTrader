// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/instrument_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InstrumentIdTest {

    @Test
    void parse() {
        InstrumentId id = InstrumentId.parse("ETHUSDT.BINANCE");
        assertThat(id.symbol()).hasToString("ETHUSDT");
        assertThat(id.venue()).hasToString("BINANCE");
        assertThat(InstrumentId.parse("ETH/USDT.BINANCE")).hasToString("ETH/USDT.BINANCE");
    }

    @ParameterizedTest
    @CsvSource({"BTC-PERPETUAL.DERIBIT, BTC-PERPETUAL", "BTC-27DEC24-100000-C.DERIBIT, BTC-27DEC24-100000-C",
        "ETH-27DEC24.DERIBIT, ETH-27DEC24", "ES.FUT.XCME, ES.FUT", "1.211334112-31570229.BETFAIR,"
        + " 1.211334112-31570229"})
    void splitsOnTheLastDot(String value, String symbol) {
        InstrumentId id = InstrumentId.parse(value);
        assertThat(id.symbol()).isEqualTo(new Symbol(symbol));
        assertThat(id).hasToString(value);
    }

    @Test
    void synthetic() {
        assertThat(new InstrumentId(new Symbol("BTC-ETH-INDEX"), Venue.synthetic()).isSynthetic())
                .isTrue();
        assertThat(new InstrumentId(new Symbol("ETHUSDT"), new Venue("BINANCE")).isSynthetic())
                .isFalse();
    }

    @Test
    void missingSeparator() {
        assertThatThrownBy(() -> InstrumentId.parse("ETHUSDT-BINANCE")).hasMessage(
                "invalid `InstrumentId` value 'ETHUSDT-BINANCE': missing '.' separator between"
                        + " symbol and venue components");
    }

    @Test
    void invalidSymbol() {
        assertThatThrownBy(() -> InstrumentId.parse(".BINANCE")).hasMessage(
                "invalid `InstrumentId` value '.BINANCE': invalid symbol: invalid string for"
                        + " 'value', was empty");
    }

    @Test
    void invalidVenue() {
        assertThatThrownBy(() -> InstrumentId.parse("ETHUSDT.BINANCÉ")).hasMessage(
                "invalid `InstrumentId` value 'ETHUSDT.BINANCÉ': invalid venue: invalid string for"
                        + " 'value' contained a non-ASCII char, was 'BINANCÉ'");
        assertThatThrownBy(() -> InstrumentId.parse("ETHUSDT.")).hasMessageContaining("invalid venue");
    }

    @Test
    void utf8Symbol() {
        InstrumentId id = InstrumentId.parse("TËST-PÉRP.BINANCE");
        assertThat(id.symbol()).hasToString("TËST-PÉRP");
        assertThat(id.venue()).hasToString("BINANCE");
        assertThat(id).hasToString("TËST-PÉRP.BINANCE");
    }

    @Test
    void ordersBySymbolThenVenue() {
        List<InstrumentId> ids = new ArrayList<>(List.of(InstrumentId.parse("ETH-PERPETUAL.DERIBIT"),
                InstrumentId.parse("BTC-PERPETUAL.DERIBIT"), InstrumentId.parse("BTC-PERPETUAL.AAA")));
        ids.sort(null);
        assertThat(ids).extracting(InstrumentId::toString).containsExactly(
                "BTC-PERPETUAL.AAA", "BTC-PERPETUAL.DERIBIT", "ETH-PERPETUAL.DERIBIT");
    }

    @Provide
    Arbitrary<String> symbols() {
        return Arbitraries.strings().withChars("ABCXYZ019-._/").ofMinLength(1).ofMaxLength(20)
                .filter(s -> !s.isBlank());
    }

    @Provide
    Arbitrary<String> venues() {
        return Arbitraries.strings().withChars("ABCDXYZ019-_").ofMinLength(1).ofMaxLength(10);
    }

    @Property
    void parseFormatRoundTrip(@ForAll("symbols") String symbol, @ForAll("venues") String venue) {
        InstrumentId id = new InstrumentId(new Symbol(symbol), new Venue(venue));
        InstrumentId parsed = InstrumentId.parse(id.toString());
        assertThat(parsed).isEqualTo(id);
        assertThat(parsed.symbol().value()).isEqualTo(symbol);
    }
}
