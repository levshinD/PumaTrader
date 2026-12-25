// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.instruments;

import static io.pumatrader.model.instruments.InstrumentStubs.dec;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Optional;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.Scale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.jspecify.annotations.Nullable;

/**
 * Upstream's shared instrument tests. Those written on spot currency pairs run on {@link
 * InstrumentStubs#linearBtcusdt} and {@link InstrumentStubs#linearEthusdt}. Not ported: the
 * {@code defi} (wei) and {@code high-precision} cases, tick schemes, and the cases that set an
 * increment no instrument can be built with ({@code ERROR_PRICE}, negative or zero increments,
 * raw values with digits past their precision); {@code PriceTest} and {@code QuantityTest} cover
 * those values' {@code minIncrementPrecision}.
 */
class InstrumentTest {

    private final CryptoPerpetual btcusdt = InstrumentStubs.linearBtcusdt();
    private final CryptoPerpetual ethusdt = InstrumentStubs.linearEthusdt();

    // ---------------------------------------------------------------------------------------------
    // Increment precision
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"0.5, 1", "0.50, 1", "0.500, 1", "0.01, 2", "0.010, 2", "0.25, 2", "1.0, 1",
        "1.00, 2", "100, 0", "0.001, 3"})
    void minPriceIncrementPrecision(String increment, int expected) {
        CryptoPerpetual instrument = btcusdt.toBuilder()
                .priceIncrement(Price.parse(increment))
                .pricePrecision(Price.parse(increment).precision())
                .minPrice(null)
                .maxPrice(null)
                .build();
        assertThat(instrument.minPriceIncrementPrecision()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"0.02500, 3", "1.0000, 4", "100, 0"})
    void minSizeIncrementPrecision(String increment, int expected) {
        CryptoPerpetual instrument = btcusdt.toBuilder()
                .sizeIncrement(Quantity.parse(increment))
                .sizePrecision(Quantity.parse(increment).precision())
                .build();
        assertThat(instrument.minSizeIncrementPrecision()).isEqualTo(expected);
    }

    // ---------------------------------------------------------------------------------------------
    // makeQty
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"1.5, 1.500000", "2.5, 2.500000", "1.2345678, 1.234568", "0.000123, 0.000123",
        "99999.999999, 99999.999999"})
    void makeQtyRounding(double input, String expected) {
        assertThat(btcusdt.makeQty(input)).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"1.2345678, 1.234567", "1.9999999, 1.999999", "0.00012345, 0.000123",
        "10.9999999, 10.999999"})
    void makeQtyRoundDown(double input, String expected) {
        assertThat(btcusdt.makeQty(input, true)).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"1.2345678, 1.23457", "2.3456781, 2.34568", "0.00001, 0.00001"})
    void makeQtyPrecision(double input, String expected) {
        assertThat(ethusdt.makeQty(input)).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"1.2345675, 1.234568", "1.2345665, 1.234566"})
    void makeQtyHalfEven(double input, String expected) {
        assertThat(btcusdt.makeQty(input)).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({"1.5, false, 1.5", "1.2345678, false, 1.234568", "1.2345678, true, 1.234567",
        "1.9999999, true, 1.999999", "0.000123, false, 0.000123"})
    void makeQtyFromDecimalMatchesDoublePath(String value, boolean roundDown, String expected) {
        Quantity fromDecimal = btcusdt.makeQty(dec(value), roundDown);
        Quantity fromDouble = btcusdt.makeQty(Double.parseDouble(value), roundDown);
        assertThat(fromDecimal).isEqualTo(fromDouble);
        assertThat(fromDecimal.asDecimal()).isEqualByComparingTo(dec(expected));
    }

    @Test
    void makeQtyFromDecimalRoundsToZero() {
        assertThatThrownBy(() -> btcusdt.makeQty(dec("0.0000001")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("value rounded to zero");
    }

    @Test
    void makeQtyRoundsToZero() {
        assertThatThrownBy(() -> btcusdt.makeQty(1e-12))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("value rounded to zero");
    }

    @ParameterizedTest
    @CsvSource({"1.2349999, false, 1.235000", "1.2349999, true, 1.234999"})
    void makeQtyBoundary(double input, boolean roundDown, String expected) {
        assertThat(btcusdt.makeQty(input, roundDown)).hasToString(expected);
    }

    @Test
    void makeQtyInvalidValue() {
        assertThatThrownBy(() -> btcusdt.makeQty(Double.NaN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid `value` for make_qty");
    }

    @ParameterizedTest
    @CsvSource({"0.999999, false", "0.999999, true", "1.0000001, false", "1.0000001, true",
        "1.2345, false", "1.2345, true", "2.3455, false", "2.3455, true",
        "0.000999999, false", "0.000999999, true"})
    void quantityRoundingGrid(double input, boolean roundDown) {
        assertThat(btcusdt.makeQty(input, roundDown).asDouble()).isFinite();
    }

    @Test
    void makeQtyWithTrailingZerosInIncrement() {
        CryptoPerpetual instrument = InstrumentStubs.testInstrument(
                Price.of(0.01, 2), Quantity.of(0.50, 2));
        assertThat(instrument.minSizeIncrementPrecision()).isEqualTo(1);
        assertThat(instrument.makeQty(1.234).asDouble()).isEqualTo(1.2);
        assertThat(instrument.makeQty(1.25).asDouble()).isEqualTo(1.2);
        Quantity quantity = instrument.makeQty(1.35);
        assertThat(quantity.asDouble()).isEqualTo(1.4);
        assertThat((int) quantity.precision()).isEqualTo(2);
        assertThat(instrument.makeQty(1.99, true).asDouble()).isEqualTo(1.9);
    }

    // ---------------------------------------------------------------------------------------------
    // makePrice
    // ---------------------------------------------------------------------------------------------

    @Test
    void makePriceNegativeRounding() {
        assertThat(ethusdt.makePrice(-123.456_789).asDouble()).isNegative();
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, 1e30})
    void makePriceInvalidValue(double value) {
        assertThatThrownBy(() -> btcusdt.makePrice(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid `value` for make_price");
    }

    @ParameterizedTest
    @CsvSource({"1.234999, 1.23", "1.235, 1.24", "1.235001, 1.24"})
    void makePriceRoundingParity(double input, double expected) {
        assertThat(btcusdt.makePrice(input).asDouble()).isCloseTo(expected,
                org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void makePriceHalfEvenParity() {
        int roundingPrecision = Math.min(
                btcusdt.pricePrecision(), btcusdt.minPriceIncrementPrecision());
        double step = Math.pow(10, -roundingPrecision);
        double baseValue = step * 42.0;
        double delta = step / 2000.0;
        Price below = btcusdt.makePrice(baseValue + 0.5 * step - delta);
        Price exact = btcusdt.makePrice(baseValue + 0.5 * step);
        Price above = btcusdt.makePrice(baseValue + 0.5 * step + delta);
        assertThat(below).isEqualTo(exact);
        assertThat(exact).isNotEqualTo(above);
    }

    @ParameterizedTest
    @CsvSource({"1.234999, 1.23", "1.235, 1.24", "1.235001, 1.24", "10000.0, 10000.0"})
    void makePriceFromDecimalMatchesDoublePath(String value, String expected) {
        Price fromDecimal = btcusdt.makePrice(dec(value));
        Price fromDouble = btcusdt.makePrice(Double.parseDouble(value));
        assertThat(fromDecimal).isEqualTo(fromDouble);
        assertThat(fromDecimal.asDecimal()).isEqualByComparingTo(dec(expected));
    }

    @Test
    void makePriceWithTrailingZerosInIncrement() {
        CryptoPerpetual instrument = InstrumentStubs.testInstrument(
                Price.of(0.50, 2), Quantity.parse("0.01"));
        assertThat(instrument.minPriceIncrementPrecision()).isEqualTo(1);
        assertThat(instrument.makePrice(1.234).asDouble()).isEqualTo(1.2);
        assertThat(instrument.makePrice(1.25).asDouble()).isEqualTo(1.2);
        Price price = instrument.makePrice(1.35);
        assertThat(price.asDouble()).isEqualTo(1.4);
        assertThat((int) price.precision()).isEqualTo(2);
    }

    @Property
    void makePriceAndQtyAreFinite(
            @ForAll @DoubleRange(min = 0.0001, max = 1e8) @Scale(8) double input) {
        assertThat(btcusdt.makePrice(input).asDouble()).isFinite();
        assertThat(btcusdt.makeQty(input).asDouble()).isFinite();
    }

    // ---------------------------------------------------------------------------------------------
    // normalizePrice, normalizeQty
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"10000, 10000.00", "10000.0000, 10000.00", "0, 0.00", "0.0000, 0.00"})
    void normalizePriceRewritesGridAlignedValues(String input, String expected) {
        Price price = Price.parse(input);
        Price normalized = btcusdt.normalizePrice(price);
        assertThat(normalized.raw()).isEqualTo(price.raw());
        assertThat((int) normalized.precision()).isEqualTo(btcusdt.pricePrecision());
        assertThat(normalized).isEqualTo(Price.parse(expected));
        assertThat(normalized).hasToString(expected);
    }

    @Test
    void normalizePriceRejectsSubPrecisionValue() {
        assertThatThrownBy(() -> btcusdt.normalizePrice(Price.parse("10000.001")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`price` requires rounding to instrument price precision 2, "
                        + "was 10000.001");
    }

    @ParameterizedTest
    @CsvSource({"9223372036854775807, PRICE_UNDEF", "-9223372036854775808, PRICE_ERROR"})
    void normalizePriceRejectsSentinelValues(long raw, String expected) {
        assertThatThrownBy(() -> btcusdt.normalizePrice(Price.fromRaw(raw, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Price` for 'price', was " + expected);
    }

    @Test
    void normalizePriceHandlesNegativeValues() {
        assertThat(btcusdt.normalizePrice(Price.parse("-10000")))
                .isEqualTo(Price.parse("-10000.00"));
        assertThatThrownBy(() -> btcusdt.normalizePrice(Price.parse("-10000.001")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void normalizePriceRejectsSubIncrementValue() {
        CryptoPerpetual instrument = InstrumentStubs.testInstrument(
                Price.parse("0.50"), Quantity.parse("0.01"));
        assertThat(instrument.normalizePrice(Price.parse("1.500"))).isEqualTo(Price.parse("1.50"));
        assertThatThrownBy(() -> instrument.normalizePrice(Price.parse("1.20")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`price` is not aligned to price increment 0.50, was 1.20");
    }

    @ParameterizedTest
    @CsvSource({"1, 1.000000", "1.0000000, 1.000000"})
    void normalizeQtyRewritesGridAlignedValues(String input, String expected) {
        Quantity quantity = Quantity.parse(input);
        Quantity normalized = btcusdt.normalizeQty(quantity);
        assertThat(normalized.raw()).isEqualTo(quantity.raw());
        assertThat((int) normalized.precision()).isEqualTo(btcusdt.sizePrecision());
        assertThat(normalized).hasToString(expected);
    }

    @Test
    void normalizeQtyRejectsSubPrecisionValue() {
        assertThatThrownBy(() -> btcusdt.normalizeQty(Quantity.parse("1.0000001")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`quantity` requires rounding to instrument size precision 6, "
                        + "was 1.0000001");
    }

    @Test
    void normalizeQtyRejectsUndefinedValue() {
        assertThatThrownBy(() -> btcusdt.normalizeQty(Quantity.UNDEF))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Quantity` for 'quantity', was QUANTITY_UNDEF");
    }

    @Test
    void normalizeQtyRejectsSubIncrementValue() {
        CryptoPerpetual instrument = InstrumentStubs.testInstrument(
                Price.parse("0.01"), Quantity.parse("0.50"));
        assertThat(instrument.normalizeQty(Quantity.parse("1.500")))
                .isEqualTo(Quantity.parse("1.50"));
        assertThatThrownBy(() -> instrument.normalizeQty(Quantity.parse("1.20")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("`quantity` is not aligned to size increment 0.50, was 1.20");
    }

    // ---------------------------------------------------------------------------------------------
    // Notional and base quantity
    // ---------------------------------------------------------------------------------------------

    @Test
    void notionalLinear() {
        Money notional = btcusdt.calculateNotionalValue(
                btcusdt.makeQty(2.0), btcusdt.makePrice(10_000.0));
        assertThat(notional).isEqualTo(Money.of(20_000.0, btcusdt.quoteCurrency()));
    }

    @Test
    void linearPerpetualIsNotQuanto() {
        assertThat(btcusdt.isQuanto()).isFalse();
        assertThat(btcusdt.costCurrency()).isEqualTo(Currency.USDT);
    }

    @Test
    void isQuantoFlag() {
        assertThat(InstrumentStubs.ethbtcQuanto().isQuanto()).isTrue();
    }

    @Test
    void notionalQuanto() {
        CryptoFuture quanto = InstrumentStubs.ethbtcQuanto();
        Money notional = quanto.calculateNotionalValue(quanto.makeQty(5.0), quanto.makePrice(0.036));
        assertThat(notional).isEqualTo(Money.of(0.18, quanto.settlementCurrency()));
        assertThat(quanto.costCurrency()).isEqualTo(Currency.USDT);
    }

    @ParameterizedTest
    @CsvSource({"USD, BUSD", "USD, FDUSD", "USD, pUSD", "USD, TUSD", "USD, USD", "USD, USDC",
        "USD, USDC.e", "USD, USDP", "USD, USDT", "BUSD, USD", "FDUSD, USD", "pUSD, USD",
        "TUSD, USD", "USDC, USD", "USDC.e, USD", "USDP, USD", "USDT, USD"})
    void usdEquivalentSettlementIsNotQuanto(String quoteCode, String settlementCode) {
        Currency quote = Currency.fromCode(quoteCode);
        CryptoFuture instrument = CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("ETHUSD-QUANTO-TEST.BINANCE"))
                .rawSymbol(new Symbol("ETHUSD-QUANTO-TEST"))
                .underlying(Currency.ETH)
                .quoteCurrency(quote)
                .settlementCurrency(Currency.fromCode(settlementCode))
                .isInverse(false)
                .activationNs(0)
                .expirationNs(0)
                .pricePrecision(2)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("1"))
                .tsEvent(0)
                .tsInit(0)
                .build();
        Money notional = instrument.calculateNotionalValue(
                instrument.makeQty(5.0), instrument.makePrice(1000.0));
        assertThat(instrument.isQuanto()).isFalse();
        assertThat(instrument.costCurrency()).isEqualTo(quote);
        assertThat(notional).isEqualTo(Money.of(5000.0, quote));
    }

    @Test
    void notionalInverseBase() {
        CryptoPerpetual perp = InstrumentStubs.btcusdInversePerp();
        Money notional = perp.calculateNotionalValue(
                perp.makeQty(100.0), perp.makePrice(50_000.0), false);
        Money expected = Money.of(
                100.0 * perp.multiplier().asDouble() * (1.0 / 50_000.0), Currency.BTC);
        assertThat(notional).isEqualTo(expected);
        assertThat(perp.costCurrency()).isEqualTo(Currency.BTC);
    }

    @Test
    void notionalInverseQuoteUseQuote() {
        CryptoPerpetual perp = InstrumentStubs.btcusdInversePerp();
        Money notional = perp.calculateNotionalValue(
                perp.makeQty(100.0), perp.makePrice(50_000.0), true);
        assertThat(notional).isEqualTo(Money.of(100.0, Currency.USD));
    }

    @Test
    void notionalInverseOptionValuesPremiumInBase() {
        CryptoOption option = InstrumentStubs.cryptoOptionBtcDeribit().toBuilder()
                .isInverse(true)
                .multiplier(Quantity.parse("0.01"))
                .build();
        Money notional = option.calculateNotionalValue(
                Quantity.parse("10.0"), Price.parse("0.020"));
        assertThat(notional).isEqualTo(Money.parse("0.002 BTC"));
    }

    @Test
    void notionalInverseZeroPrice() {
        CryptoPerpetual perp = InstrumentStubs.btcusdInversePerp();
        assertThatThrownBy(() -> perp.calculateNotionalValue(
                        perp.makeQty(100.0), Price.of(0.0, 1), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("price must be positive for inverse notional valuation");
    }

    @Test
    void notionalUnrepresentableMoney() {
        assertThatThrownBy(() -> btcusdt.calculateNotionalValue(
                        Quantity.parse("100000000"), Price.parse("100000000")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void notionalDecimalOverflow() {
        assertThatThrownBy(() -> InstrumentMath.notionalValue(Quantity.parse("9000000000"),
                        Price.parse("9000000000"), Quantity.parse("9000000000"),
                        InstrumentClass.SPOT, false, false, Currency.USD))
                .isInstanceOf(ArithmeticException.class)
                .hasMessage("notional calculation overflow");
    }

    @Test
    void baseQuantityLinear() {
        Quantity base = btcusdt.calculateBaseQuantity(
                btcusdt.makeQty(2.0), btcusdt.makePrice(10_000.0));
        assertThat(base).hasToString("0.000200");
    }

    @Test
    void baseQuantityZeroLastPrice() {
        assertThatThrownBy(() -> btcusdt.calculateBaseQuantity(
                        btcusdt.makeQty(2.0), Price.of(0.0, 2)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("`last_price` was zero");
    }

    @Test
    void baseQuantityOutOfRange() {
        String expected = catchMessage(() -> Quantity.fromDecimalDp(
                dec("100000000000000"), btcusdt.sizePrecision()));
        assertThatThrownBy(() -> btcusdt.calculateBaseQuantity(
                        Quantity.parse("1000000000"), Price.parse("0.00001")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expected);
    }

    /** Upstream's {@code base_qty_rounding} and {@code base_qty_rounding_high_dp}: 1000 at 0 to 15 dp. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15})
    void baseQtyRounding(int scale) {
        Decimal q = Decimal.of(1000L * (long) Math.pow(10, scale), scale);
        Quantity qty = Quantity.of(Double.parseDouble(q.toString()), 8);
        Price price = Price.of(2.0, 8);
        assertThat(btcusdt.calculateBaseQuantity(qty, price).asDouble())
                .isCloseTo(500.0, org.assertj.core.data.Offset.offset(1e-9));
    }

    // ---------------------------------------------------------------------------------------------
    // Tick navigation
    // ---------------------------------------------------------------------------------------------

    @Test
    void tickNavigation() {
        double start = 10_000.123_4;
        Price bid0 = btcusdt.nextBidPrice(start, 0).orElseThrow();
        Price bid1 = btcusdt.nextBidPrice(start, 1).orElseThrow();
        assertThat(bid1).isLessThan(bid0);
        List<Price> asks = btcusdt.nextAskPrices(start, 3);
        assertThat(asks).hasSize(3);
        assertThat(asks.get(0)).isGreaterThan(bid0);
        assertThat(bid0).hasToString("10000.12");
        assertThat(asks).extracting(Price::toString)
                .containsExactly("10000.13", "10000.14", "10000.15");
    }

    @ParameterizedTest
    @CsvSource({"BUY, 10000.000000000000000001, 0, 10000.00",
        "SELL, 10000.000000000000000001, 0, 10000.01",
        "BUY, 10000.00, 1, 9999.99",
        "SELL, 10000.00, 1, 10000.01"})
    void decimalTickNavigation(OrderSide side, String value, int offset, String expected) {
        assertThat(btcusdt.nextPrice(side, dec(value), offset))
                .contains(Price.parse(expected));
    }

    @Test
    void nextBidPricesSequence() {
        List<Price> bids = btcusdt.nextBidPrices(10_000.0, 5);
        assertThat(bids).hasSize(5);
        for (int i = 1; i < bids.size(); i++) {
            assertThat(bids.get(i)).isLessThan(bids.get(i - 1));
        }
    }

    @Test
    void nextAskPricesSequence() {
        List<Price> asks = btcusdt.nextAskPrices(10_000.0, 5);
        assertThat(asks).hasSize(5);
        for (int i = 1; i < asks.size(); i++) {
            assertThat(asks.get(i)).isGreaterThan(asks.get(i - 1));
        }
    }

    @Test
    void tickNavigationRejectsNegativeOffset() {
        assertThat(btcusdt.nextBidPrice(10_000.0, -1)).isEmpty();
        assertThat(btcusdt.nextAskPrice(10_000.0, -1)).isEmpty();
        assertThat(btcusdt.nextPrice(OrderSide.BUY, dec("10000"), -1)).isEmpty();
    }

    @Test
    void tickWalkStopsAtPriceLimits() {
        for (Instrument instrument : List.<Instrument>of(btcusdt, ethusdt,
                InstrumentStubs.ethbtcQuanto())) {
            Price max = instrument.maxPrice().orElseThrow();
            Price min = instrument.minPrice().orElseThrow();
            assertThat(instrument.nextAskPrice(max.asDouble(), 1)).as("%s", instrument).isEmpty();
            assertThat(instrument.nextBidPrice(min.asDouble(), 1)).as("%s", instrument).isEmpty();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // validateCommon
    // ---------------------------------------------------------------------------------------------

    private static void validate(Decimal marginInit, Decimal marginMaint,
            @Nullable Price priceIncrement, @Nullable Quantity maxQuantity,
            @Nullable Money maxNotional, @Nullable Money minNotional,
            @Nullable Price maxPrice, @Nullable Price minPrice) {
        Instrument.validateCommon(2, 2, Quantity.of(0.01, 2), Quantity.of(1.0, 0),
                marginInit, marginMaint, priceIncrement, null, maxQuantity, null,
                maxNotional, minNotional, maxPrice, minPrice);
    }

    @Test
    void validateNegativeMarginInit() {
        assertThatThrownBy(() -> validate(dec("-0.01"), dec("0.01"),
                        null, null, null, null, null, null))
                .hasMessage("invalid Decimal for 'margin_init' not positive, was -0.01");
    }

    @Test
    void validateNegativeMarginMaint() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("-0.01"),
                        null, null, null, null, null, null))
                .hasMessage("invalid Decimal for 'margin_maint' not positive, was -0.01");
    }

    @Test
    void validateNonPositiveMaxQty() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        null, Quantity.of(0.0, 0), null, null, null, null))
                .hasMessage("invalid `Quantity` for 'max_quantity' not positive, was 0");
    }

    @Test
    void validatePriceIncrementPrecisionMismatch() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        Price.of(0.001, 3), null, null, null, null, null))
                .hasMessage("'price_increment.precision' u8 of 3 was not equal to "
                        + "'price_precision' u8 of 2");
    }

    @Test
    void validateMinPriceExceedsMaxPrice() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        null, null, null, null, Price.of(5.0, 2), Price.of(10.0, 2)))
                .hasMessage("min_price exceeds max_price");
    }

    @Test
    void validateInstrumentCommonOk() {
        Instrument.validateCommon(2, 4, Quantity.of(0.0001, 4), Quantity.of(1.0, 0),
                dec("0.02"), dec("0.01"), Price.of(0.01, 2), null, null, null, null, null,
                null, null);
    }

    /** Upstream's {@code validate_multiple_errors} fails building the negative size increment. */
    @Test
    void validateMultipleErrors() {
        assertThatThrownBy(() -> Quantity.of(-0.01, 2)).hasMessageContaining("not in range");
    }

    @Test
    void validateNonPositiveMaxPrice() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        null, null, null, null, Price.of(0.0, 2), null))
                .hasMessage("invalid `Price` for 'max_price' not positive, was 0.00");
    }

    @Test
    void validateNonPositiveMaxNotional() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        null, null, Money.of(0.0, Currency.USDT), null, null, null))
                .hasMessage("invalid `Money` for 'max_notional' not positive, was 0.00000000 USDT");
    }

    @Test
    void validatePriceIncrementMinPricePrecisionMismatch() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        Price.of(0.01, 2), null, null, null, null, Price.of(1.0, 3)))
                .hasMessage("'min_price.precision' u8 of 3 was not equal to "
                        + "'price_precision' u8 of 2");
    }

    @Test
    void validatePriceIncrementMaxPricePrecisionMismatch() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"),
                        Price.of(0.01, 2), null, null, null, Price.of(1.0, 3), null))
                .hasMessage("'max_price.precision' u8 of 3 was not equal to "
                        + "'price_precision' u8 of 2");
    }

    @Test
    void validateNegativeMinNotional() {
        assertThatThrownBy(() -> validate(dec("0.01"), dec("0.01"), null, null,
                        Money.of(1.0, Currency.USDT), Money.of(-1.0, Currency.USDT), null, null))
                .hasMessage("invalid `Money` for 'min_notional' not positive, was -1.00000000 USDT");
    }

    @Test
    void checkPositiveMoney() {
        Money.checkPositive(Money.of(100.0, Currency.USDT), "money");
        assertThatThrownBy(() -> Money.checkPositive(Money.of(0.0, Currency.USDT), "money"))
                .hasMessageContaining("not positive");
        assertThatThrownBy(() -> Money.checkPositive(Money.of(-0.01, Currency.USDT), "money"))
                .hasMessageContaining("not positive");
    }

    // ---------------------------------------------------------------------------------------------
    // Expiration and negative prices
    // ---------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"FUTURE, true", "FUTURES_SPREAD, true", "OPTION, true", "OPTION_SPREAD, true",
        "SPOT, false", "SWAP, false", "FORWARD, false", "CFD, false", "BOND, false",
        "WARRANT, false", "SPORTS_BETTING, false", "BINARY_OPTION, false"})
    void instrumentClassHasExpiration(InstrumentClass instrumentClass, boolean expected) {
        assertThat(instrumentClass.hasExpiration()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"false, true", "true, false"})
    void cryptoFutureAllowsNegativePrice(boolean isInverse, boolean expected) {
        CryptoFuture future = InstrumentStubs.cryptoFutureBtcusdt().toBuilder()
                .isInverse(isInverse)
                .build();
        assertThat(future.allowsNegativePrice()).isEqualTo(expected);
    }

    @Test
    void inverseCryptoOptionAllowsNegativePrice() {
        CryptoOption option = InstrumentStubs.cryptoOptionBtcDeribit().toBuilder()
                .isInverse(true)
                .build();
        assertThat(option.allowsNegativePrice()).isTrue();
    }

    @Test
    void perpetualsHaveNoExpiration() {
        assertThat(btcusdt.hasExpiration()).isFalse();
        assertThat(btcusdt.allowsNegativePrice()).isFalse();
        assertThat(InstrumentStubs.cryptoFutureBtcusdt().hasExpiration()).isTrue();
    }

    private static String catchMessage(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException e) {
            return Optional.ofNullable(e.getMessage()).orElseThrow();
        }
        throw new AssertionError("expected an exception");
    }
}
