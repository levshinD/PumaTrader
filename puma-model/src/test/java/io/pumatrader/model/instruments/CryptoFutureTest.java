// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/crypto_future.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.instruments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.AssetClass;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code crypto_future.rs} tests, without the serde round trip. */
class CryptoFutureTest {

    private static CryptoFuture.Builder minimal() {
        return CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("TEST.BINANCE"))
                .rawSymbol(new Symbol("TEST"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .activationNs(0)
                .expirationNs(0)
                .pricePrecision(2)
                .sizePrecision(6)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.000001"))
                .tsEvent(0)
                .tsInit(0);
    }

    @Test
    void traitAccessors() {
        CryptoFuture future = InstrumentStubs.cryptoFutureBtcusdt();
        assertThat(future.id()).isEqualTo(InstrumentId.parse("ETHUSDT-123.BINANCE"));
        assertThat(future.assetClass()).isEqualTo(AssetClass.CRYPTOCURRENCY);
        assertThat(future.instrumentClass()).isEqualTo(InstrumentClass.FUTURE);
        assertThat(future.underlying()).contains("BTC");
        assertThat(future.underlyingCurrency()).isEqualTo(Currency.BTC);
        assertThat(future.baseCurrency()).contains(Currency.BTC);
        assertThat(future.quoteCurrency()).isEqualTo(Currency.USDT);
        assertThat(future.settlementCurrency()).isEqualTo(Currency.USDT);
        assertThat(future.isInverse()).isFalse();
        assertThat(future.pricePrecision()).isEqualTo(2);
        assertThat(future.sizePrecision()).isEqualTo(6);
        assertThat(future.activationNs()).hasValue(InstrumentStubs.ACTIVATION_2014);
        assertThat(future.expirationNs()).hasValue(InstrumentStubs.EXPIRATION_2014);
        assertThat(future.optionKind()).isEmpty();
        assertThat(future.strikePrice()).isEmpty();
    }

    @Test
    void pricePrecisionMismatch() {
        assertThatThrownBy(() -> minimal().pricePrecision(4).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'price_precision' u8 of 4 was not equal to "
                        + "'price_increment.precision' u8 of 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"multiplier", "lot_size"})
    void rejectsNonPositiveSizing(String param) {
        CryptoFuture.Builder builder = param.equals("multiplier")
                ? minimal().multiplier(Quantity.parse("0"))
                : minimal().lotSize(Quantity.parse("0"));
        assertThatThrownBy(builder::build)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not positive");
    }

    /** Upstream's {@code test_builder_matches_new_checked}, as a check that every term is kept. */
    @Test
    void builderKeepsEveryTerm() {
        CryptoFuture future = CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("ETHUSDT-123.BINANCE"))
                .rawSymbol(new Symbol("BTCUSDT"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDC)
                .isInverse(false)
                .activationNs(1)
                .expirationNs(2)
                .pricePrecision(2)
                .sizePrecision(6)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.000001"))
                .multiplier(Quantity.parse("10"))
                .lotSize(Quantity.parse("1"))
                .maxQuantity(Quantity.parse("9000.0"))
                .minQuantity(Quantity.parse("0.000001"))
                .maxNotional(Money.of(5_000_000.0, Currency.USDT))
                .minNotional(Money.of(10.0, Currency.USDT))
                .maxPrice(Price.parse("1000000.00"))
                .minPrice(Price.parse("0.01"))
                .marginInit(Decimal.parse("0.01"))
                .marginMaint(Decimal.parse("0.02"))
                .tsEvent(10)
                .tsInit(20)
                .build();
        assertThat(future.settlementCurrency()).isEqualTo(Currency.USDC);
        assertThat(future.activationNs()).hasValue(1);
        assertThat(future.expirationNs()).hasValue(2);
        assertThat(future.multiplier()).isEqualTo(Quantity.parse("10"));
        assertThat(future.lotSize()).contains(Quantity.parse("1"));
        assertThat(future.maxQuantity()).contains(Quantity.parse("9000.0"));
        assertThat(future.minQuantity()).contains(Quantity.parse("0.000001"));
        assertThat(future.maxNotional()).contains(Money.of(5_000_000.0, Currency.USDT));
        assertThat(future.minNotional()).contains(Money.of(10.0, Currency.USDT));
        assertThat(future.maxPrice()).contains(Price.parse("1000000.00"));
        assertThat(future.minPrice()).contains(Price.parse("0.01"));
        assertThat(future.marginInit()).isEqualTo(Decimal.parse("0.01"));
        assertThat(future.marginMaint()).isEqualTo(Decimal.parse("0.02"));
        assertThat(future.tsEvent()).isEqualTo(10);
        assertThat(future.tsInit()).isEqualTo(20);
        CryptoFuture copy = future.toBuilder().build();
        assertThat(copy).isEqualTo(future);
        assertThat(copy.underlyingCurrency()).isEqualTo(Currency.BTC);
        assertThat(copy.activationNs()).isEqualTo(future.activationNs());
        assertThat(copy.expirationNs()).isEqualTo(future.expirationNs());
    }

    @Test
    void builderRequiresExpiryTerms() {
        CryptoFuture.Builder noUnderlying = CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("TEST.BINANCE"))
                .rawSymbol(new Symbol("TEST"))
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(6)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("0.000001"))
                .tsEvent(0)
                .tsInit(0);
        assertThatThrownBy(noUnderlying::build).hasMessage("`underlying` is required");
        assertThatThrownBy(() -> noUnderlying.underlying(Currency.BTC).build())
                .hasMessage("`activationNs` is required");
        assertThatThrownBy(() -> noUnderlying.activationNs(0).build())
                .hasMessage("`expirationNs` is required");
    }
}
