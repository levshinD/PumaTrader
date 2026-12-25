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

import io.pumatrader.core.Check;
import io.pumatrader.core.Decimal;
import io.pumatrader.core.Decimal.RoundingStrategy;
import io.pumatrader.model.enums.AssetClass;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * A tradable instrument: its identity, currencies, price and size grid, limits and margin rates,
 * with upstream's {@code Instrument} trait operations as default methods.
 *
 * <p>The hierarchy is sealed. It holds the Deribit instruments of the first scope; the combo
 * instruments ({@code CryptoOptionSpread}, {@code CryptoFuturesSpread}) are added to it later.
 * Instruments are immutable, and two instruments of the same type are equal when their IDs are.
 *
 * <p>Upstream's paired {@code try_x} and {@code x} methods are one method here, which throws
 * {@link IllegalArgumentException} (or {@link ArithmeticException} on overflow) where {@code
 * try_x} returns an error.
 */
public sealed interface Instrument permits CryptoPerpetual, CryptoFuture, CryptoOption {

    // ---------------------------------------------------------------------------------------------
    // Identity and terms
    // ---------------------------------------------------------------------------------------------

    InstrumentId id();

    /** The venue's own symbol. */
    Symbol rawSymbol();

    AssetClass assetClass();

    InstrumentClass instrumentClass();

    /** The underlying's code, if the instrument has an underlying. */
    Optional<String> underlying();

    Optional<Currency> baseCurrency();

    Currency quoteCurrency();

    Currency settlementCurrency();

    boolean isInverse();

    Optional<OptionKind> optionKind();

    Optional<Price> strikePrice();

    default Optional<Currency> strikeCurrency() {
        return Optional.empty();
    }

    OptionalLong activationNs();

    OptionalLong expirationNs();

    /** Nanoseconds since the Unix epoch when the instrument's data changed at the venue. */
    long tsEvent();

    /** Nanoseconds since the Unix epoch when this object was created. */
    long tsInit();

    // ---------------------------------------------------------------------------------------------
    // Grid, limits and margins
    // ---------------------------------------------------------------------------------------------

    int pricePrecision();

    int sizePrecision();

    Price priceIncrement();

    Quantity sizeIncrement();

    Quantity multiplier();

    Optional<Quantity> lotSize();

    Optional<Quantity> maxQuantity();

    Optional<Quantity> minQuantity();

    Optional<Money> maxNotional();

    Optional<Money> minNotional();

    Optional<Price> maxPrice();

    Optional<Price> minPrice();

    default Decimal marginInit() {
        return Decimal.ZERO;
    }

    default Decimal marginMaint() {
        return Decimal.ZERO;
    }

    /**
     * The precision of the price increment without trailing zeros: 2 for {@code 0.01} and {@code
     * 0.010}.
     */
    default int minPriceIncrementPrecision() {
        return priceIncrement().minIncrementPrecision();
    }

    /** The precision of the size increment without trailing zeros. */
    default int minSizeIncrementPrecision() {
        return sizeIncrement().minIncrementPrecision();
    }

    // ---------------------------------------------------------------------------------------------
    // Derived terms
    // ---------------------------------------------------------------------------------------------

    /**
     * The currency notional and cost are counted in: the base currency when inverse, the
     * settlement currency when quanto, the quote currency otherwise.
     */
    default Currency costCurrency() {
        if (isInverse()) {
            return baseCurrency().orElseThrow(
                    () -> new IllegalStateException("inverse instrument without base_currency"));
        }
        return isQuanto() ? settlementCurrency() : quoteCurrency();
    }

    /**
     * Whether the instrument settles in a currency other than its base and quote. USD and the USD
     * stablecoins count as one currency here, so a USD contract settled in USDT is not quanto.
     */
    default boolean isQuanto() {
        Optional<Currency> base = baseCurrency();
        return base.isPresent()
                && !settlementCurrency().equals(base.get())
                && !InstrumentMath.equivalentForQuanto(settlementCurrency(), quoteCurrency());
    }

    default boolean hasExpiration() {
        return instrumentClass().hasExpiration();
    }

    /**
     * Whether prices may be negative. Inverse valuation divides by price, so it requires a positive
     * one.
     */
    default boolean allowsNegativePrice() {
        InstrumentClass instrumentClass = instrumentClass();
        return instrumentClass.allowsNegativePrice()
                && !instrumentClass.dividesNotionalByPrice(isInverse());
    }

