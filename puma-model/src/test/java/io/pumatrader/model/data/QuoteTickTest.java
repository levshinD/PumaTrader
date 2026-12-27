// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/quote.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class QuoteTickTest {

    static QuoteTick quote() {
        return new QuoteTick(InstrumentId.parse("EURUSD.SIM"), Price.parse("1.0500"),
                Price.parse("1.0505"), Quantity.parse("100000"), Quantity.parse("75000"),
                1_000_000_000L, 2_000_000_000L);
    }

    /** Upstream's {@code quote_ethusdt_binance} stub. */
    static QuoteTick quoteEthusdtBinance() {
        return new QuoteTick(InstrumentId.parse("ETHUSDT-PERP.BINANCE"), Price.parse("10000.0000"),
                Price.parse("10001.0000"), Quantity.parse("1.00000000"),
                Quantity.parse("1.00000000"), 0, 1);
    }

    private static QuoteTick with(String field, Object value) {
        QuoteTick q = quote();
        return new QuoteTick(
                field.equals("instrument") ? (InstrumentId) value : q.instrumentId(),
                field.equals("bidPrice") ? (Price) value : q.bidPrice(),
                field.equals("askPrice") ? (Price) value : q.askPrice(),
                field.equals("bidSize") ? (Quantity) value : q.bidSize(),
                field.equals("askSize") ? (Quantity) value : q.askSize(),
                field.equals("tsEvent") ? (Long) value : q.tsEvent(),
                field.equals("tsInit") ? (Long) value : q.tsInit());
    }

    @Test
    void quoteTickNew() {
        QuoteTick quote = quote();

        assertThat(quote.instrumentId()).isEqualTo(InstrumentId.parse("EURUSD.SIM"));
        assertThat(quote.bidPrice()).isEqualTo(Price.parse("1.0500"));
        assertThat(quote.askPrice()).isEqualTo(Price.parse("1.0505"));
        assertThat(quote.bidSize()).isEqualTo(Quantity.parse("100000"));
        assertThat(quote.askSize()).isEqualTo(Quantity.parse("75000"));
        assertThat(quote.tsEvent()).isEqualTo(1_000_000_000L);
        assertThat(quote.tsInit()).isEqualTo(2_000_000_000L);
    }

    static Stream<Arguments> sameBidAskCases() {
        return Stream.of(
                Arguments.of("identical", quote(), true, true),
                Arguments.of("bid_price", with("bidPrice", Price.parse("1.0501")), false, false),
                Arguments.of("ask_price", with("askPrice", Price.parse("1.0506")), false, false),
                Arguments.of("bid_size", with("bidSize", Quantity.parse("100001")), false, false),
                Arguments.of("ask_size", with("askSize", Quantity.parse("75001")), false, false),
                Arguments.of("instrument", with("instrument", InstrumentId.parse("GBPUSD.SIM")),
                        true, false),
                Arguments.of("event_time", with("tsEvent", 3_000_000_000L), true, false),
                Arguments.of("init_time", with("tsInit", 4_000_000_000L), true, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("sameBidAskCases")
    void hasSameBidAsk(String name, QuoteTick other, boolean equalBidAsk, boolean equalQuote) {
        QuoteTick quote = quote();

        assertThat(quote.hasSameBidAsk(other)).isEqualTo(equalBidAsk);
        assertThat(other.hasSameBidAsk(quote)).isEqualTo(equalBidAsk);
        assertThat(quote.equals(other)).isEqualTo(equalQuote);
    }

    @Test
    void newCheckedValid() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("GBPUSD.SIM"), Price.parse("1.2500"),
                Price.parse("1.2505"), Quantity.parse("50000"), Quantity.parse("60000"),
                500_000_000L, 1_500_000_000L);

        assertThat(quote.instrumentId()).isEqualTo(InstrumentId.parse("GBPUSD.SIM"));
        assertThat(quote.bidPrice()).isEqualTo(Price.parse("1.2500"));
        assertThat(quote.askPrice()).isEqualTo(Price.parse("1.2505"));
    }

    @Test
    void pricePrecisionMismatchThrows() {
        assertThatThrownBy(() -> new QuoteTick(InstrumentId.parse("ETH-USDT-SWAP.OKX"),
                Price.parse("10000.0000"), Price.parse("10000.00100"), Quantity.parse("1.000000"),
                Quantity.parse("1.000000"), 0, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'bid_price.precision' u8 of 4 was not equal to"
                        + " 'ask_price.precision' u8 of 5");
    }

    @Test
    void sizePrecisionMismatchThrows() {
        assertThatThrownBy(() -> new QuoteTick(InstrumentId.parse("ETH-USDT-SWAP.OKX"),
                Price.parse("10000.0000"), Price.parse("10000.0010"), Quantity.parse("10.000000"),
                Quantity.parse("10.0000000"), 0, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'bid_size.precision' u8 of 6 was not equal to"
                        + " 'ask_size.precision' u8 of 7");
    }

    @ParameterizedTest
    @CsvSource({"BID, 10000.0000", "ASK, 10001.0000", "MID, 10000.5000"})
    void extractPrice(PriceType type, String expected) {
        QuoteTick quote = quoteEthusdtBinance();

        assertThat(quote.extractPrice(type)).isEqualTo(Price.parse(expected));
        assertThat(quote.extractPriceAsDouble(type)).isEqualTo(Price.parse(expected).asDouble());
    }

    @ParameterizedTest
    @CsvSource({"BID", "ASK", "MID"})
    void extractSize(PriceType type) {
        assertThat(quoteEthusdtBinance().extractSize(type)).isEqualTo(Quantity.parse("1.00000000"));
    }

    @Test
    void extractPriceInvalidType() {
        QuoteTick quote = quote();

        assertThatThrownBy(() -> quote.extractPrice(PriceType.LAST))
                .hasMessage("Cannot extract price from quote with price type LAST");
        assertThatThrownBy(() -> quote.extractPriceAsDouble(PriceType.LAST))
                .hasMessage("Cannot extract price from quote with price type LAST");
    }

    @Test
    void extractSizeInvalidType() {
        assertThatThrownBy(() -> quote().extractSize(PriceType.LAST))
                .hasMessage("Cannot extract size from quote with price type LAST");
    }

    @Test
    void hasTsInit() {
        Data data = quote();

        assertThat(data.tsInit()).isEqualTo(2_000_000_000L);
    }

    @Test
    void display() {
        assertThat(quote()).hasToString("EURUSD.SIM,1.0500,1.0505,100000,75000,1000000000");
    }

    @Test
    void zeroPrices() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("TEST.SIM"), Price.parse("0.0000"),
                Price.parse("0.0000"), Quantity.parse("1000.0000"), Quantity.parse("1000.0000"), 0,
                0);

        assertThat(quote.bidPrice().isZero()).isTrue();
        assertThat(quote.askPrice().isZero()).isTrue();
    }

    /**
     * Upstream uses {@code u64::MAX}; timestamps here are non-negative signed longs
     * ({@link io.pumatrader.core.UnixNanos}), so the largest is {@code Long.MAX_VALUE}.
     */
    @Test
    void maxValues() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("TEST.SIM"), Price.parse("999999.9999"),
                Price.parse("999999.9999"), Quantity.parse("999999999.9999"),
                Quantity.parse("999999999.9999"), Long.MAX_VALUE, Long.MAX_VALUE);

        assertThat(quote.tsEvent()).isEqualTo(Long.MAX_VALUE);
        assertThat(quote.toString()).endsWith(",9223372036854775807");
    }

    @Test
    void extractMidPricePrecision() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("TEST.SIM"), Price.parse("1.00"),
                Price.parse("1.02"), Quantity.parse("100.00"), Quantity.parse("100.00"),
                1_000_000_000L, 2_000_000_000L);

        assertThat(quote.extractPrice(PriceType.MID)).isEqualTo(Price.parse("1.010"));
        assertThat(quote.extractPrice(PriceType.MID).precision()).isEqualTo((byte) 3);
        assertThat(quote.extractSize(PriceType.MID)).isEqualTo(Quantity.parse("100.000"));
        assertThat(quote.extractSize(PriceType.MID).precision()).isEqualTo((byte) 3);
    }

    /** Rust's {@code i64::midpoint(-3, -2)} is -2: it rounds towards zero. */
    @Test
    void extractMidPriceUsesRawMidpointForOddNegativeValues() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("TEST.SIM"), Price.fromRaw(-3, 9),
                Price.fromRaw(-2, 9), Quantity.parse("1"), Quantity.parse("1"), 0, 0);

        Price mid = quote.extractPrice(PriceType.MID);

        assertThat(mid.raw()).isEqualTo(-2);
        assertThat(mid.precision()).isEqualTo((byte) 9);
    }

    /** Rust's {@code u64::midpoint(1, 2)} is 1. */
    @Test
    void extractMidSizeUsesRawMidpointForOddValues() {
        QuoteTick quote = new QuoteTick(InstrumentId.parse("TEST.SIM"), Price.parse("1"),
                Price.parse("1"), Quantity.fromRaw(1, 9), Quantity.fromRaw(2, 9), 0, 0);

        Quantity mid = quote.extractSize(PriceType.MID);

        assertThat(mid.raw()).isEqualTo(1);
        assertThat(mid.precision()).isEqualTo((byte) 9);
    }

    /** Rust's signed and unsigned {@code midpoint}, checked against values from Rust 1.83. */
    @ParameterizedTest
    @CsvSource({"-3, -2, -2", "2, 3, 2", "-3, 2, 0", "-1, 0, 0", "7, 7, 7",
        "9223372036854775807, 9223372036854775807, 9223372036854775807",
        "-9223372036854775808, -9223372036854775808, -9223372036854775808",
        "-9223372036854775808, 9223372036854775807, 0"})
    void midpointMatchesRust(long a, long b, long expected) {
        assertThat(QuoteTick.midpoint(a, b)).isEqualTo(expected);
        assertThat(QuoteTick.midpoint(b, a)).isEqualTo(expected);
    }

    @Test
    void toStringOfStub() {
        assertThat(quoteEthusdtBinance())
                .hasToString("ETHUSDT-PERP.BINANCE,10000.0000,10001.0000,1.00000000,1.00000000,0");
    }
}
