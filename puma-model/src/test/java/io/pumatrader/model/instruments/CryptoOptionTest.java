// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/crypto_option.rs @ 3bc9d273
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
import io.pumatrader.model.enums.ExerciseStyle;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.enums.OptionPremiumStyle;
import io.pumatrader.model.enums.SettlementType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.jspecify.annotations.Nullable;

/** Upstream's {@code crypto_option.rs} tests, without the serde round trips. */
class CryptoOptionTest {

    private static CryptoOption.Builder minimal() {
        return CryptoOption.builder()
                .instrumentId(InstrumentId.parse("TEST.DERIBIT"))
                .rawSymbol(new Symbol("TEST"))
                .underlying(Currency.BTC)
                .optionKind(OptionKind.CALL)
                .strikePrice(Price.parse("50000.0"))
                .strikeCurrency(Currency.USD)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(false)
                .activationNs(0)
                .expirationNs(0)
                .pricePrecision(1)
                .sizePrecision(1)
                .priceIncrement(Price.parse("0.1"))
                .sizeIncrement(Quantity.parse("0.1"))
                .tsEvent(0)
                .tsInit(0);
    }

    @Test
    void traitAccessors() {
        CryptoOption option = InstrumentStubs.cryptoOptionBtcDeribit();
        assertThat(option.id()).isEqualTo(InstrumentId.parse("BTC-13JAN23-16000-P.DERIBIT"));
        assertThat(option.assetClass()).isEqualTo(AssetClass.CRYPTOCURRENCY);
        assertThat(option.instrumentClass()).isEqualTo(InstrumentClass.OPTION);
        assertThat(option.optionKind()).contains(OptionKind.PUT);
        assertThat(option.strikePrice()).contains(Price.parse("16000.000"));
        assertThat(option.strikeCurrency()).contains(Currency.USD);
        assertThat(option.underlying()).contains("BTC");
        assertThat(option.baseCurrency()).contains(Currency.BTC);
        assertThat(option.settlementCurrency()).isEqualTo(Currency.BTC);
        assertThat(option.isInverse()).isFalse();
        assertThat(option.pricePrecision()).isEqualTo(3);
        assertThat(option.sizePrecision()).isEqualTo(1);
        assertThat(option.minQuantity()).contains(Quantity.parse("0.1"));
        assertThat(option.activationNs()).hasValue(1_671_696_002_000_000_000L);
        assertThat(option.expirationNs()).hasValue(1_673_596_800_000_000_000L);
        assertThat(option.hasExpiration()).isTrue();
        assertThat(option.underlyingInstrumentId()).isEmpty();
        assertThat(option.premiumStyle()).isEmpty();
        assertThat(option.exerciseStyle()).isEmpty();
        assertThat(option.settlementType()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0.01", "2"})
    void builderPreservesMinimumQuantity(String minQuantity) {
        @Nullable Quantity expected = minQuantity.isEmpty() ? null : Quantity.parse(minQuantity);
        CryptoOption option = minimal()
                .sizePrecision(2)
                .sizeIncrement(Quantity.parse("0.01"))
                .minQuantity(expected)
                .build();
        assertThat(option.minQuantity().orElse(null)).isEqualTo(expected);
    }

    @Test
    void pricePrecisionMismatch() {
        assertThatThrownBy(() -> minimal().pricePrecision(4).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'price_precision' u8 of 4 was not equal to "
                        + "'price_increment.precision' u8 of 1");
    }

    @Test
    void rejectsNonPositiveLotSize() {
        assertThatThrownBy(() -> minimal().lotSize(Quantity.parse("0")).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid `Quantity` for 'lot_size' not positive, was 0");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void rejectsNonPositiveStrikePrice(String strike) {
        assertThatThrownBy(() -> minimal().strikePrice(Price.parse(strike)).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'strike_price' not positive");
    }

    /** The strike is checked after the price increment and before the size increment, as upstream. */
    @Test
    void strikeIsCheckedInUpstreamOrder() {
        assertThatThrownBy(() -> minimal().priceIncrement(Price.parse("0.0"))
                        .strikePrice(Price.parse("0")).build())
                .hasMessageContaining("'price_increment' not positive");
        assertThatThrownBy(() -> minimal().strikePrice(Price.parse("0"))
                        .sizeIncrement(Quantity.parse("0.0")).build())
                .hasMessageContaining("'strike_price' not positive");
    }

    /** Upstream's {@code test_builder_matches_new_checked}, as a check that every term is kept. */
    @Test
    void builderKeepsEveryTerm() {
        CryptoOption option = CryptoOption.builder()
                .instrumentId(InstrumentId.parse("BTC-13JAN23-16000-P.DERIBIT"))
                .rawSymbol(new Symbol("BTC-13JAN23-16000-P"))
                .underlying(Currency.BTC)
                .underlyingInstrumentId(InstrumentId.parse("BTCUSDT.BINANCE"))
                .optionKind(OptionKind.PUT)
                .strikePrice(Price.parse("16000.000"))
                .strikeCurrency(Currency.USD)
                .quoteCurrency(Currency.USDC)
                .settlementCurrency(Currency.USDT)
                .isInverse(false)
                .premiumStyle(OptionPremiumStyle.FUTURES_STYLE)
                .exerciseStyle(ExerciseStyle.EUROPEAN)
                .settlementType(SettlementType.CASH)
                .activationNs(1)
                .expirationNs(2)
                .pricePrecision(3)
                .sizePrecision(1)
                .priceIncrement(Price.parse("0.001"))
                .sizeIncrement(Quantity.parse("0.1"))
                .multiplier(Quantity.parse("10"))
                .lotSize(Quantity.parse("5"))
                .maxQuantity(Quantity.parse("1000.0"))
                .minQuantity(Quantity.parse("0.1"))
                .maxNotional(Money.of(1_000_000.0, Currency.USDC))
                .minNotional(Money.of(10.0, Currency.USDC))
                .maxPrice(Price.parse("99999.999"))
                .minPrice(Price.parse("0.001"))
                .marginInit(Decimal.parse("0.01"))
                .marginMaint(Decimal.parse("0.02"))
                .tsEvent(1)
                .tsInit(2)
                .build();
        assertThat(option.underlyingInstrumentId()).contains(InstrumentId.parse("BTCUSDT.BINANCE"));
        assertThat(option.premiumStyle()).contains(OptionPremiumStyle.FUTURES_STYLE);
        assertThat(option.exerciseStyle()).contains(ExerciseStyle.EUROPEAN);
        assertThat(option.settlementType()).contains(SettlementType.CASH);
        assertThat(option.lotSize()).contains(Quantity.parse("5"));
        assertThat(option.multiplier()).isEqualTo(Quantity.parse("10"));
        CryptoOption copy = option.toBuilder().build();
        assertThat(copy).isEqualTo(option);
        assertThat(copy.underlyingInstrumentId()).isEqualTo(option.underlyingInstrumentId());
        assertThat(copy.premiumStyle()).isEqualTo(option.premiumStyle());
        assertThat(copy.exerciseStyle()).isEqualTo(option.exerciseStyle());
        assertThat(copy.settlementType()).isEqualTo(option.settlementType());
        assertThat(copy.strikePrice()).isEqualTo(option.strikePrice());
        assertThat(copy.strikeCurrency()).isEqualTo(option.strikeCurrency());
        assertThat(copy.optionKind()).isEqualTo(option.optionKind());
    }

    /** Upstream's {@code test_explicit_option_terms_round_trip}: the terms do not change equality. */
    @ParameterizedTest
    @CsvSource({"CALL, AMERICAN, CASH", "PUT, EUROPEAN, PHYSICAL", "CALL, EUROPEAN, PHYSICAL",
        "PUT, BERMUDAN, CASH"})
    void explicitOptionTermsKeepEquality(OptionKind kind, ExerciseStyle style,
            SettlementType settlement) {
        CryptoOption legacy = InstrumentStubs.cryptoOptionBtcDeribit();
        CryptoOption option = legacy.toBuilder()
                .optionKind(kind)
                .underlyingInstrumentId(InstrumentId.parse("BTCUSDT.BINANCE"))
                .exerciseStyle(style)
                .settlementType(settlement)
                .build();
        assertThat(option).isEqualTo(legacy);
        assertThat(option.optionKind()).contains(kind);
        assertThat(option.exerciseStyle()).contains(style);
        assertThat(option.settlementType()).contains(settlement);
    }

    @Test
    void linearOptionIsNotQuantoAndCostsInQuote() {
        CryptoOption option = InstrumentStubs.cryptoOptionBtcDeribit();
        assertThat(option.isQuanto()).isFalse();
        assertThat(option.costCurrency()).isEqualTo(Currency.USD);
    }
}
