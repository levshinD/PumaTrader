// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/types\/currency.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.types;

import io.pumatrader.core.Check;
import io.pumatrader.model.enums.CurrencyType;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jspecify.annotations.Nullable;

/**
 * A currency: its code, precision, ISO 4217 number, name and type. Two currencies are equal when
 * their codes are equal, as upstream.
 *
 * <p>A process-wide registry maps codes to currencies. It starts with the currencies the Deribit
 * scope needs and takes more at startup, for example from an instrument list. It is reference
 * data, not trading state: adapters may register currencies from their own threads, so the map is
 * concurrent, and nothing iterates it.
 *
 * @param code the currency code, such as {@code BTC}
 * @param precision the number of decimal places, 0 to 9
 * @param iso4217 the ISO 4217 numeric code, or 0 when there is none
 * @param name the full name
 * @param currencyType the type of currency
 */
public record Currency(String code, byte precision, int iso4217, String name,
        CurrencyType currencyType) {

    // The registry comes first: the constants below are read from it, in textual order.
    private static final ConcurrentMap<String, Currency> REGISTRY = new ConcurrentHashMap<>();

    static {
        for (Currency currency : Currencies.builtIn()) {
            REGISTRY.put(currency.code, currency);
        }
    }

    /** United States dollar. */
    public static final Currency USD = builtIn("USD");
    /** Euro. */
    public static final Currency EUR = builtIn("EUR");
    /** Bitcoin. */
    public static final Currency BTC = builtIn("BTC");
    /** Ethereum. */
    public static final Currency ETH = builtIn("ETH");
    /** Solana. */
    public static final Currency SOL = builtIn("SOL");
    /** Tether. Upstream gives it 8 decimals, not its on-chain 6. */
    public static final Currency USDT = builtIn("USDT");
    /** USD Coin. Upstream gives it 8 decimals, not its on-chain 6. */
    public static final Currency USDC = builtIn("USDC");

    private static Currency builtIn(String code) {
        Currency currency = REGISTRY.get(code);
        if (currency == null) {
            throw new IllegalStateException("No built-in currency " + code);
        }
        return currency;
    }

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the code is empty or all whitespace, the name is empty,
     *     the precision is not 0 to 9, or the ISO number is not 0 to 65535
     */
    public Currency {
        Check.validStringUtf8(code, "code");
        Check.nonEmptyString(name, "name");
        FixedPoint.checkFixedPrecision(precision);
        Check.inRangeInclusive(iso4217, 0, 0xFFFF, "iso4217");
    }

    /** Creates a currency, taking the precision as an {@code int}. */
    public Currency(String code, int precision, int iso4217, String name, CurrencyType currencyType) {
        this(code, checkedPrecision(precision), iso4217, name, currencyType);
    }

    private static byte checkedPrecision(int precision) {
        FixedPoint.checkFixedPrecision(precision);
        return (byte) precision;
    }

    /**
     * Adds a currency to the registry. An existing code is kept unless {@code overwrite} is set.
     */
    public static void register(Currency currency, boolean overwrite) {
        if (overwrite) {
            REGISTRY.put(currency.code, currency);
        } else {
            REGISTRY.putIfAbsent(currency.code, currency);
        }
    }

    /** The registered currency for {@code code}, if any ({@code try_from_str}). */
    public static Optional<Currency> tryFromCode(String code) {
        return Optional.ofNullable(REGISTRY.get(code));
    }

    /**
     * The registered currency for {@code code} ({@code FromStr}).
     *
     * @throws IllegalArgumentException with upstream's message if the code is not registered
     */
    public static Currency fromCode(String code) {
        Currency currency = REGISTRY.get(code);
        if (currency == null) {
            throw new IllegalArgumentException("Unknown currency: " + code);
        }
        return currency;
    }

    /** Whether the registered currency {@code code} is fiat; throws if unknown. */
    public static boolean isFiat(String code) {
        return fromCode(code).currencyType == CurrencyType.FIAT;
    }

    /** Whether the registered currency {@code code} is a cryptocurrency; throws if unknown. */
    public static boolean isCrypto(String code) {
        return fromCode(code).currencyType == CurrencyType.CRYPTO;
    }

    /** Whether the registered currency {@code code} is commodity-backed; throws if unknown. */
    public static boolean isCommodityBacked(String code) {
        return fromCode(code).currencyType == CurrencyType.COMMODITY_BACKED;
    }

    /**
     * The registered currency for {@code code}, or a new cryptocurrency with 8 decimals, which is
     * registered and returned ({@code get_or_create_crypto}).
     */
    public static Currency getOrCreateCrypto(String code) {
        Currency existing = REGISTRY.get(code);
        if (existing != null) {
            return existing;
        }
        Currency created = new Currency(code, 8, 0, code, CurrencyType.CRYPTO);
        Currency raced = REGISTRY.putIfAbsent(code, created);
        return raced != null ? raced : created;
    }

    /**
     * As {@link #getOrCreateCrypto} after trimming the code; a blank code gives {@link #USDT}, as
     * upstream does ({@code get_or_create_crypto_with_context}). Upstream also logs a warning
     * naming the context; logging comes with {@code puma-common}.
     */
    public static Currency getOrCreateCryptoWithContext(String code, @Nullable String context) {
        String trimmed = trimRust(code);
        if (trimmed.isEmpty()) {
            return USDT;
        }
        return getOrCreateCrypto(trimmed);
    }

    /** Rust's {@code str::trim}: strips Unicode White_Space from both ends. */
    private static String trimRust(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && Check.isWhitespace(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start && Check.isWhitespace(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Currency currency && code.equals(currency.code);
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }

    /** The code, as upstream's {@code Display}. */
    @Override
    public String toString() {
        return code;
    }

    /** Upstream's {@code Debug} form. */
    public String toDebugString() {
        return "Currency(code='" + code + "', precision=" + precision + ", iso4217=" + iso4217
                + ", name='" + name + "', currency_type=" + currencyType + ")";
    }
}
