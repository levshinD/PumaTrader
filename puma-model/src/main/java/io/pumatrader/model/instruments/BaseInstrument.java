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

import io.pumatrader.core.Decimal;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The terms the crypto instruments share, their validation, and their builder. Each subclass
 * defines equality by type and ID, as upstream.
 */
abstract class BaseInstrument {

    private final InstrumentId id;
    private final Symbol rawSymbol;
    private final Currency quoteCurrency;
    private final Currency settlementCurrency;
    private final boolean isInverse;
    private final int pricePrecision;
    private final int sizePrecision;
    private final Price priceIncrement;
    private final Quantity sizeIncrement;
    private final Quantity multiplier;
    private final Quantity lotSize;
    private final @Nullable Quantity maxQuantity;
    private final @Nullable Quantity minQuantity;
    private final @Nullable Money maxNotional;
    private final @Nullable Money minNotional;
    private final @Nullable Price maxPrice;
    private final @Nullable Price minPrice;
    private final Decimal marginInit;
    private final Decimal marginMaint;
    private final long tsEvent;
    private final long tsInit;

    /**
     * Checks the terms as upstream's {@code new_checked} does, in its order: precisions against
     * increments, then that the price increment, the strike (options only), the size increment,
     * the multiplier and the lot size are positive.
     */
    BaseInstrument(Builder<?, ?> b, @Nullable Price strikePrice) {
        id = Builder.required(b.instrumentId, "instrumentId");
        rawSymbol = Builder.required(b.rawSymbol, "rawSymbol");
        quoteCurrency = Builder.required(b.quoteCurrency, "quoteCurrency");
        settlementCurrency = Builder.required(b.settlementCurrency, "settlementCurrency");
        isInverse = Builder.required(b.isInverse, "isInverse");
        pricePrecision = Builder.required(b.pricePrecision, "pricePrecision");
        sizePrecision = Builder.required(b.sizePrecision, "sizePrecision");
        priceIncrement = Builder.required(b.priceIncrement, "priceIncrement");
        sizeIncrement = Builder.required(b.sizeIncrement, "sizeIncrement");
        tsEvent = Builder.required(b.tsEvent, "tsEvent");
        tsInit = Builder.required(b.tsInit, "tsInit");

        InstrumentMath.checkEqualU8(pricePrecision, priceIncrement.precision(),
                "price_precision", "price_increment.precision");
        InstrumentMath.checkEqualU8(sizePrecision, sizeIncrement.precision(),
                "size_precision", "size_increment.precision");
        Price.checkPositive(priceIncrement, "price_increment");
        if (strikePrice != null) {
            Price.checkPositive(strikePrice, "strike_price");
        }
        Quantity.checkPositive(sizeIncrement, "size_increment");
        if (b.multiplier != null) {
            Quantity.checkPositive(b.multiplier, "multiplier");
        }
        if (b.lotSize != null) {
            Quantity.checkPositive(b.lotSize, "lot_size");
        }

        multiplier = b.multiplier != null ? b.multiplier : Quantity.of(1);
        lotSize = b.lotSize != null ? b.lotSize : Quantity.of(1);
        maxQuantity = b.maxQuantity;
        minQuantity = b.minQuantity;
        maxNotional = b.maxNotional;
        minNotional = b.minNotional;
        maxPrice = b.maxPrice;
        minPrice = b.minPrice;
        marginInit = b.marginInit != null ? b.marginInit : Decimal.ZERO;
        marginMaint = b.marginMaint != null ? b.marginMaint : Decimal.ZERO;
    }

    public InstrumentId id() {
        return id;
    }

    public Symbol rawSymbol() {
        return rawSymbol;
    }

    public Currency quoteCurrency() {
        return quoteCurrency;
    }

    public Currency settlementCurrency() {
        return settlementCurrency;
    }

    public boolean isInverse() {
        return isInverse;
    }

    public int pricePrecision() {
        return pricePrecision;
    }

    public int sizePrecision() {
        return sizePrecision;
    }

    public Price priceIncrement() {
        return priceIncrement;
    }

    public Quantity sizeIncrement() {
        return sizeIncrement;
    }

    public Quantity multiplier() {
        return multiplier;
    }

    /** Always present on crypto instruments: 1 unless set. */
    public Optional<Quantity> lotSize() {
        return Optional.of(lotSize);
    }

    public Optional<Quantity> maxQuantity() {
        return Optional.ofNullable(maxQuantity);
    }

    public Optional<Quantity> minQuantity() {
        return Optional.ofNullable(minQuantity);
    }

    public Optional<Money> maxNotional() {
        return Optional.ofNullable(maxNotional);
    }

    public Optional<Money> minNotional() {
        return Optional.ofNullable(minNotional);
    }

    public Optional<Price> maxPrice() {
        return Optional.ofNullable(maxPrice);
    }

    public Optional<Price> minPrice() {
        return Optional.ofNullable(minPrice);
    }

    public Decimal marginInit() {
        return marginInit;
    }

    public Decimal marginMaint() {
        return marginMaint;
    }

    public long tsEvent() {
        return tsEvent;
    }

    public long tsInit() {
        return tsInit;
    }

