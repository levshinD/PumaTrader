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
 * A crypto perpetual futures contract (perpetual swap), linear or inverse, such as Deribit's
 * {@code BTC-PERPETUAL}. Build one with {@link #builder()}.
 */
public final class CryptoPerpetual extends BaseInstrument implements Instrument {

    private final Currency baseCurrency;

    private CryptoPerpetual(Builder b) {
        super(b, null);
        baseCurrency = Builder.required(b.baseCurrency, "baseCurrency");
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A builder holding this instrument's terms, to derive a changed copy. */
    public Builder toBuilder() {
        return copyTo(new Builder()).baseCurrency(baseCurrency);
    }

    @Override
    public AssetClass assetClass() {
        return AssetClass.CRYPTOCURRENCY;
    }

    @Override
    public InstrumentClass instrumentClass() {
        return InstrumentClass.SWAP;
    }

    @Override
    public Optional<String> underlying() {
        return Optional.empty();
    }

    @Override
    public Optional<Currency> baseCurrency() {
        return Optional.of(baseCurrency);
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
        return OptionalLong.empty();
    }

    @Override
    public OptionalLong expirationNs() {
        return OptionalLong.empty();
    }

    /** Equal to another CryptoPerpetual with the same ID, as upstream. */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof CryptoPerpetual that && id().equals(that.id());
    }

    @Override
    public int hashCode() {
        return id().hashCode();
    }

    /** Builds a {@link CryptoPerpetual}. */
    public static final class Builder extends BaseInstrument.Builder<Builder, CryptoPerpetual> {

        @Nullable Currency baseCurrency;

        private Builder() {}

        @Override
        Builder self() {
            return this;
        }

        public Builder baseCurrency(Currency value) {
            baseCurrency = Objects.requireNonNull(value);
            return this;
        }

        @Override
        public CryptoPerpetual build() {
            return new CryptoPerpetual(this);
        }
    }
}
