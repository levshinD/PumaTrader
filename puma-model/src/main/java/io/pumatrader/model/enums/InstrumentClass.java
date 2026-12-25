// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import java.util.Optional;

/**
 * The instrument class.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum InstrumentClass {
    /**
     * A spot market instrument class. The current market price of an instrument that is bought or
     * sold for immediate delivery and payment.
     */
    SPOT(1),
    /**
     * A swap instrument class. A derivative contract through which two parties exchange the cash
     * flows or liabilities from two different financial instruments.
     */
    SWAP(2),
    /**
     * A futures contract instrument class. A legal agreement to buy or sell an asset at a
     * predetermined price at a specified time in the future.
     */
    FUTURE(3),
    /**
     * A futures spread instrument class. A strategy involving the use of futures contracts to take
     * advantage of price differentials between different contract months, underlying assets, or
     * marketplaces.
     */
    FUTURES_SPREAD(4),
    /**
     * A forward derivative instrument class. A customized contract between two parties to buy or
     * sell an asset at a specified price on a future date.
     */
    FORWARD(5),
    /**
     * A contract-for-difference (CFD) instrument class. A contract between an investor and a CFD
     * provider to exchange the difference in the value of a financial product between the time the
     * contract opens and closes.
     */
    CFD(6),
    /**
     * A bond instrument class. A type of debt investment where an investor loans money to an entity
     * (typically corporate or governmental) which borrows the funds for a defined period of time at
     * a variable or fixed interest rate.
     */
    BOND(7),
    /**
     * An option contract instrument class. A type of derivative that gives the holder the right,
     * but not the obligation, to buy or sell an underlying asset at a predetermined price before or
     * at a certain future date.
     */
    OPTION(8),
    /**
     * An option spread instrument class. A strategy involving the purchase and/or sale of multiple
     * option contracts on the same underlying asset with different strike prices or expiration
     * dates to hedge risk or speculate on price movements.
     */
    OPTION_SPREAD(9),
    /**
     * A warrant instrument class. A derivative that gives the holder the right, but not the
     * obligation, to buy or sell a security - most commonly an equity - at a certain price before
     * expiration.
     */
    WARRANT(10),
    /**
     * A sports betting instrument class. A financialized derivative that allows wagering on the
     * outcome of sports events using structured contracts or prediction markets.
     */
    SPORTS_BETTING(11),
    /**
     * A binary option instrument class. A type of derivative where the payoff is either a fixed
     * monetary amount or nothing, depending on whether the price of an underlying asset is above or
     * below a predetermined level at expiration.
     */
    BINARY_OPTION(12);

    private final int value;

    InstrumentClass(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<InstrumentClass> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, InstrumentClass::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static InstrumentClass parse(String value) {
        return EnumStrings.parse(values(), value);
    }

    /** Whether instruments of this class expire. */
    public boolean hasExpiration() {
        return switch (this) {
            case FUTURE, FUTURES_SPREAD, OPTION, OPTION_SPREAD -> true;
            default -> false;
        };
    }

    /** Whether prices of this class may be negative. */
    public boolean allowsNegativePrice() {
        return switch (this) {
            case FUTURE, OPTION, FUTURES_SPREAD, OPTION_SPREAD -> true;
            default -> false;
        };
    }

    /** Whether the price is a premium (options, warrants), not the underlying's price. */
    public boolean isPremiumBased() {
        return switch (this) {
            case OPTION, OPTION_SPREAD, BINARY_OPTION, WARRANT -> true;
            default -> false;
        };
    }

    /** Whether notional is quantity divided by price: inverse instruments not priced by premium. */
    public boolean dividesNotionalByPrice(boolean isInverse) {
        return isInverse && !isPremiumBased();
    }

    /**
     * The class for a parent-symbol suffix: {@code FUT}/{@code FUTURE} or {@code OPT}/{@code
     * OPTION}.
     */
    public static Optional<InstrumentClass> fromParentSuffix(String suffix) {
        return switch (suffix) {
            case "FUT", "FUTURE" -> Optional.of(FUTURE);
            case "OPT", "OPTION" -> Optional.of(OPTION);
            default -> Optional.empty();
        };
    }

    /** The parent-symbol suffix, {@code FUT} or {@code OPT}, for futures and options. */
    public Optional<String> parentSuffix() {
        return switch (this) {
            case FUTURE -> Optional.of("FUT");
            case OPTION -> Optional.of("OPT");
            default -> Optional.empty();
        };
    }
}