    /** Copies the shared terms into {@code b}, for {@code toBuilder}. */
    <B extends Builder<B, ?>> B copyTo(B b) {
        b.instrumentId = id;
        b.rawSymbol = rawSymbol;
        b.quoteCurrency = quoteCurrency;
        b.settlementCurrency = settlementCurrency;
        b.isInverse = isInverse;
        b.pricePrecision = pricePrecision;
        b.sizePrecision = sizePrecision;
        b.priceIncrement = priceIncrement;
        b.sizeIncrement = sizeIncrement;
        b.multiplier = multiplier;
        b.lotSize = lotSize;
        b.maxQuantity = maxQuantity;
        b.minQuantity = minQuantity;
        b.maxNotional = maxNotional;
        b.minNotional = minNotional;
        b.maxPrice = maxPrice;
        b.minPrice = minPrice;
        b.marginInit = marginInit;
        b.marginMaint = marginMaint;
        b.tsEvent = tsEvent;
        b.tsInit = tsInit;
        return b;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "(id=" + id + ", raw_symbol=" + rawSymbol
                + ", quote_currency=" + quoteCurrency + ", settlement_currency="
                + settlementCurrency + ", is_inverse=" + isInverse + ", price_increment="
                + priceIncrement + ", size_increment=" + sizeIncrement + ", multiplier="
                + multiplier + ")";
    }

    /**
     * Collects instrument terms; {@code build()} validates them. Setters for optional terms take
     * {@code null} to clear them. Unset required terms make {@code build()} throw {@link
     * IllegalStateException}.
     *
     * @param <B> the concrete builder
     * @param <T> the instrument it builds
     */
    public abstract static class Builder<B extends Builder<B, T>, T extends Instrument> {

        @Nullable InstrumentId instrumentId;
        @Nullable Symbol rawSymbol;
        @Nullable Currency quoteCurrency;
        @Nullable Currency settlementCurrency;
        @Nullable Boolean isInverse;
        @Nullable Integer pricePrecision;
        @Nullable Integer sizePrecision;
        @Nullable Price priceIncrement;
        @Nullable Quantity sizeIncrement;
        @Nullable Quantity multiplier;
        @Nullable Quantity lotSize;
        @Nullable Quantity maxQuantity;
        @Nullable Quantity minQuantity;
        @Nullable Money maxNotional;
        @Nullable Money minNotional;
        @Nullable Price maxPrice;
        @Nullable Price minPrice;
        @Nullable Decimal marginInit;
        @Nullable Decimal marginMaint;
        @Nullable Long tsEvent;
        @Nullable Long tsInit;

        Builder() {}

        abstract B self();

        /**
         * Builds and validates the instrument.
         *
         * @throws IllegalStateException if a required term is unset
         * @throws IllegalArgumentException if a term fails upstream's checks
         */
        public abstract T build();

        static <V> V required(@Nullable V value, String name) {
            if (value == null) {
                throw new IllegalStateException("`" + name + "` is required");
            }
            return value;
        }

        public B instrumentId(InstrumentId value) {
            instrumentId = Objects.requireNonNull(value);
            return self();
        }

        public B rawSymbol(Symbol value) {
            rawSymbol = Objects.requireNonNull(value);
            return self();
        }

        public B quoteCurrency(Currency value) {
            quoteCurrency = Objects.requireNonNull(value);
            return self();
        }

        public B settlementCurrency(Currency value) {
            settlementCurrency = Objects.requireNonNull(value);
            return self();
        }

        public B isInverse(boolean value) {
            isInverse = value;
            return self();
        }

        public B pricePrecision(int value) {
            pricePrecision = value;
            return self();
        }

        public B sizePrecision(int value) {
            sizePrecision = value;
            return self();
        }

        public B priceIncrement(Price value) {
            priceIncrement = Objects.requireNonNull(value);
            return self();
        }

        public B sizeIncrement(Quantity value) {
            sizeIncrement = Objects.requireNonNull(value);
            return self();
        }

        /** The contract multiplier; 1 if unset. */
        public B multiplier(@Nullable Quantity value) {
            multiplier = value;
            return self();
        }

        /** The standard order lot; 1 if unset. */
        public B lotSize(@Nullable Quantity value) {
            lotSize = value;
            return self();
        }

        public B maxQuantity(@Nullable Quantity value) {
            maxQuantity = value;
            return self();
        }

        public B minQuantity(@Nullable Quantity value) {
            minQuantity = value;
            return self();
        }

        public B maxNotional(@Nullable Money value) {
            maxNotional = value;
            return self();
        }

        public B minNotional(@Nullable Money value) {
            minNotional = value;
            return self();
        }

        public B maxPrice(@Nullable Price value) {
            maxPrice = value;
            return self();
        }

        public B minPrice(@Nullable Price value) {
            minPrice = value;
            return self();
        }

        /** The initial margin rate; 0 if unset. */
        public B marginInit(@Nullable Decimal value) {
            marginInit = value;
            return self();
        }

        /** The maintenance margin rate; 0 if unset. */
        public B marginMaint(@Nullable Decimal value) {
            marginMaint = value;
            return self();
        }

        public B tsEvent(long value) {
            tsEvent = value;
            return self();
        }

        public B tsInit(long value) {
            tsInit = value;
            return self();
        }
    }
}