    // ---------------------------------------------------------------------------------------------
    // Prices and quantities
    // ---------------------------------------------------------------------------------------------

    /**
     * A price on this instrument: {@code value} rounded half to even to {@link
     * #minPriceIncrementPrecision}, at {@link #pricePrecision}. It is not snapped to the increment
     * grid, as upstream.
     *
     * @throws IllegalArgumentException if the result is out of range
     */
    default Price makePrice(Decimal value) {
        Decimal rounded = value.roundDp(
                minPriceIncrementPrecision(), RoundingStrategy.MIDPOINT_NEAREST_EVEN);
        return Price.fromDecimalDp(rounded, pricePrecision());
    }

    /**
     * {@link #makePrice(Decimal)} on the decimal that the {@code double}'s shortest text gives.
     *
     * @throws IllegalArgumentException if {@code value} is not finite or not representable, or the
     *     result is out of range
     */
    default Price makePrice(double value) {
        return makePrice(InstrumentMath.parseF64(value, "make_price"));
    }

    /** {@link #makeQty(Decimal, boolean)} rounding half to even. */
    default Quantity makeQty(Decimal value) {
        return makeQty(value, false);
    }

    /**
     * A quantity on this instrument: {@code value} rounded to {@link #minSizeIncrementPrecision},
     * towards zero if {@code roundDown}, else half to even, at {@link #sizePrecision}.
     *
     * @throws IllegalArgumentException if a positive value rounds to zero, or the result is
     *     negative or out of range
     */
    default Quantity makeQty(Decimal value, boolean roundDown) {
        RoundingStrategy strategy = roundDown
                ? RoundingStrategy.TO_ZERO
                : RoundingStrategy.MIDPOINT_NEAREST_EVEN;
        Decimal rounded = value.roundDp(minSizeIncrementPrecision(), strategy);
        if (value.signum() > 0 && rounded.isZero()) {
            throw new IllegalArgumentException("value rounded to zero for quantity");
        }
        return Quantity.fromDecimalDp(rounded, sizePrecision());
    }

    /** {@link #makeQty(double, boolean)} rounding half to even. */
    default Quantity makeQty(double value) {
        return makeQty(value, false);
    }

    /**
     * {@link #makeQty(Decimal, boolean)} on the decimal that the {@code double}'s shortest text
     * gives.
     *
     * @throws IllegalArgumentException as {@link #makeQty(Decimal, boolean)}, or if {@code value}
     *     is not finite or not representable
     */
    default Quantity makeQty(double value, boolean roundDown) {
        return makeQty(InstrumentMath.parseF64(value, "make_qty"), roundDown);
    }

    /**
     * {@code price} restated at {@link #pricePrecision}, if it needs no rounding and lies on the
     * increment grid. The raw value is unchanged.
     *
     * @throws IllegalArgumentException for a sentinel, or a price off the precision or the grid
     */
    default Price normalizePrice(Price price) {
        if (price.isError()) {
            throw new IllegalArgumentException("invalid `Price` for 'price', was PRICE_ERROR");
        }
        if (price.isUndefined()) {
            throw new IllegalArgumentException("invalid `Price` for 'price', was PRICE_UNDEF");
        }
        // Upstream also rejects raw values at a different scale; every precision here is at most
        // 9, so the scales always match.
        int precision = pricePrecision();
        Price increment = priceIncrement();
        if (price.raw() % InstrumentMath.rawScale(precision) != 0) {
            throw new IllegalArgumentException(
                    "`price` requires rounding to instrument price precision " + precision
                            + ", was " + price);
        }
        long incrementRaw = Math.abs(increment.raw());
        if (incrementRaw != 0 && price.raw() % incrementRaw != 0) {
            throw new IllegalArgumentException(
                    "`price` is not aligned to price increment " + increment + ", was " + price);
        }
        return Price.fromRaw(price.raw(), precision);
    }

