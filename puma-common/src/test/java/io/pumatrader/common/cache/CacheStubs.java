// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.data.Bar;
import io.pumatrader.model.data.BarType;
import io.pumatrader.model.data.FundingRateUpdate;
import io.pumatrader.model.data.IndexPriceUpdate;
import io.pumatrader.model.data.MarkPriceUpdate;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.data.TradeTick;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.enums.OptionKind;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.instruments.CryptoFuture;
import io.pumatrader.model.instruments.CryptoOption;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;

/**
 * The fixtures of upstream's cache tests: its default quote, trade and bar (from
 * {@code data/stubs.rs}), the {@code *_with_ts} helpers, and Deribit instruments in place of its FX
 * and CME ones.
 */
final class CacheStubs {

    /** {@code audusd_sim}'s ID, where only the ID matters. */
    static final InstrumentId AUDUSD_SIM = InstrumentId.parse("AUD/USD.SIM");
    /** The instrument of upstream's default quote, trade and bar. */
    static final InstrumentId AUDUSD = InstrumentId.parse("AUDUSD.SIM");
    /** The bar type of upstream's default bar. */
    static final BarType DEFAULT_BAR_TYPE = BarType.parse("AUDUSD.SIM-1-MINUTE-LAST-INTERNAL");

    private CacheStubs() { }

    static Cache cache(int dataCapacity, int barCapacity) {
        return new Cache(new CacheConfig(dataCapacity, barCapacity, true));
    }

    /** Upstream's {@code QuoteTick::default()}. */
    static QuoteTick quote() {
        return quote(AUDUSD, 0);
    }

    /** {@code quote_tick_with_ts}, for another instrument. */
    static QuoteTick quote(InstrumentId instrumentId, long tsEvent) {
        return new QuoteTick(instrumentId, Price.parse("1.00000"), Price.parse("1.00000"),
                Quantity.of(100_000), Quantity.of(100_000), tsEvent, tsEvent);
    }

    static QuoteTick quote(InstrumentId instrumentId, String bid, String ask, long ts) {
        return new QuoteTick(instrumentId, Price.parse(bid), Price.parse(ask),
                Quantity.of(100_000), Quantity.of(100_000), ts, ts);
    }

    /** Upstream's {@code TradeTick::default()}. */
    static TradeTick trade() {
        return trade(AUDUSD, 0);
    }

    /** {@code trade_tick_with_ts}, for another instrument. */
    static TradeTick trade(InstrumentId instrumentId, long tsEvent) {
        return new TradeTick(instrumentId, Price.parse("1.00000"), Quantity.of(100_000),
                AggressorSide.BUY, new TradeId("123456789"), tsEvent, tsEvent);
    }

    static TradeTick trade(InstrumentId instrumentId, String price, String tradeId, long ts) {
        return new TradeTick(instrumentId, Price.parse(price), Quantity.of(100_000),
                AggressorSide.BUY, new TradeId(tradeId), ts, ts);
    }

    /** Upstream's {@code Bar::default()}. */
    static Bar bar() {
        return barWithTs(DEFAULT_BAR_TYPE, 0);
    }

    /** {@code bar_with_ts}, for another bar type. */
    static Bar barWithTs(BarType barType, long tsEvent) {
        return new Bar(barType, Price.parse("1.00010"), Price.parse("1.00020"),
                Price.parse("1.00000"), Price.parse("1.00010"), Quantity.of(100_000), tsEvent,
                tsEvent);
    }

    /** Upstream's {@code bar(bar_type, ts_event, close)}: open, high, low and close equal. */
    static Bar bar(BarType barType, long tsEvent, String close) {
        Price price = Price.parse(close);
        return new Bar(barType, price, price, price, price, Quantity.of(100_000), tsEvent,
                tsEvent);
    }

    static Bar bar(BarType barType, String open, String high, String low, String close,
            long volume, long ts) {
        return new Bar(barType, Price.parse(open), Price.parse(high), Price.parse(low),
                Price.parse(close), Quantity.of(volume), ts, ts);
    }

    static MarkPriceUpdate markPriceWithTs(InstrumentId instrumentId, long tsEvent) {
        return new MarkPriceUpdate(instrumentId, Price.parse("1.00000"), tsEvent, tsEvent);
    }

    static IndexPriceUpdate indexPriceWithTs(InstrumentId instrumentId, long tsEvent) {
        return new IndexPriceUpdate(instrumentId, Price.parse("1.00000"), tsEvent, tsEvent);
    }

    static FundingRateUpdate fundingRateWithTs(InstrumentId instrumentId, long tsEvent) {
        return fundingRate(instrumentId, "0.0001", tsEvent, tsEvent);
    }

    static FundingRateUpdate fundingRate(InstrumentId instrumentId, String rate, long tsEvent,
            long tsInit) {
        return new FundingRateUpdate(instrumentId, Decimal.parse(rate), null, null, tsEvent,
                tsInit);
    }

    /** An inverse BTC perpetual on Deribit, in place of {@code audusd_sim}. */
    static CryptoPerpetual btcPerpetual() {
        return CryptoPerpetual.builder()
                .instrumentId(InstrumentId.parse("BTC-PERPETUAL.DERIBIT"))
                .rawSymbol(new Symbol("BTC-PERPETUAL"))
                .baseCurrency(Currency.BTC)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(true)
                .pricePrecision(1)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.5"))
                .sizeIncrement(Quantity.parse("10"))
                .lotSize(Quantity.parse("10"))
                .maxNotional(Money.parse("10000000 USD"))
                .minNotional(Money.parse("10 USD"))
                .maxPrice(Price.parse("10000000"))
                .minPrice(Price.parse("0.5"))
                .marginInit(Decimal.parse("0.01"))
                .marginMaint(Decimal.parse("0.0035"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** A BTC future on Deribit, in place of {@code futures_contract_es}. */
    static CryptoFuture btcFuture() {
        return CryptoFuture.builder()
                .instrumentId(InstrumentId.parse("BTC-13JAN23.DERIBIT"))
                .rawSymbol(new Symbol("BTC-13JAN23"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(true)
                .activationNs(1_671_696_002_000_000_000L)
                .expirationNs(1_673_596_800_000_000_000L)
                .pricePrecision(1)
                .sizePrecision(0)
                .priceIncrement(Price.parse("0.5"))
                .sizeIncrement(Quantity.parse("10"))
                .maxPrice(Price.parse("10000000"))
                .minPrice(Price.parse("0.5"))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }

    /** A BTC put on Deribit, in place of {@code es_option_contract}. */
    static CryptoOption btcPut() {
        return CryptoOption.builder()
                .instrumentId(InstrumentId.parse("BTC-13JAN23-16000-P.DERIBIT"))
                .rawSymbol(new Symbol("BTC-13JAN23-16000-P"))
                .underlying(Currency.BTC)
                .quoteCurrency(Currency.BTC)
                .strikeCurrency(Currency.USD)
                .settlementCurrency(Currency.BTC)
                .isInverse(false)
                .optionKind(OptionKind.PUT)
                .strikePrice(Price.parse("16000.000"))
                .activationNs(1_671_696_002_000_000_000L)
                .expirationNs(1_673_596_800_000_000_000L)
                .pricePrecision(4)
                .sizePrecision(1)
                .priceIncrement(Price.parse("0.0001"))
                .sizeIncrement(Quantity.parse("0.1"))
                .multiplier(Quantity.of(1))
                .lotSize(Quantity.of(1))
                .tsEvent(0)
                .tsInit(0)
                .build();
    }
}
