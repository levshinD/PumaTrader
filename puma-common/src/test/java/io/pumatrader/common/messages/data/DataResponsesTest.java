// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/response.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.Params;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.instruments.InstrumentStubs;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DataResponsesTest {

    private static final InstrumentId AUDUSD = InstrumentId.parse("AUD/USD.SIM");
    private static final ClientId HISTORY = new ClientId("HISTORY");

    private final Families.Uuids uuids = new Families.Uuids(11);

    private static QuoteTick quote(long tsEvent, long tsInit) {
        return new QuoteTick(AUDUSD, Price.parse("1.00002"), Price.parse("1.00001"),
                Quantity.parse("1"), Quantity.parse("1"), tsEvent, tsInit);
    }

    /** The {@code quote_rows} fixture: two quotes at {@code tsInit} 11 and 23. */
    private static List<QuoteTick> quoteRows() {
        return List.of(quote(7, 11), quote(17, 23));
    }

    private QuotesResponse quotes(List<QuoteTick> rows, @Nullable Long start, @Nullable Long end) {
        return new QuotesResponse(uuids.next(), HISTORY, AUDUSD, rows, start, end, 31, null);
    }

    @Test
    void quoteResponseSharesSuppliedBuffer() {
        var rows = new ArrayList<>(quoteRows());
        var requestId = uuids.next();
        var params = Params.builder().put("source", "history").build();

        var response = new QuotesResponse(requestId, HISTORY, AUDUSD, rows, 5L, 29L, 31, params);
        rows.clear();

        assertThat(response.correlationId()).isEqualTo(requestId);
        assertThat(response.clientId()).isEqualTo(HISTORY);
        assertThat(response.instrumentIds()).containsExactly(AUDUSD);
        assertThat(response.data()).isEqualTo(quoteRows());
        assertThat(response.start()).isEqualTo(5L);
        assertThat(response.end()).isEqualTo(29L);
        assertThat(response.tsInit()).isEqualTo(31);
        assertThat(response.params()).isEqualTo(params);
        assertThat(response.singleInstrumentId()).isEqualTo(AUDUSD);
    }

    /** Nothing trimmed: the response itself comes back. */
    @ParameterizedTest(name = "start={0}, end={1}")
    @CsvSource({",", "11, 23", "5, 29"})
    void sharedResponseTrimKeepsExistingAllocation(@Nullable Long start, @Nullable Long end) {
        var response = quotes(quoteRows(), start, end);

        var trimmed = response.trimToBounds();

        assertThat(trimmed).isSameAs(response);
        assertThat(((QuotesResponse) trimmed).data()).isEqualTo(quoteRows());
    }

    @Test
    void sharedResponseTrimPreservesOtherConsumers() {
        var rows = quoteRows();
        var response = quotes(rows, 23L, 23L);

        var trimmed = (QuotesResponse) response.trimToBounds();

        assertThat(rows).isEqualTo(quoteRows());
        assertThat(response.data()).isEqualTo(quoteRows());
        assertThat(trimmed.data()).containsExactly(rows.get(1));
        assertThat(trimmed).isEqualTo(new QuotesResponse(response.correlationId(), HISTORY,
                AUDUSD, List.of(rows.get(1)), 23L, 23L, 31, null));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', nullValues = "-", value = {
        "unbounded | 11 23    | -  | -  | 0 | 2",
        "inclusive | 11 23    | 11 | 23 | 0 | 2",
        "first     | 11 23    | -  | 11 | 0 | 1",
        "last      | 11 23    | 23 | -  | 1 | 2",
        "after     | 11 23    | 29 | -  | 2 | 2",
        "before    | 11 23    | -  | 5  | 0 | 0",
        "reversed  | 11 23    | 23 | 11 | 1 | 1",
        "unsorted  | 11 37 23 | 11 | 23 | 0 | 3",
        "empty     | -        | 11 | 23 | 0 | 0",
    })
    void responseTrimPreservesNarrowedBacking(String name, @Nullable String timestamps,
            @Nullable Long start, @Nullable Long end, int from, int to) {
        List<QuoteTick> visible = timestamps == null
                ? List.of()
                : Arrays.stream(timestamps.trim().split("\\s+"))
                        .map(ts -> quote(0, Long.parseLong(ts)))
                        .toList();

        var trimmed = (QuotesResponse) quotes(visible, start, end).trimToBounds();

        assertThat(trimmed.data()).isEqualTo(visible.subList(from, to));
    }

    // -- added: every response family ------------------------------------------------------------

    @Test
    void responsesReportTheirKindAndRecordCount() {
        var instrument = InstrumentStubs.cryptoOptionBtcDeribit();
        var bar = new Bar(BarType.parse("AUD/USD.SIM-1-MINUTE-LAST-EXTERNAL"),
                Price.parse("1.0"), Price.parse("1.0"), Price.parse("1.0"), Price.parse("1.0"),
                Quantity.parse("1"), 1, 1);
        var trade = new TradeTick(AUDUSD, Price.parse("1.0"), Quantity.parse("1"),
                AggressorSide.BUY, new TradeId("T-1"), 1, 1);
        var rate = new FundingRateUpdate(AUDUSD, Decimal.parse("0.0001"), null, null, 1, 1);

        List<DataResponse> responses = List.of(
                new InstrumentResponse(uuids.next(), HISTORY, instrument.id(), instrument, null,
                        null, 1, null),
                new InstrumentsResponse(uuids.next(), HISTORY, new Venue("DERIBIT"),
                        List.of(instrument, instrument), null, null, 1, null),
                quotes(quoteRows(), null, null),
                new TradesResponse(uuids.next(), HISTORY, AUDUSD, List.of(trade), null, null, 1,
                        null),
                new FundingRatesResponse(uuids.next(), HISTORY, AUDUSD, List.of(rate, rate),
                        null, null, 1, null),
                new BarsResponse(uuids.next(), HISTORY, bar.barType(), List.of(bar), null, null,
                        1, null));

        assertThat(responses).extracting(DataResponse::kind).containsExactly("Instrument",
                "Instruments", "Quotes", "Trades", "FundingRates", "Bars");
        assertThat(responses).extracting(DataResponse::recordCount).containsExactly(
                OptionalInt.empty(), OptionalInt.of(2), OptionalInt.of(2), OptionalInt.of(1),
                OptionalInt.of(2), OptionalInt.of(1));
        assertThat(responses).allSatisfy(r -> assertThat(r.trimToBounds()).isSameAs(r));
    }

    @Test
    void everyListResponseTrimsByTsInit() {
        var trade1 = new TradeTick(AUDUSD, Price.parse("1.0"), Quantity.parse("1"),
                AggressorSide.BUY, new TradeId("T-1"), 1, 10);
        var trade2 = new TradeTick(AUDUSD, Price.parse("1.0"), Quantity.parse("1"),
                AggressorSide.SELL, new TradeId("T-2"), 2, 20);
        var rate1 = new FundingRateUpdate(AUDUSD, Decimal.parse("0.0001"), null, null, 1, 10);
        var rate2 = new FundingRateUpdate(AUDUSD, Decimal.parse("0.0002"), null, null, 2, 20);
        var type = BarType.parse("AUD/USD.SIM-1-MINUTE-LAST-EXTERNAL");
        var bar1 = new Bar(type, Price.parse("1.0"), Price.parse("1.0"), Price.parse("1.0"),
                Price.parse("1.0"), Quantity.parse("1"), 1, 10);
        var bar2 = new Bar(type, Price.parse("2.0"), Price.parse("2.0"), Price.parse("2.0"),
                Price.parse("2.0"), Quantity.parse("1"), 2, 20);

        var trades = new TradesResponse(uuids.next(), HISTORY, AUDUSD, List.of(trade1, trade2),
                15L, null, 1, null).trimToBounds();
        var rates = new FundingRatesResponse(uuids.next(), HISTORY, AUDUSD,
                List.of(rate1, rate2), null, 15L, 1, null).trimToBounds();
        var bars = new BarsResponse(uuids.next(), HISTORY, type, List.of(bar1, bar2), 15L, 25L,
                1, null).trimToBounds();

        assertThat(((TradesResponse) trades).data()).containsExactly(trade2);
        assertThat(((FundingRatesResponse) rates).data()).containsExactly(rate1);
        assertThat(((BarsResponse) bars).data()).containsExactly(bar2);
    }
}