    /**
     * {@code quantity} restated at {@link #sizePrecision}, if it needs no rounding and lies on the
     * increment grid. The raw value is unchanged.
     *
     * @throws IllegalArgumentException for the undefined sentinel, or a quantity off the precision
     *     or the grid
     */
    default Quantity normalizeQty(Quantity quantity) {
        if (quantity.isUndefined()) {
            throw new IllegalArgumentException(
                    "invalid `Quantity` for 'quantity', was QUANTITY_UNDEF");
        }
        int precision = sizePrecision();
        Quantity increment = sizeIncrement();
        if (quantity.raw() % InstrumentMath.rawScale(precision) != 0) {
            throw new IllegalArgumentException(
                    "`quantity` requires rounding to instrument size precision " + precision
                            + ", was " + quantity);
        }
        if (increment.nonZero() && quantity.raw() % increment.raw() != 0) {
            throw new IllegalArgumentException("`quantity` is not aligned to size increment "
                    + increment + ", was " + quantity);
        }
        return Quantity.fromRaw(quantity.raw(), precision);
    }

    // ---------------------------------------------------------------------------------------------
    // Valuation
    // ---------------------------------------------------------------------------------------------

    /**
     * The base quantity for a quote quantity: {@code quantity / lastPrice}, rounded half to even
     * to {@link #minSizeIncrementPrecision}, at {@link #sizePrecision}.
     *
     * @throws IllegalArgumentException if {@code lastPrice} is zero or the result is out of range
     * @throws ArithmeticException if the division overflows
     */
    default Quantity calculateBaseQuantity(Quantity quantity, Price lastPrice) {
        Decimal lastPx = lastPrice.asDecimal();
        if (lastPx.isZero()) {
            throw new IllegalArgumentException(
                    "`last_price` was zero when calculating base quantity");
        }
        Decimal value = quantity.asDecimal().checkedDivide(lastPx);
        if (value == null) {
            throw new ArithmeticException("Base quantity exceeds Decimal bounds");
        }
        Decimal rounded = value.roundDp(
                minSizeIncrementPrecision(), RoundingStrategy.MIDPOINT_NEAREST_EVEN);
        return Quantity.fromDecimalDp(rounded, sizePrecision());
    }

    /**
     * {@link #calculateNotionalValue(Quantity, Price, boolean)} in the base currency when inverse.
     */
    default Money calculateNotionalValue(Quantity quantity, Price price) {
        return calculateNotionalValue(quantity, price, false);
    }

    /**
     * The notional value of {@code quantity} at {@code price}, computed in {@link Decimal} and
     * rounded half to even to the currency's precision:
     *
     * <ul>
     *   <li>inverse with {@code useQuoteForInverse}: the quantity itself, in the quote currency;
     *   <li>inverse and not premium-based: {@code quantity × multiplier ÷ price}, in the base
     *       currency;
     *   <li>otherwise {@code quantity × multiplier × price}, in the settlement currency when quanto
     *       and the quote currency when not. Options are premium-based, so an inverse option's
     *       premium is multiplied too, and counted in the base currency.
     * </ul>
     *
     * @throws IllegalArgumentException if inverse valuation gets a price that is not positive, or
     *     the result is out of the money range
     * @throws ArithmeticException if the calculation overflows
     */
    default Money calculateNotionalValue(
            Quantity quantity, Price price, boolean useQuoteForInverse) {
        Currency currency;
        if (isInverse()) {
            currency = useQuoteForInverse
                    ? quoteCurrency()
                    : baseCurrency().orElseThrow(() -> new IllegalArgumentException(
                            "inverse instrument " + id() + " has no base currency"));
        } else {
            currency = isQuanto() ? settlementCurrency() : quoteCurrency();
        }
        return InstrumentMath.notionalValue(quantity, price, multiplier(), instrumentClass(),
                isInverse(), useQuoteForInverse, currency);
    }

    // ---------------------------------------------------------------------------------------------
    // Tick navigation
    // ---------------------------------------------------------------------------------------------

    /**
     * The bid price {@code n} increments below {@code value} floored to the increment grid, or
     * empty if {@code n} is negative, {@code value} is not representable, or the price falls
     * outside the instrument's price range.
     *
     * @throws ArithmeticException if the decimal arithmetic overflows, as upstream panics
     */
    default Optional<Price> nextBidPrice(double value, int n) {
        return InstrumentMath.nextPriceFromDouble(this, value, n, OrderSide.BUY);
    }

    /**
     * The ask price {@code n} increments above {@code value} ceiled to the increment grid, or empty
     * as for {@link #nextBidPrice}.
     *
     * @throws ArithmeticException if the decimal arithmetic overflows, as upstream panics
     */
    default Optional<Price> nextAskPrice(double value, int n) {
        return InstrumentMath.nextPriceFromDouble(this, value, n, OrderSide.SELL);
    }

