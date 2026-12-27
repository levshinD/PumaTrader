// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/stubs.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.instruments;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;

/**
 * Upstream's instrument fixtures. Upstream's {@code currency_pair_btcusdt} and {@code
 * currency_pair_ethusdt} are spot pairs, which are not ported: {@link #linearBtcusdt} and {@link
 * #linearEthusdt} are linear perpetuals with the same grid, limits and margins, for the shared
 * tests that ran on them.
 */
public final class InstrumentStubs {

    /** 2014-04-08T00:00:00Z. */
    public static final long ACTIVATION_2014 = 1_396_915_200_000_000_000L;
    /** 2014-07-08T00:00:00Z. */
    public static final long EXPIRATION_2014 = 1_404_777_600_000_000_000L;

    private InstrumentStubs() {}

    public static Decimal dec(String value) {
        return Decimal.parse(value);
    }

    /** {@code currency_pair_btcusdt}'s terms on a linear perpetual. */
    public static CryptoPerpetual linearBtcusdt() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("BTCUSDT.BINANCE"))
                .rawSymbol(new Symbol("BTCUSDT"))
                .baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(6)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.000001"))
                .maxQuantity(Quantity.parse("9000"))
                .minQuantity(Quantity.parse("0.000001"))
                .maxPrice(Price.parse("1000000"))
                .minPrice(Price.parse("0.01"))
                .marginInit(dec("0.001"))
                .marginMaint(dec("0.001"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** {@code currency_pair_ethusdt}'s terms on a linear perpetual. */
    public static CryptoPerpetual linearEthusdt() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("ETHUSDT.BINANCE"))
                .rawSymbol(new Symbol("ETHUSDT"))
                .baseCurrency(Currency.ETH)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(5)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.00001"))
                .maxQuantity(Quantity.parse("9000"))
                .minQuantity(Quantity.parse("0.00001"))
                .maxPrice(Price.parse("1000000"))
                .minPrice(Price.parse("0.01"))
                .marginInit(dec("0.01"))
                .marginMaint(dec("0.0035"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** A {@code TEST.VENUE} instrument with the given grid, as upstream builds in several tests. */
    public static CryptoPerpetual testInstrument(Price priceIncrement, Quantity sizeIncrement) {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("TEST.VENUE"))
                .rawSymbol(new Symbol("TEST"))
                .baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.USD)
                .isInverse(false)
                .pricePrecision(priceIncrement.precision())
                .sizePrecision(sizeIncrement.precision())
                .priceIncrement(priceIncrement)
                .sizeIncrement(sizeIncrement)
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    public static CryptoFuture cryptoFutureBtcusdt() {
        return CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("ETHUSDT-123.BINANCE"))
                .rawSymbol(new Symbol("BTCUSDT"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .activationNs(ACTIVATION_2014)
                .expirationNs(EXPIRATION_2014)
                .pricePrecision(2)
                .sizePrecision(6)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.000001"))
                .maxQuantity(Quantity.parse("9000.0"))
                .minQuantity(Quantity.parse("0.000001"))
                .minNotional(Money.of(10.00, Currency.USDT))
                .maxPrice(Price.parse("1000000.00"))
                .minPrice(Price.parse("0.01"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    public static CryptoFuture ethbtcQuanto() {
        return CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("ETHBTC-123.BINANCE"))
                .rawSymbol(new Symbol("ETHBTC"))
                .underlying(Currency.ETH)
                .quoteCurrency(Currency.BTC)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .activationNs(ACTIVATION_2014)
                .expirationNs(EXPIRATION_2014)
                .pricePrecision(5)
                .sizePrecision(3)
                .priceIncrement(Price.parse("0.00001"))
                .sizeIncrement(Quantity.parse("0.001"))
                .maxQuantity(Quantity.parse("9000.0"))
                .minQuantity(Quantity.parse("0.001"))
                .minNotional(Money.of(1.0, Currency.USDT))
                .maxPrice(Price.parse("1.0"))
                .minPrice(Price.parse("0.00001"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** An inverse perpetual: 0.5 USD tick, whole contracts. */
    public static CryptoPerpetual btcusdInversePerp() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("BTCUSD-PERP.BYBIT"))
                .rawSymbol(new Symbol("BTCUSD"))
                .baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(true)
                .pricePrecision(1)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.5"))
                .sizeIncrement(Quantity.parse("1"))
                .lotSize(Quantity.parse("1"))
                .maxNotional(Money.parse("10000000 USD"))
                .minNotional(Money.parse("1 USD"))
                .maxPrice(Price.parse("10000000"))
                .minPrice(Price.parse("0.01"))
                .marginInit(dec("0.01"))
                .marginMaint(dec("0.0035"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    public static CryptoOption cryptoOptionBtcDeribit() {
        return CryptoOption.builder()
                .instrumentId(InstrumentId.parse("BTC-13JAN23-16000-P.DERIBIT"))
                .rawSymbol(new Symbol("BTC-13JAN23-16000-P"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.USD)
                .strikeCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(false)
                .optionKind(OptionKind.PUT)
                .strikePrice(Price.parse("16000.000"))
                .activationNs(1_671_696_002_000_000_000L)
                .expirationNs(1_673_596_800_000_000_000L)
                .pricePrecision(3)
                .sizePrecision(1)
                .priceIncrement(Price.parse("0.001"))
                .sizeIncrement(Quantity.parse("0.1"))
                .multiplier(Quantity.of(1))
                .lotSize(Quantity.of(1))
                .maxQuantity(Quantity.parse("9000.0"))
                .minQuantity(Quantity.parse("0.1"))
                .minNotional(Money.of(10.00, Currency.USD))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    public static CryptoPerpetual cryptoPerpetualEthusdt() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("ETHUSDT-PERP.BINANCE"))
                .rawSymbol(new Symbol("ETHUSDT"))
                .baseCurrency(Currency.ETH)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(3)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.001"))
                .maxQuantity(Quantity.parse("10000.0"))
                .minQuantity(Quantity.parse("0.001"))
                .minNotional(Money.of(10.00, Currency.USDT))
                .maxPrice(Price.parse("15000.00"))
                .minPrice(Price.parse("1.0"))
                .marginInit(dec("1.0"))
                .marginMaint(dec("0.35"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    public static CryptoPerpetual btcusdBybit() {
        return btcusdInversePerp().toBuilder()
                .instrumentId(InstrumentId.parse("BTCUSD.BYBIT"))
                .lotSize(null)
                .build();
    }
}
