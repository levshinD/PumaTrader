// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.instruments.CryptoFuture;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Replays the fill sequences of {@code oracle/position_sequences.py} and compares the position
 * after every fill with what NautilusTrader produced. The script's docstring describes the
 * columns and why money is compared as it is: the oracle wheel runs in high precision (16
 * decimals), the model in standard precision (9).
 */
class PositionSequenceOracleTest {

    private static final String RESOURCE = "/oracle/position-sequences.tsv";
    private static final int FIRST_STATE_COLUMN = 5;
    private static final int REALIZED_RETURN = 19;
    private static final List<Integer> VALUATION_COLUMNS = List.of(21, 22, 23);
    private static final long EXPIRY_27MAR26 = 1_774_598_400_000_000_000L;

    /** The Deribit instruments the script defines, by name. */
    static final Map<String, Instrument> INSTRUMENTS = instruments();

    private static Map<String, Instrument> instruments() {
        Map<String, Instrument> instruments = new LinkedHashMap<>();
        instruments.put("BTC-PERPETUAL", CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("BTC-PERPETUAL.DERIBIT"))
                .rawSymbol(new Symbol("BTC-PERPETUAL"))
                .baseCurrency(Currency.BTC).quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC).isInverse(true)
                .pricePrecision(1).sizePrecision(0)
                .priceIncrement(Price.parse("0.5")).sizeIncrement(Quantity.parse("10"))
                .tsEvent(0).tsInit(0).build());
        instruments.put("ETH-PERPETUAL", CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("ETH-PERPETUAL.DERIBIT"))
                .rawSymbol(new Symbol("ETH-PERPETUAL"))
                .baseCurrency(Currency.ETH).quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.ETH).isInverse(true)
                .pricePrecision(2).sizePrecision(0)
                .priceIncrement(Price.parse("0.05")).sizeIncrement(Quantity.parse("1"))
                .tsEvent(0).tsInit(0).build());
        instruments.put("BTC_USDC-PERPETUAL", CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("BTC_USDC-PERPETUAL.DERIBIT"))
                .rawSymbol(new Symbol("BTC_USDC-PERPETUAL"))
                .baseCurrency(Currency.BTC).quoteCurrency(Currency.USDC)
                .settlementCurrency(Currency.USDC).isInverse(false)
                .pricePrecision(1).sizePrecision(4)
                .priceIncrement(Price.parse("0.5")).sizeIncrement(Quantity.parse("0.0001"))
                .tsEvent(0).tsInit(0).build());
        instruments.put("BTC-27MAR26", CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("BTC-27MAR26.DERIBIT"))
                .rawSymbol(new Symbol("BTC-27MAR26"))
                .underlying(Currency.BTC).quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC).isInverse(true)
                .activationNs(0).expirationNs(EXPIRY_27MAR26)
                .pricePrecision(1).sizePrecision(0)
                .priceIncrement(Price.parse("2.5")).sizeIncrement(Quantity.parse("10"))
                .tsEvent(0).tsInit(0).build());
        return instruments;
    }

    static Stream<Arguments> cases() throws IOException {
        Map<String, List<String[]>> cases = new LinkedHashMap<>();
        try (InputStream in = Objects.requireNonNull(
                PositionSequenceOracleTest.class.getResourceAsStream(RESOURCE), RESOURCE);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.lines().filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t", -1))
                    .forEach(row -> cases.computeIfAbsent(row[0], k -> new ArrayList<>())
                            .add(row));
        }
        assertThat(cases).hasSizeGreaterThanOrEqualTo(15);
        return cases.entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void matchesOracle(String name, List<String[]> rows) {
        Instrument instrument = Objects.requireNonNull(INSTRUMENTS.get(rows.getFirst()[1]));
        Price mark = Price.parse(rows.getFirst()[2]);
        @Nullable MutablePosition position = null;
        for (String[] row : rows) {
            int step = Integer.parseInt(row[3]);
            OrderFilled fill = fill(instrument, step, row[4]);
            if (position == null) {
                position = new MutablePosition(instrument, fill);
            } else {
                position.apply(fill);
            }
            assertThat(state(position, mark))
                    .as("%s step %d (%s)", name, step, row[4])
                    .containsExactlyElementsOf(expected(row));
        }
    }

    private static OrderFilled fill(Instrument instrument, int step, String action) {
        String[] parts = action.split(":", -1);
        long ts = step * 1_000_000_000L;
        return PositionTestKit.spec(instrument)
                .clientOrderId("O-" + step).venueOrderId("V-" + step).tradeId("T-" + step)
                .accountId("DERIBIT-001")
                .side(parts[0].equals("buy") ? OrderSide.BUY : OrderSide.SELL)
                .lastQty(Quantity.parse(parts[1])).lastPx(Price.parse(parts[2]))
                .currency(instrument.quoteCurrency())
                .eventId(UUID4.parse(String.format("00000000-0000-4000-8000-%012d", step)))
                .ts(ts).tsInit(ts).positionId("P-1")
                .commission(parts.length == 5 ? Money.parseExact(parts[3] + " " + parts[4]) : null)
                .build();
    }

    /** The oracle's state columns, with the high-precision valuations rounded to 9 decimals. */
    private static List<String> expected(String[] row) {
        List<String> expected = new ArrayList<>(
                Arrays.asList(row).subList(FIRST_STATE_COLUMN, row.length));
        int returnIndex = REALIZED_RETURN - FIRST_STATE_COLUMN;
        expected.set(returnIndex, Double.toString(Double.parseDouble(expected.get(returnIndex))));
        for (int column : VALUATION_COLUMNS) {
            int index = column - FIRST_STATE_COLUMN;
            if (!expected.get(index).equals("-")) {
                expected.set(index, dec(Decimal.parse(expected.get(index))
                        .roundDp(FixedPoint.FIXED_PRECISION)));
            }
        }
        return expected;
    }

    private static List<String> state(Position p, Price mark) {
        boolean flat = p.isClosed();
        Money realized = p.realizedPnl();
        Decimal realizedTotal = (realized != null ? realized.asDecimal() : Decimal.ZERO)
                .add(p.realizedPnlRemainder());
        String commissions = p.commissions().stream()
                .map(c -> dec(c.asDecimal()) + " " + c.currency().code())
                .collect(Collectors.joining(";"));
        @Nullable Decimal avgPxClose = p.avgPxClose();
        @Nullable ClientOrderId closingOrderId = p.closingOrderId();
        @Nullable Long tsClosed = p.tsClosed();
        return List.of(
                p.side().name(), p.entry().name(), dec(p.signedQty()),
                dec(p.quantity().asDecimal()), dec(p.peakQty().asDecimal()),
                dec(p.buyQty().asDecimal()), dec(p.sellQty().asDecimal()),
                dec(p.avgPxOpen()), avgPxClose == null ? "-" : dec(avgPxClose),
                dec(p.costOpen()), dec(p.costClose()), dec(p.qtyClosed()),
                dec(p.inverseEntryNotionalClosed()), dec(realizedTotal),
                Double.toString(p.realizedReturn()), commissions.isEmpty() ? "-" : commissions,
                flat ? "-" : dec(p.unrealizedPnl(mark).asDecimal()),
                flat ? "-" : dec(p.totalPnl(mark).asDecimal()),
                flat ? "-" : dec(p.notionalValue(mark).asDecimal()),
                p.openingOrderId().value(), closingOrderId == null ? "-" : closingOrderId.value(),
                Long.toString(p.tsOpened()), tsClosed == null ? "-" : tsClosed.toString(),
                Long.toString(p.durationNs()), Integer.toString(p.eventCount()));
    }

    /** A decimal string with no trailing zeros, as the script writes it. */
    private static String dec(Decimal value) {
        return value.signum() == 0 ? "0" : value.normalize().toString();
    }
}