    /**
     * The price {@code n} increments from {@code value}: for {@link OrderSide#BUY} down from {@code
     * value} floored to the grid, for {@link OrderSide#SELL} up from it ceiled. The value is first
     * rounded to 9 decimals in the same direction. Empty if {@code n} is negative, the arithmetic
     * overflows, or the price falls outside the price range.
     */
    default Optional<Price> nextPrice(OrderSide side, Decimal value, int n) {
        Price price = InstrumentMath.nextPriceOnIncrement(
                side, value, n, priceIncrement(), pricePrecision());
        return price == null ? Optional.empty() : InstrumentMath.withinLimits(this, price);
    }

    /**
     * Up to {@code n} bid prices from {@link #nextBidPrice} at offsets 0, 1, 2 and on, stopping at
     * the first gap.
     */
    default List<Price> nextBidPrices(double value, int n) {
        List<Price> prices = new ArrayList<>(Math.max(n, 0));
        for (int i = 0; i < n; i++) {
            Optional<Price> price = nextBidPrice(value, i);
            if (price.isEmpty()) {
                break;
            }
            prices.add(price.get());
        }
        return prices;
    }

    /**
     * Up to {@code n} ask prices from {@link #nextAskPrice} at offsets 0, 1, 2 and on, stopping at
     * the first gap.
     */
    default List<Price> nextAskPrices(double value, int n) {
        List<Price> prices = new ArrayList<>(Math.max(n, 0));
        for (int i = 0; i < n; i++) {
            Optional<Price> price = nextAskPrice(value, i);
            if (price.isEmpty()) {
                break;
            }
            prices.add(price.get());
        }
        return prices;
    }

    // ---------------------------------------------------------------------------------------------
    // Validation
    // ---------------------------------------------------------------------------------------------

    /**
     * Upstream's {@code validate_instrument_common}: checks a full set of instrument terms. The
     * instrument constructors do not call it, as upstream; their own checks are narrower.
     *
     * @throws IllegalArgumentException with upstream's message at the first failing check
     */
    static void validateCommon(int pricePrecision, int sizePrecision, Quantity sizeIncrement,
            Quantity multiplier, Decimal marginInit, Decimal marginMaint,
            @Nullable Price priceIncrement, @Nullable Quantity lotSize,
            @Nullable Quantity maxQuantity, @Nullable Quantity minQuantity,
            @Nullable Money maxNotional, @Nullable Money minNotional,
            @Nullable Price maxPrice, @Nullable Price minPrice) {
        Quantity.checkPositive(sizeIncrement, "size_increment");
        InstrumentMath.checkEqualU8(sizeIncrement.precision(), sizePrecision,
                "size_increment.precision", "size_precision");
        Quantity.checkPositive(multiplier, "multiplier");
        Check.positive(marginInit, "margin_init");
        Check.positive(marginMaint, "margin_maint");
        if (priceIncrement != null) {
            Price.checkPositive(priceIncrement, "price_increment");
            InstrumentMath.checkEqualU8(priceIncrement.precision(), pricePrecision,
                    "price_increment.precision", "price_precision");
        }
        if (lotSize != null) {
            Quantity.checkPositive(lotSize, "lot_size");
        }
        if (maxQuantity != null) {
            Quantity.checkPositive(maxQuantity, "max_quantity");
        }
        if (minQuantity != null) {
            Quantity.checkPositive(minQuantity, "min_quantity");
        }
        if (maxNotional != null) {
            Money.checkPositive(maxNotional, "max_notional");
        }
        if (minNotional != null) {
            Money.checkPositive(minNotional, "min_notional");
        }
        if (maxPrice != null) {
            Price.checkPositive(maxPrice, "max_price");
            InstrumentMath.checkEqualU8(maxPrice.precision(), pricePrecision,
                    "max_price.precision", "price_precision");
        }
        if (minPrice != null) {
            Price.checkPositive(minPrice, "min_price");
            InstrumentMath.checkEqualU8(minPrice.precision(), pricePrecision,
                    "min_price.precision", "price_precision");
        }
        if (minPrice != null && maxPrice != null) {
            Check.predicateTrue(minPrice.compareTo(maxPrice) <= 0, "min_price exceeds max_price");
        }
    }
}
