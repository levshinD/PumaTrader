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

import io.pumatrader.model.enums.AssetClass;
import io.pumatrader.model.enums.ExerciseStyle;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.enums.OptionPremiumStyle;
import io.pumatrader.model.enums.SettlementType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Price;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/**
 * A crypto option, such as Deribit's {@code BTC-13JAN23-16000-P}. Its underlying currency is also
 * its base currency. The premium style, exercise style and settlement type are optional terms
 * that do not affect equality. Build one with {@link #builder()}.
 */
public final class CryptoOption extends BaseInstrument implements Instrument {

    private final Currency underlying;
    private final @Nullable InstrumentId underlyingInstrumentId;
    private final OptionKind optionKind;
    private final Price strikePrice;
    private final Currency strikeCurrency;
    private final @Nullable OptionPremiumStyle premiumStyle;
    private final @Nullable ExerciseStyle exerciseStyle;
    private final @Nullable SettlementType settlementType;
    private final long activationNs;
    private final long expirationNs;

    private CryptoOption(Builder b) {
        super(b, Builder.required(b.strikePrice, "strikePrice"));
        underlying = Builder.required(b.underlying, "underlying");
        underlyingInstrumentId = b.underlyingInstrumentId;
        optionKind = Builder.required(b.optionKind, "optionKind");
        strikePrice = Builder.required(b.strikePrice, "strikePrice");
        strikeCurrency = Builder.required(b.strikeCurrency, "strikeCurrency");
        premiumStyle = b.premiumStyle;
        exerciseStyle = b.exerciseStyle;
        settlementType = b.settlementType;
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
                .underlyingInstrumentId(underlyingInstrumentId)
                .optionKind(optionKind)
                .strikePrice(strikePrice)
                .strikeCurrency(strikeCurrency)
                .premiumStyle(premiumStyle)
                .exerciseStyle(exerciseStyle)
                .settlementType(settlementType)
                .activationNs(activationNs)
                .expirationNs(expirationNs);
    }

    /** The underlying currency. */
    public Currency underlyingCurrency() {
        return underlying;
    }

    /** The instrument the option is written on, if known. */
    public Optional<InstrumentId> underlyingInstrumentId() {
        return Optional.ofNullable(underlyingInstrumentId);
    }

    public Optional<OptionPremiumStyle> premiumStyle() {
        return Optional.ofNullable(premiumStyle);
    }

    public Optional<ExerciseStyle> exerciseStyle() {
        return Optional.ofNullable(exerciseStyle);
    }

    public Optional<SettlementType> settlementType() {
        return Optional.ofNullable(settlementType);
    }

    @Override
    public AssetClass assetClass() {
        return AssetClass.CRYPTOCURRENCY;
    }

    @Override
    public InstrumentClass instrumentClass() {
        return InstrumentClass.OPTION;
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
        return Optional.of(optionKind);
    }

    @Override
    public Optional<Price> strikePrice() {
        return Optional.of(strikePrice);
    }

    @Override
    public Optional<Currency> strikeCurrency() {
        return Optional.of(strikeCurrency);
    }

    @Override
    public OptionalLong activationNs() {
        return OptionalLong.of(activationNs);
    }

    @Override
    public OptionalLong expirationNs() {
        return OptionalLong.of(expirationNs);
    }

    /** Equal to another CryptoOption with the same ID, as upstream. */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof CryptoOption that && id().equals(that.id());
    }

    @Override
    public int hashCode() {
        return id().hashCode();
    }

    /** Builds a {@link CryptoOption}. */
    public static final class Builder extends BaseInstrument.Builder<Builder, CryptoOption> {

        @Nullable Currency underlying;
        @Nullable InstrumentId underlyingInstrumentId;
        @Nullable OptionKind optionKind;
        @Nullable Price strikePrice;
        @Nullable Currency strikeCurrency;
        @Nullable OptionPremiumStyle premiumStyle;
        @Nullable ExerciseStyle exerciseStyle;
        @Nullable SettlementType settlementType;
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

        public Builder underlyingInstrumentId(@Nullable InstrumentId value) {
            underlyingInstrumentId = value;
            return this;
        }

        public Builder optionKind(OptionKind value) {
            optionKind = Objects.requireNonNull(value);
            return this;
        }

        public Builder strikePrice(Price value) {
            strikePrice = Objects.requireNonNull(value);
            return this;
        }

        public Builder strikeCurrency(Currency value) {
            strikeCurrency = Objects.requireNonNull(value);
            return this;
        }

        public Builder premiumStyle(@Nullable OptionPremiumStyle value) {
            premiumStyle = value;
            return this;
        }

        public Builder exerciseStyle(@Nullable ExerciseStyle value) {
            exerciseStyle = value;
            return this;
        }

        public Builder settlementType(@Nullable SettlementType value) {
            settlementType = value;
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
        public CryptoOption build() {
            return new CryptoOption(this);
        }
    }
}
