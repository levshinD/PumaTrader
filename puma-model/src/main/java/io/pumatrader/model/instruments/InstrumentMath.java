// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/instruments/mod.rs @ 3bc9d273
//               nautilus_trader/crates/model/src/instruments/tick_scheme.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.instruments;

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.Decimal.RoundingStrategy;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** The arithmetic behind {@link Instrument}'s default methods. */
final class InstrumentMath {

    /** Fixed-point decimals of a raw value. */
    private static final int FIXED_PRECISION = 9;

    private static final long[] POWERS_OF_TEN = {
        1L, 10L, 100L, 1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
        1_000_000_000L,
    };

    /** Currencies that count as USD when deciding whether an instrument is quanto. */
    private static final Set<String> USD_EQUIVALENTS = Set.of(
            "BUSD", "FDUSD", "pUSD", "TUSD", "USD", "USDC", "USDC.e", "USDP", "USDT");

    private InstrumentMath() {}

    static boolean equivalentForQuanto(Currency left, Currency right) {
        return left.equals(right)
                || (USD_EQUIVALENTS.contains(left.code())
                        && USD_EQUIVALENTS.contains(right.code()));
    }

    /** {@code 10^(9 - precision)}: the raw step of one unit in the last decimal at a precision. */
    static long rawScale(int precision) {
        return POWERS_OF_TEN[FIXED_PRECISION - Math.min(precision, FIXED_PRECISION)];
    }

    /** {@code check_equal_u8}, with upstream's message. */
    static void checkEqualU8(int lhs, int rhs, String lhsParam, String rhsParam) {
        if (lhs != rhs) {
            throw new IllegalArgumentException("'" + lhsParam + "' u8 of " + lhs
                    + " was not equal to '" + rhsParam + "' u8 of " + rhs);
        }
    }

    /**
     * The decimal that Rust's {@code Decimal::from_str(&value.to_string())} gives for a {@code
     * double}: the shortest text that round-trips, with no exponent.
     *
     * <p>One difference: {@code rust_decimal} rounds text with more than 28 decimals, but {@link
     * Decimal#parse} rejects it, so magnitudes below about {@code 1e-12} with many significant
     * digits are refused here. Instrument prices and sizes never get there.
     *
     * @throws IllegalArgumentException with upstream's message if the text is not a valid decimal
     */
    static Decimal parseF64(double value, String operation) {
        String text = Check.f64(value);
        try {
            return Decimal.parse(text);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalArgumentException(
                    "invalid `value` for " + operation + ", was " + text, e);
        }
    }

    /** {@code try_notional_value}. */
    static Money notionalValue(Quantity quantity, Price price, Quantity multiplier,
            InstrumentClass instrumentClass, boolean isInverse, boolean useQuoteForInverse,
            Currency currency) {
        @Nullable Decimal amount;
        if (isInverse && useQuoteForInverse) {
            amount = quantity.asDecimal();
        } else if (instrumentClass.dividesNotionalByPrice(isInverse)) {
            Check.predicateTrue(price.isPositive(),
                    "price must be positive for inverse notional valuation");
            Decimal product = quantity.asDecimal().checkedMultiply(multiplier.asDecimal());
            amount = product == null ? null : product.checkedDivide(price.asDecimal());
            if (amount == null) {
                throw new ArithmeticException("inverse notional calculation overflow");
            }
        } else {
            Decimal product = quantity.asDecimal().checkedMultiply(multiplier.asDecimal());
            amount = product == null ? null : product.checkedMultiply(price.asDecimal());
            if (amount == null) {
                throw new ArithmeticException("notional calculation overflow");
            }
        }
        return Money.fromDecimal(amount, currency);
    }

    /**
     * Upstream's {@code next_bid_price} and {@code next_ask_price} without a tick scheme: floor
     * (bid) or ceil (ask) {@code value / increment}, step {@code n} increments, and convert at the
     * price precision.
     */
    static Optional<Price> nextPriceFromDouble(Instrument instrument, double value, int n,
            OrderSide side) {
        if (n < 0) {
            return Optional.empty();
        }
        Decimal decimal;
        try {
            decimal = Decimal.parse(Check.f64(value));
        } catch (IllegalArgumentException | ArithmeticException e) {
            return Optional.empty();
        }
        Decimal increment = instrument.priceIncrement().asDecimal();
        if (increment.isZero()) {
            return Optional.empty();
        }
        Decimal steps = decimal.divide(increment);
        Decimal offset = Decimal.of(n).multiply(increment);
        Decimal result = side == OrderSide.BUY
                ? steps.roundDp(0, RoundingStrategy.TO_NEGATIVE_INFINITY).multiply(increment)
                        .subtract(offset)
                : steps.roundDp(0, RoundingStrategy.TO_POSITIVE_INFINITY).multiply(increment)
                        .add(offset);
        Price price;
        try {
            price = Price.fromDecimalDp(result, instrument.pricePrecision());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return withinLimits(instrument, price);
    }

    /**
     * {@code next_price_on_increment}: the price {@code n} increments from {@code value} on the
     * raw grid, or {@code null} if out of range or on overflow.
     */
    static @Nullable Price nextPriceOnIncrement(OrderSide side, Decimal value, int n,
            Price increment, int precision) {
        if (n < 0) {
            return null;
        }
        long tick = increment.raw();
        if (increment.precision() != precision || tick <= 0) {
            return null;
        }
        Decimal rounded = value.roundDp(FIXED_PRECISION, side == OrderSide.BUY
                ? RoundingStrategy.TO_NEGATIVE_INFINITY
                : RoundingStrategy.TO_POSITIVE_INFINITY);
        try {
            long raw = Math.multiplyExact(
                    rounded.unscaledValueExact(), POWERS_OF_TEN[FIXED_PRECISION - rounded.scale()]);
            long floor = Math.floorDiv(raw, tick);
            long index = side == OrderSide.BUY
                    ? Math.subtractExact(floor, n)
                    : Math.addExact(Math.addExact(floor, Math.floorMod(raw, tick) != 0 ? 1 : 0), n);
            long result = Math.multiplyExact(index, tick);
            if (result < Price.RAW_MIN || result > Price.RAW_MAX) {
                return null;
            }
            return new Price(result, (byte) precision);
        } catch (ArithmeticException overflow) {
            return null;
        }
    }

    /** {@code price}, unless it falls outside the instrument's minimum or maximum price. */
    static Optional<Price> withinLimits(Instrument instrument, Price price) {
        if (instrument.minPrice().filter(min -> price.compareTo(min) < 0).isPresent()
                || instrument.maxPrice().filter(max -> price.compareTo(max) > 0).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(price);
    }
}
