// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types/currency.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.CurrencyType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The registry is global, so every test registers its own codes. */
class CurrencyTest {

    @Test
    void debugAndDisplay() {
        Currency aud = Currency.fromCode("AUD");
        assertThat(aud.toDebugString()).isEqualTo("Currency(code='AUD', precision=2, iso4217=36,"
                + " name='Australian dollar', currency_type=FIAT)");
        assertThat(aud).hasToString("AUD");
    }

    @Test
    void invalidCurrencies() {
        assertThatThrownBy(() -> new Currency("", 2, 840, "United States dollar", CurrencyType.FIAT))
                .hasMessageContaining("code");
        assertThatThrownBy(() -> new Currency("  ", 2, 840, "x", CurrencyType.FIAT))
                .hasMessageContaining("code");
        assertThatThrownBy(() -> new Currency("USD", 19, 840, "United States dollar",
                CurrencyType.FIAT)).hasMessageStartingWith(
                        "`precision` exceeded maximum `FIXED_PRECISION`");
        assertThatThrownBy(() -> new Currency("USD", 2, 840, "", CurrencyType.FIAT))
                .hasMessageContaining("name");
        assertThatThrownBy(() -> new Currency("USD", 2, 65_536, "x", CurrencyType.FIAT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registerWithoutOverwriteKeepsTheFirst() {
        Currency.register(new Currency("TEST1", 2, 999, "Test Currency 1", CurrencyType.FIAT), false);
        Currency.register(
                new Currency("TEST1", 2, 999, "Test Currency 2 Updated", CurrencyType.FIAT), false);
        assertThat(Currency.fromCode("TEST1").name()).isEqualTo("Test Currency 1");
    }

    @Test
    void registerWithOverwriteReplaces() {
        Currency.register(new Currency("TEST2", 2, 998, "Test Currency 2", CurrencyType.FIAT), false);
        Currency.register(
                new Currency("TEST2", 2, 998, "Test Currency 2 Overwritten", CurrencyType.FIAT), true);
        assertThat(Currency.fromCode("TEST2").name()).isEqualTo("Test Currency 2 Overwritten");
    }

    @Test
    void newCurrencies() {
        Currency aud = new Currency("AUD", 2, 36, "Australian dollar", CurrencyType.FIAT);
        assertThat(aud.code()).isEqualTo("AUD");
        assertThat(aud.precision()).isEqualTo((byte) 2);
        assertThat(aud.iso4217()).isEqualTo(36);
        assertThat(aud.name()).isEqualTo("Australian dollar");
        assertThat(aud.currencyType()).isEqualTo(CurrencyType.FIAT);
        Currency ether = new Currency("ETH", 8, 0, "Ether", CurrencyType.CRYPTO);
        assertThat(ether.precision()).isEqualTo((byte) 8);
        assertThat(ether.currencyType()).isEqualTo(CurrencyType.CRYPTO);
    }

    @Test
    void lookup() {
        Currency test = new Currency("TEST", 2, 999, "Test Currency", CurrencyType.FIAT);
        Currency.register(test, true);
        assertThat(Currency.tryFromCode("TEST")).contains(test);
        assertThat(Currency.tryFromCode("INVALID")).isEmpty();
        assertThat(Currency.tryFromCode("NOT_A_CURRENCY")).isEmpty();
        assertThat(Currency.tryFromCode("")).isEmpty();
        assertThat(Currency.tryFromCode("btc")).as("lookup is case sensitive").isEmpty();
        assertThatThrownBy(() -> Currency.fromCode("UNKNOWN_FROM_STR"))
                .hasMessage("Unknown currency: UNKNOWN_FROM_STR");
    }

    @Test
    void identityUsesOnlyTheCode() {
        Currency other = new Currency("USD", 8, 100, "Completely Different", CurrencyType.CRYPTO);
        assertThat(Currency.USD).isEqualTo(other);
        assertThat(Currency.USD.hashCode()).isEqualTo(other.hashCode());
    }

    @Test
    void classification() {
        Currency.register(new Currency("TESTFIAT", 2, 840, "Test Fiat", CurrencyType.FIAT), true);
        Currency.register(new Currency("TESTCRYPTO", 8, 0, "Test Crypto", CurrencyType.CRYPTO), true);
        Currency.register(
                new Currency("TESTGOLD", 5, 0, "Test Gold", CurrencyType.COMMODITY_BACKED), true);
        assertThat(Currency.isFiat("TESTFIAT")).isTrue();
        assertThat(Currency.isCrypto("TESTCRYPTO")).isTrue();
        assertThat(Currency.isCommodityBacked("TESTGOLD")).isTrue();
        assertThat(Currency.isFiat("TESTCRYPTO")).isFalse();
    }

    @Test
    void classifyingAnUnknownCodeThrows() {
        for (Predicate<String> classify : java.util.List.<Predicate<String>>of(
                Currency::isFiat, Currency::isCrypto, Currency::isCommodityBacked)) {
            assertThatThrownBy(() -> classify.test("UNKNOWN_CLASSIFICATION"))
                    .hasMessage("Unknown currency: UNKNOWN_CLASSIFICATION");
        }
    }

    @Test
    void getOrCreateCrypto() {
        Currency btc = Currency.getOrCreateCrypto("BTC");
        assertThat(btc).isSameAs(Currency.BTC);
        Currency created = Currency.getOrCreateCrypto("NEWCOIN");
        assertThat(created.code()).isEqualTo("NEWCOIN");
        assertThat(created.precision()).isEqualTo((byte) 8);
        assertThat(created.iso4217()).isZero();
        assertThat(created.name()).isEqualTo("NEWCOIN");
        assertThat(created.currencyType()).isEqualTo(CurrencyType.CRYPTO);
        assertThat(Currency.tryFromCode("NEWCOIN")).contains(created);
        assertThat(Currency.getOrCreateCrypto("TESTCOIN"))
                .isSameAs(Currency.getOrCreateCrypto("TESTCOIN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "\t\n"})
    void getOrCreateCryptoWithContextFallsBackToUsdt(String code) {
        assertThat(Currency.getOrCreateCryptoWithContext(code, "test context")).isEqualTo(Currency.USDT);
        assertThat(Currency.getOrCreateCryptoWithContext("BTC", "test context")).isEqualTo(Currency.BTC);
    }

    // ---------------------------------------------------------------------------------------------
    // The built-in table (currencies.rs)
    // ---------------------------------------------------------------------------------------------

    @Test
    void everyBuiltInIsRegisteredAndRoundTripsByCode() {
        for (Currency currency : Currencies.builtIn()) {
            Currency found = Currency.fromCode(currency.code());
            assertThat(found.precision()).as(currency.code()).isEqualTo(currency.precision());
            assertThat(found.iso4217()).as(currency.code()).isEqualTo(currency.iso4217());
            assertThat(found.name()).as(currency.code()).isEqualTo(currency.name());
            assertThat(found.currencyType()).as(currency.code()).isEqualTo(currency.currencyType());
        }
    }

    /** Upstream's {@code EXPECTED_CURRENCIES}: every built-in currency's metadata, sorted. */
    private static final List<String> EXPECTED_CURRENCIES = List.of(
            "1INCH|8|0|1inch Network|Crypto",
            "AAVE|8|0|Aave|Crypto",
            "ACA|8|0|Acala Token|Crypto",
            "ADA|6|0|Cardano|Crypto",
            "APT|8|0|Aptos|Crypto",
            "ARB|8|0|Arbitrum|Crypto",
            "AUD|2|36|Australian dollar|Fiat",
            "AVAX|8|0|Avalanche|Crypto",
            "BCH|8|0|Bitcoin Cash|Crypto",
            "BIO|8|0|BioPassport|Crypto",
            "BNB|8|0|Binance Coin|Crypto",
            "BRL|2|986|Brazilian real|Fiat",
            "BRZ|8|0|Brazilian Digital Token|Crypto",
            "BSV|8|0|Bitcoin SV|Crypto",
            "BTC|8|0|Bitcoin|Crypto",
            "BTTC|8|0|BitTorrent|Crypto",
            "BUSD|8|0|Binance USD|Crypto",
            "CAD|2|124|Canadian dollar|Fiat",
            "CAKE|8|0|PancakeSwap|Crypto",
            "CHF|2|756|Swiss franc|Fiat",
            "CNH|2|0|Chinese yuan (offshore)|Fiat",
            "CNY|2|156|Chinese yuan|Fiat",
            "CRV|8|0|Curve DAO Token|Crypto",
            "CZK|2|203|Czech koruna|Fiat",
            "DASH|8|0|Dash|Crypto",
            "DKK|2|208|Danish krone|Fiat",
            "DOGE|8|0|Dogecoin|Crypto",
            "DOT|8|0|Polkadot|Crypto",
            "ENA|8|0|Ethena|Crypto",
            "EOS|8|0|EOS|Crypto",
            "ETHW|8|0|EthereumPoW|Crypto",
            "ETH|8|0|Ethereum|Crypto",
            "EUR|2|978|Euro|Fiat",
            "FDUSD|8|0|First Digital USD|Crypto",
            "GBP|2|826|British Pound|Fiat",
            "GWEI|8|0|Gwei|Crypto",
            "HKD|2|344|Hong Kong dollar|Fiat",
            "HUF|2|348|Hungarian forint|Fiat",
            "HYPE|8|0|Hyperliquid|Crypto",
            "ILS|2|376|Israeli new shekel|Fiat",
            "INR|2|356|Indian rupee|Fiat",
            "JOE|8|0|JOE|Crypto",
            "JPY|0|392|Japanese yen|Fiat",
            "KRW|0|410|South Korean won|Fiat",
            "LINK|8|0|Chainlink|Crypto",
            "LTC|8|0|Litecoin|Crypto",
            "LUNA|8|0|Terra|Crypto",
            "MAMUSD|8|0|MAMUSD|Crypto",
            "MXN|2|484|Mexican peso|Fiat",
            "NBT|8|0|NanoByte Token|Crypto",
            "NOK|2|578|Norwegian krone|Fiat",
            "NZD|2|554|New Zealand dollar|Fiat",
            "PLN|2|985|Polish złoty|Fiat",
            "POL|8|0|Polygon|Crypto",
            "PROVE|8|0|Prove AI|Crypto",
            "RLUSD|8|0|Ripple USD|Crypto",
            "RUB|2|643|Russian ruble|Fiat",
            "SAR|2|682|Saudi riyal|Fiat",
            "SEK|2|752|Swedish krona|Fiat",
            "SGD|2|702|Singapore dollar|Fiat",
            "SHIB|8|0|Shiba Inu|Crypto",
            "SOL|8|0|Solana|Crypto",
            "SUI|8|0|Sui|Crypto",
            "THB|2|764|Thai baht|Fiat",
            "TON|8|0|Toncoin|Crypto",
            "TRX|8|0|TRON|Crypto",
            "TRYB|8|0|BiLira|Crypto",
            "TRY|2|949|Turkish lira|Fiat",
            "TUSD|8|0|TrueUSD|Crypto",
            "TWD|2|901|New Taiwan dollar|Fiat",
            "UNI|8|0|Uniswap|Crypto",
            "USDC.e|6|0|USD Coin (PoS)|Crypto",
            "USDC|8|0|USD Coin|Crypto",
            "USDG|8|0|Global Dollar|Crypto",
            "USDP|8|0|Pax Dollar|Crypto",
            "USDT|8|0|Tether|Crypto",
            "USD|2|840|United States dollar|Fiat",
            "VTC|8|0|Vertcoin|Crypto",
            "WBTC|8|0|Wrapped Bitcoin|Crypto",
            "WSB|8|0|WallStreetBets DApp|Crypto",
            "XAG|2|961|Silver (one troy ounce)|CommodityBacked",
            "XAU|2|959|Gold (one troy ounce)|CommodityBacked",
            "XBT|8|0|Bitcoin|Crypto",
            "XEC|8|0|eCash|Crypto",
            "XLM|8|0|Stellar Lumen|Crypto",
            "XMR|8|0|Monero|Crypto",
            "XPT|2|962|Platinum (one troy ounce)|CommodityBacked",
            "XRP|6|0|XRP|Crypto",
            "XTZ|6|0|Tezos|Crypto",
            "ZAR|2|710|South African rand|Fiat",
            "ZEC|8|0|Zcash|Crypto",
            "pUSD|6|0|Polymarket USD|Crypto");

    @Test
    void builtInMetadataMatchesUpstreamPinnedList() {
        List<String> actual = new ArrayList<>();
        for (Currency c : Currencies.builtIn()) {
            String type = switch (c.currencyType()) {
                case CRYPTO -> "Crypto";
                case FIAT -> "Fiat";
                case COMMODITY_BACKED -> "CommodityBacked";
            };
            actual.add(c.code() + "|" + c.precision() + "|" + c.iso4217() + "|" + c.name() + "|"
                    + type);
        }
        Collections.sort(actual);
        assertThat(actual).containsExactlyElementsOf(EXPECTED_CURRENCIES);
    }

    @Test
    void builtInCodesAreUniqueAndSatisfyInvariants() {
        Set<String> codes = new HashSet<>();
        for (Currency currency : Currencies.builtIn()) {
            assertThat(codes.add(currency.code())).as(currency.code()).isTrue();
            assertThat(currency.name()).as(currency.code()).isNotEmpty();
            assertThat((int) currency.precision()).isLessThanOrEqualTo(FixedPoint.FIXED_PRECISION);
            if (currency.currencyType() == CurrencyType.CRYPTO) {
                assertThat(currency.iso4217()).as(currency.code()).isZero();
            }
        }
        assertThat(codes).hasSize(EXPECTED_CURRENCIES.size());
    }

    @Test
    void builtInSpotChecks() {
        assertThat(Currency.fromCode("JPY").precision()).isZero();
        assertThat(Currency.fromCode("GBP").name()).isEqualTo("British Pound");
        assertThat(Currency.fromCode("XAU").currencyType()).isEqualTo(CurrencyType.COMMODITY_BACKED);
        assertThat(Currency.fromCode("USDC.e").precision()).isEqualTo((byte) 6);
        assertThat(Currency.fromCode("PLN").name()).isEqualTo("Polish złoty");
        assertThat(Currency.USDT.precision()).isEqualTo((byte) 8);
        assertThat(Currency.SOL.name()).isEqualTo("Solana");
        assertThat(Currency.EUR.iso4217()).isEqualTo(978);
    }
}
