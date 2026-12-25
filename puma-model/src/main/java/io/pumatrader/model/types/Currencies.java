// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/currencies.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import io.pumatrader.model.enums.CurrencyType;
import java.util.List;

/**
 * The built-in currencies, in upstream's order, generated from {@code currencies.rs}. Upstream
 * gives most crypto currencies 8 decimals whatever their on-chain precision; that is kept.
 */
final class Currencies {

    private Currencies() {
    }

    /**
     * A new list of the built-in currencies. It is a method, not a constant, so that {@link
     * Currency} can call it while its own class is being initialised.
     */
    static List<Currency> builtIn() {
        return List.of(
            new Currency("AUD", 2, 36, "Australian dollar", CurrencyType.FIAT),
            new Currency("BRL", 2, 986, "Brazilian real", CurrencyType.FIAT),
            new Currency("CAD", 2, 124, "Canadian dollar", CurrencyType.FIAT),
            new Currency("CHF", 2, 756, "Swiss franc", CurrencyType.FIAT),
            new Currency("CNY", 2, 156, "Chinese yuan", CurrencyType.FIAT),
            new Currency("CNH", 2, 0, "Chinese yuan (offshore)", CurrencyType.FIAT),
            new Currency("CZK", 2, 203, "Czech koruna", CurrencyType.FIAT),
            new Currency("DKK", 2, 208, "Danish krone", CurrencyType.FIAT),
            new Currency("EUR", 2, 978, "Euro", CurrencyType.FIAT),
            new Currency("GBP", 2, 826, "British Pound", CurrencyType.FIAT),
            new Currency("HKD", 2, 344, "Hong Kong dollar", CurrencyType.FIAT),
            new Currency("HUF", 2, 348, "Hungarian forint", CurrencyType.FIAT),
            new Currency("ILS", 2, 376, "Israeli new shekel", CurrencyType.FIAT),
            new Currency("INR", 2, 356, "Indian rupee", CurrencyType.FIAT),
            new Currency("JPY", 0, 392, "Japanese yen", CurrencyType.FIAT),
            new Currency("KRW", 0, 410, "South Korean won", CurrencyType.FIAT),
            new Currency("MXN", 2, 484, "Mexican peso", CurrencyType.FIAT),
            new Currency("NOK", 2, 578, "Norwegian krone", CurrencyType.FIAT),
            new Currency("NZD", 2, 554, "New Zealand dollar", CurrencyType.FIAT),
            new Currency("PLN", 2, 985, "Polish złoty", CurrencyType.FIAT),
            new Currency("RUB", 2, 643, "Russian ruble", CurrencyType.FIAT),
            new Currency("SAR", 2, 682, "Saudi riyal", CurrencyType.FIAT),
            new Currency("SEK", 2, 752, "Swedish krona", CurrencyType.FIAT),
            new Currency("SGD", 2, 702, "Singapore dollar", CurrencyType.FIAT),
            new Currency("THB", 2, 764, "Thai baht", CurrencyType.FIAT),
            new Currency("TRY", 2, 949, "Turkish lira", CurrencyType.FIAT),
            new Currency("TWD", 2, 901, "New Taiwan dollar", CurrencyType.FIAT),
            new Currency("USD", 2, 840, "United States dollar", CurrencyType.FIAT),
            new Currency("ZAR", 2, 710, "South African rand", CurrencyType.FIAT),
            new Currency("XAG", 2, 961, "Silver (one troy ounce)", CurrencyType.COMMODITY_BACKED),
            new Currency("XAU", 2, 959, "Gold (one troy ounce)", CurrencyType.COMMODITY_BACKED),
            new Currency("XPT", 2, 962, "Platinum (one troy ounce)", CurrencyType.COMMODITY_BACKED),
            new Currency("1INCH", 8, 0, "1inch Network", CurrencyType.CRYPTO),
            new Currency("AAVE", 8, 0, "Aave", CurrencyType.CRYPTO),
            new Currency("ACA", 8, 0, "Acala Token", CurrencyType.CRYPTO),
            new Currency("ADA", 6, 0, "Cardano", CurrencyType.CRYPTO),
            new Currency("APT", 8, 0, "Aptos", CurrencyType.CRYPTO),
            new Currency("ARB", 8, 0, "Arbitrum", CurrencyType.CRYPTO),
            new Currency("AVAX", 8, 0, "Avalanche", CurrencyType.CRYPTO),
            new Currency("BCH", 8, 0, "Bitcoin Cash", CurrencyType.CRYPTO),
            new Currency("BIO", 8, 0, "BioPassport", CurrencyType.CRYPTO),
            new Currency("BTC", 8, 0, "Bitcoin", CurrencyType.CRYPTO),
            new Currency("BTTC", 8, 0, "BitTorrent", CurrencyType.CRYPTO),
            new Currency("BNB", 8, 0, "Binance Coin", CurrencyType.CRYPTO),
            new Currency("BRZ", 8, 0, "Brazilian Digital Token", CurrencyType.CRYPTO),
            new Currency("BSV", 8, 0, "Bitcoin SV", CurrencyType.CRYPTO),
            new Currency("BUSD", 8, 0, "Binance USD", CurrencyType.CRYPTO),
            new Currency("CAKE", 8, 0, "PancakeSwap", CurrencyType.CRYPTO),
            new Currency("CRV", 8, 0, "Curve DAO Token", CurrencyType.CRYPTO),
            new Currency("DASH", 8, 0, "Dash", CurrencyType.CRYPTO),
            new Currency("DOT", 8, 0, "Polkadot", CurrencyType.CRYPTO),
            new Currency("DOGE", 8, 0, "Dogecoin", CurrencyType.CRYPTO),
            new Currency("ENA", 8, 0, "Ethena", CurrencyType.CRYPTO),
            new Currency("EOS", 8, 0, "EOS", CurrencyType.CRYPTO),
            new Currency("ETH", 8, 0, "Ethereum", CurrencyType.CRYPTO),
            new Currency("ETHW", 8, 0, "EthereumPoW", CurrencyType.CRYPTO),
            new Currency("FDUSD", 8, 0, "First Digital USD", CurrencyType.CRYPTO),
            new Currency("GWEI", 8, 0, "Gwei", CurrencyType.CRYPTO),
            new Currency("HYPE", 8, 0, "Hyperliquid", CurrencyType.CRYPTO),
            new Currency("JOE", 8, 0, "JOE", CurrencyType.CRYPTO),
            new Currency("LINK", 8, 0, "Chainlink", CurrencyType.CRYPTO),
            new Currency("LTC", 8, 0, "Litecoin", CurrencyType.CRYPTO),
            new Currency("LUNA", 8, 0, "Terra", CurrencyType.CRYPTO),
            new Currency("MAMUSD", 8, 0, "MAMUSD", CurrencyType.CRYPTO),
            new Currency("NBT", 8, 0, "NanoByte Token", CurrencyType.CRYPTO),
            new Currency("POL", 8, 0, "Polygon", CurrencyType.CRYPTO),
            new Currency("PROVE", 8, 0, "Prove AI", CurrencyType.CRYPTO),
            new Currency("RLUSD", 8, 0, "Ripple USD", CurrencyType.CRYPTO),
            new Currency("SOL", 8, 0, "Solana", CurrencyType.CRYPTO),
            new Currency("SHIB", 8, 0, "Shiba Inu", CurrencyType.CRYPTO),
            new Currency("SUI", 8, 0, "Sui", CurrencyType.CRYPTO),
            new Currency("TON", 8, 0, "Toncoin", CurrencyType.CRYPTO),
            new Currency("TRX", 8, 0, "TRON", CurrencyType.CRYPTO),
            new Currency("TRYB", 8, 0, "BiLira", CurrencyType.CRYPTO),
            new Currency("TUSD", 8, 0, "TrueUSD", CurrencyType.CRYPTO),
            new Currency("UNI", 8, 0, "Uniswap", CurrencyType.CRYPTO),
            new Currency("VTC", 8, 0, "Vertcoin", CurrencyType.CRYPTO),
            new Currency("WBTC", 8, 0, "Wrapped Bitcoin", CurrencyType.CRYPTO),
            new Currency("WSB", 8, 0, "WallStreetBets DApp", CurrencyType.CRYPTO),
            new Currency("XBT", 8, 0, "Bitcoin", CurrencyType.CRYPTO),
            new Currency("XEC", 8, 0, "eCash", CurrencyType.CRYPTO),
            new Currency("XLM", 8, 0, "Stellar Lumen", CurrencyType.CRYPTO),
            new Currency("XMR", 8, 0, "Monero", CurrencyType.CRYPTO),
            new Currency("USDT", 8, 0, "Tether", CurrencyType.CRYPTO),
            new Currency("XRP", 6, 0, "XRP", CurrencyType.CRYPTO),
            new Currency("XTZ", 6, 0, "Tezos", CurrencyType.CRYPTO),
            new Currency("USDC", 8, 0, "USD Coin", CurrencyType.CRYPTO),
            new Currency("USDC.e", 6, 0, "USD Coin (PoS)", CurrencyType.CRYPTO),
            new Currency("USDG", 8, 0, "Global Dollar", CurrencyType.CRYPTO),
            new Currency("USDP", 8, 0, "Pax Dollar", CurrencyType.CRYPTO),
            new Currency("pUSD", 6, 0, "Polymarket USD", CurrencyType.CRYPTO),
            new Currency("ZEC", 8, 0, "Zcash", CurrencyType.CRYPTO));
    }
}
