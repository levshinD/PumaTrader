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

import io.pumatrader.model.enums.AssetClass;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * A dated crypto futures contract, linear or inverse, such as Deribit's {@code BTC-27JUN25}. Its
 * underlying currency is also its base currency. Build one with {@link #builder()}.
 */
public final class CryptoFuture extends BaseInstrument implements Instrument {

    private final Currency underlying;
    private final long activationNs;
    private final long expirationNs;

    private CryptoFuture(Builder b) {
        super(b, null);
        underlying = Builder.required(b.underlying, "underlying");
        activationNs = Builder.required(b.activationNs, "activationNs");
        expirationNs = Builder.required(b.expirationNs, "expirationNs");
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A builder holding this instrument's terms, to derive a changed copy. */
    public Builder toBuilder() {
        return copyTo(new Builder())
                .underlying(underlying)
                .activationNs(activationNs)
                .expirationNs(expirationNs);
    }

    /** The underlying currency. */
    public Currency underlyingCurrency() {
        return underlying;
    }

    @Override
    public AssetClass assetClass() {
        return AssetClass.CRYPTOCURRENCY;
    }

    @Override
    public InstrumentClass instrumentClass() {
        return InstrumentClass.FUTURE;
    }

    @Override
    public Optional<String> underlying() {
        return Optional.of(underlying.code());
    }

    @Override
    public Optional<Currency> baseCurrency() {
        return Optional.of(underlying);
    }

    @Override
    public Optional<OptionKind> optionKind() {
        return Optional.empty();
    }

    @Override
    public Optional<Price> strikePrice() {
        return Optional.empty();
    }

    @Override
    public OptionalLong activationNs() {
        return OptionalLong.of(activationNs);
    }

    @Override
    public OptionalLong expirationNs() {
        return OptionalLong.of(expirationNs);
    }

    /** Equal to another CryptoFuture with the same ID, as upstream. */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof CryptoFuture that && id().equals(that.id());
    }

    @Override
    public int hashCode() {
        return id().hashCode();
    }

    /** Builds a {@link CryptoFuture}. */
    public static final class Builder extends BaseInstrument.Builder<Builder, CryptoFuture> {

        @Nullable Currency underlying;
        @Nullable Long activationNs;
        @Nullable Long expirationNs;

        private Builder() {}

        @Override
        Builder self() {
            return this;
        }

        public Builder underlying(Currency value) {
            underlying = Objects.requireNonNull(value);
            return this;
        }

        public Builder activationNs(long value) {
            activationNs = value;
            return this;
        }

        public Builder expirationNs(long value) {
            expirationNs = value;
            return this;
        }

        @Override
        public CryptoFuture build() {
            return new CryptoFuture(this);
        }
    }
}
