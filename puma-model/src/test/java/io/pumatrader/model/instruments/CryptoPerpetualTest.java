// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/crypto_perpetual.rs @ 3bc9d273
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

/** Upstream's {@code crypto_perpetual.rs} tests, without the serde round trip. */
class CryptoPerpetualTest {

    private static CryptoPerpetual.Builder minimal() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("TEST.EXCHANGE"))
                .rawSymbol(new Symbol("TEST"))
                .baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("1"))
                .tsEvent(0)
                .tsInit(0);
    }

    @Test
    void traitAccessors() {
        CryptoPerpetual perp = InstrumentStubs.cryptoPerpetualEthusdt();
        assertThat(perp.id()).isEqualTo(InstrumentId.parse("ETHUSDT-PERP.BINANCE"));
        assertThat(perp.rawSymbol()).isEqualTo(new Symbol("ETHUSDT"));
        assertThat(perp.assetClass()).isEqualTo(AssetClass.CRYPTOCURRENCY);
        assertThat(perp.instrumentClass()).isEqualTo(InstrumentClass.SWAP);
        assertThat(perp.baseCurrency()).contains(Currency.ETH);
        assertThat(perp.quoteCurrency()).isEqualTo(Currency.USDT);
        assertThat(perp.settlementCurrency()).isEqualTo(Currency.USDT);
        assertThat(perp.isInverse()).isFalse();
        assertThat(perp.pricePrecision()).isEqualTo(2);
        assertThat(perp.sizePrecision()).isEqualTo(3);
        assertThat(perp.priceIncrement()).isEqualTo(Price.parse("0.01"));
        assertThat(perp.sizeIncrement()).isEqualTo(Quantity.parse("0.001"));
        assertThat(perp.multiplier()).isEqualTo(Quantity.parse("1"));
        assertThat(perp.lotSize()).contains(Quantity.parse("1"));
        assertThat(perp.maxQuantity()).contains(Quantity.parse("10000.0"));
        assertThat(perp.minQuantity()).contains(Quantity.parse("0.001"));
        assertThat(perp.minNotional()).contains(Money.of(10.00, Currency.USDT));
        assertThat(perp.maxPrice()).contains(Price.parse("15000.00"));
        assertThat(perp.minPrice()).contains(Price.parse("1.0"));
        assertThat(perp.marginInit()).isEqualTo(Decimal.parse("1.0"));
        assertThat(perp.marginMaint()).isEqualTo(Decimal.parse("0.35"));
        assertThat(perp.underlying()).isEmpty();
        assertThat(perp.optionKind()).isEmpty();
        assertThat(perp.strikePrice()).isEmpty();
        assertThat(perp.strikeCurrency()).isEmpty();
        assertThat(perp.activationNs()).isEmpty();
        assertThat(perp.expirationNs()).isEmpty();
    }

    @Test
    void inversePerpAccessors() {
        CryptoPerpetual perp = InstrumentStubs.btcusdBybit();
        assertThat(perp.isInverse()).isTrue();
        assertThat(perp.baseCurrency()).contains(Currency.BTC);
        assertThat(perp.quoteCurrency()).isEqualTo(Currency.USD);
        assertThat(perp.settlementCurrency()).isEqualTo(Currency.BTC);
        assertThat(perp.costCurrency()).isEqualTo(Currency.BTC);
        assertThat(perp.isQuanto()).isFalse();
    }

    @Test
    void pricePrecisionMismatch() {
        assertThatThrownBy(() -> minimal().pricePrecision(3).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'price_precision' u8 of 3 was not equal to "
                        + "'price_increment.precision' u8 of 2");
    }

    @Test
    void sizePrecisionMismatch() {
        assertThatThrownBy(() -> minimal().sizePrecision(5).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'size_precision' u8 of 5 was not equal to "
                        + "'size_increment.precision' u8 of 0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"multiplier", "lot_size"})
    void rejectsNonPositiveSizing(String param) {
        CryptoPerpetual.Builder builder = param.equals("multiplier")
                ? minimal().multiplier(Quantity.parse("0"))
                : minimal().lotSize(Quantity.parse("0"));
        assertThatThrownBy(builder::build)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Quantity` for '" + param + "' not positive, was 0");
    }

    @Test
    void rejectsNonPositiveIncrements() {
        assertThatThrownBy(() -> minimal().priceIncrement(Price.parse("0.00")).build())
                .hasMessage("invalid `Price` for 'price_increment' not positive, was 0.00");
        assertThatThrownBy(() -> minimal().sizeIncrement(Quantity.parse("0")).build())
                .hasMessage("invalid `Quantity` for 'size_increment' not positive, was 0");
    }

    @Test
    void builderAppliesDefaultsForOmittedOptionals() {
        CryptoPerpetual perp = minimal().build();
        assertThat(perp.multiplier()).isEqualTo(Quantity.of(1));
        assertThat(perp.lotSize()).contains(Quantity.of(1));
        assertThat(perp.marginInit()).isEqualTo(Decimal.ZERO);
        assertThat(perp.marginMaint()).isEqualTo(Decimal.ZERO);
        assertThat(perp.maxQuantity()).isEmpty();
        assertThat(perp.minQuantity()).isEmpty();
        assertThat(perp.maxNotional()).isEmpty();
        assertThat(perp.minNotional()).isEmpty();
        assertThat(perp.maxPrice()).isEmpty();
        assertThat(perp.minPrice()).isEmpty();
    }

    @Test
    void builderSetsAndClearsOptionalFields() {
        CryptoPerpetual perp = minimal()
                .maxQuantity(Quantity.parse("10000.0"))
                .minNotional(Money.of(10.00, Currency.USDT))
                .build();
        assertThat(perp.maxQuantity()).contains(Quantity.parse("10000.0"));
        assertThat(perp.minNotional()).contains(Money.of(10.00, Currency.USDT));
        CryptoPerpetual cleared = perp.toBuilder().maxQuantity(null).build();
        assertThat(cleared.maxQuantity()).isEmpty();
        assertThat(cleared.minNotional()).contains(Money.of(10.00, Currency.USDT));
    }

    @Test
    void builderRequiresEveryRequiredTerm() {
        assertThatThrownBy(() -> CryptoPerpetual.builder().build())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("`instrumentId` is required");
        CryptoPerpetual.Builder noBase = CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("TEST.EXCHANGE"))
                .rawSymbol(new Symbol("TEST"))
                .quoteCurrency(Currency.USDT)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .pricePrecision(2)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.01"))
                .sizeIncrement(Quantity.parse("1"))
                .tsEvent(0)
                .tsInit(0);
        assertThatThrownBy(noBase::build)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("`baseCurrency` is required");
    }

    @Test
    void toBuilderRoundTripsEveryTerm() {
        CryptoPerpetual perp = InstrumentStubs.btcusdInversePerp();
        CryptoPerpetual copy = perp.toBuilder().build();
        assertThat(copy).isEqualTo(perp);
        assertThat(copy).hasToString(perp.toString());
        assertThat(copy.maxNotional()).isEqualTo(perp.maxNotional());
        assertThat(copy.minNotional()).isEqualTo(perp.minNotional());
        assertThat(copy.maxPrice()).isEqualTo(perp.maxPrice());
        assertThat(copy.minPrice()).isEqualTo(perp.minPrice());
        assertThat(copy.marginInit()).isEqualTo(perp.marginInit());
        assertThat(copy.marginMaint()).isEqualTo(perp.marginMaint());
        assertThat(copy.tsEvent()).isEqualTo(perp.tsEvent());
        assertThat(copy.tsInit()).isEqualTo(perp.tsInit());
    }

    @Test
    void equalityIsByTypeAndId() {
        CryptoPerpetual perp = InstrumentStubs.cryptoPerpetualEthusdt();
        CryptoPerpetual changed = perp.toBuilder().marginInit(Decimal.parse("0.5")).build();
        assertThat(changed).isEqualTo(perp).hasSameHashCodeAs(perp);
        CryptoPerpetual other = perp.toBuilder()
                .instrumentId(InstrumentId.parse("BTCUSDT-PERP.BINANCE"))
                .build();
        assertThat(other).isNotEqualTo(perp);
        assertThat((Object) perp).isNotEqualTo(InstrumentStubs.cryptoFutureBtcusdt());
    }

    @Test
    void toStringShowsKeyTerms() {
        assertThat(InstrumentStubs.btcusdInversePerp()).hasToString(
                "CryptoPerpetual(id=BTCUSD-PERP.BYBIT, raw_symbol=BTCUSD, quote_currency=USD, "
                        + "settlement_currency=BTC, is_inverse=true, price_increment=0.5, "
                        + "size_increment=1, multiplier=1)");
    }
}
