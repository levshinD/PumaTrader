// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/mark.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.types.Price;
import org.junit.jupiter.api.Test;

/**
 * Upstream's tests of {@code MarkPriceUpdate} ({@code mark.rs}), {@code IndexPriceUpdate}
 * ({@code index.rs}) and {@code FundingRateUpdate} ({@code funding.rs}). The serde tests are
 * skipped (phase 6).
 */
class PriceUpdatesTest {

    private static final InstrumentId OKX = InstrumentId.parse("BTC-USDT.OKX");
    private static final InstrumentId BINANCE = InstrumentId.parse("BTCUSDT-PERP.BINANCE");
    private static final Price PRICE = Price.parse("150500.10");

    @Test
    void markPriceUpdateNew() {
        MarkPriceUpdate mark = new MarkPriceUpdate(OKX, PRICE, 1, 2);

        assertThat(mark.instrumentId()).isEqualTo(OKX);
        assertThat(mark.value()).isEqualTo(PRICE);
        assertThat(mark.tsEvent()).isEqualTo(1);
        assertThat(mark.tsInit()).isEqualTo(2);
        assertThat(((Data) mark).tsInit()).isEqualTo(2);
    }

    @Test
    void markPriceUpdateDisplay() {
        assertThat(new MarkPriceUpdate(OKX, PRICE, 1, 2)).hasToString("BTC-USDT.OKX,150500.10,1,2");
    }

    @Test
    void markPriceUpdateEqualityAndHash() {
        MarkPriceUpdate mark1 = new MarkPriceUpdate(OKX, PRICE, 1, 2);
        MarkPriceUpdate mark2 = new MarkPriceUpdate(OKX, PRICE, 1, 2);
        MarkPriceUpdate mark3 = new MarkPriceUpdate(OKX, Price.parse("143500.50"), 1, 2);

        assertThat(mark1).isEqualTo(mark2).hasSameHashCodeAs(mark2);
        assertThat(mark1).isNotEqualTo(mark3);
    }

    @Test
    void indexPriceUpdateNew() {
        IndexPriceUpdate index = new IndexPriceUpdate(OKX, PRICE, 1, 2);

        assertThat(index.instrumentId()).isEqualTo(OKX);
        assertThat(index.value()).isEqualTo(PRICE);
        assertThat(index.tsEvent()).isEqualTo(1);
        assertThat(((Data) index).tsInit()).isEqualTo(2);
    }

    @Test
    void indexPriceUpdateDisplay() {
        assertThat(new IndexPriceUpdate(OKX, PRICE, 1, 2)).hasToString("BTC-USDT.OKX,150500.10,1,2");
    }

    @Test
    void indexPriceUpdateEqualityAndHash() {
        IndexPriceUpdate index1 = new IndexPriceUpdate(OKX, PRICE, 1, 2);
        IndexPriceUpdate index2 = new IndexPriceUpdate(OKX, PRICE, 1, 2);
        IndexPriceUpdate index3 = new IndexPriceUpdate(OKX, PRICE, 3, 2);

        assertThat(index1).isEqualTo(index2).hasSameHashCodeAs(index2);
        assertThat(index1).isNotEqualTo(index3);
    }

    @Test
    void fundingRateUpdateNew() {
        FundingRateUpdate funding =
                new FundingRateUpdate(BINANCE, Decimal.parse("0.0001"), null, null, 1, 2);

        assertThat(funding.instrumentId()).isEqualTo(BINANCE);
        assertThat(funding.rate()).isEqualTo(Decimal.parse("0.0001"));
        assertThat(funding.interval()).isNull();
        assertThat(funding.nextFundingNs()).isNull();
        assertThat(funding.tsEvent()).isEqualTo(1);
        assertThat(((Data) funding).tsInit()).isEqualTo(2);
    }

    @Test
    void fundingRateUpdateWithOptionalFields() {
        FundingRateUpdate funding =
                new FundingRateUpdate(BINANCE, Decimal.parse("0.0001"), 60, 1000L, 1, 2);

        assertThat(funding.interval()).isEqualTo(60);
        assertThat(funding.nextFundingNs()).isEqualTo(1000L);
    }

    @Test
    void fundingRateUpdateDisplay() {
        assertThat(new FundingRateUpdate(BINANCE, Decimal.parse("0.0001"), 60, 1000L, 1, 2))
                .hasToString("BTCUSDT-PERP.BINANCE,0.0001,Some(60),Some(1000),1,2");
        assertThat(new FundingRateUpdate(BINANCE, Decimal.parse("0.0001"), null, null, 1, 2))
                .hasToString("BTCUSDT-PERP.BINANCE,0.0001,None,None,1,2");
    }

    /** Equality ignores the timestamps, as upstream. */
    @Test
    void fundingRateUpdateEqualityAndHash() {
        Decimal rate = Decimal.parse("0.0001");
        FundingRateUpdate funding1 = new FundingRateUpdate(BINANCE, rate, null, null, 1, 2);
        FundingRateUpdate funding2 = new FundingRateUpdate(BINANCE, rate, null, null, 1, 2);
        FundingRateUpdate funding3 =
                new FundingRateUpdate(BINANCE, Decimal.parse("0.0002"), null, null, 1, 2);
        FundingRateUpdate laterTimestamps = new FundingRateUpdate(BINANCE, rate, null, null, 5, 6);

        assertThat(funding1).isEqualTo(funding2).hasSameHashCodeAs(funding2);
        assertThat(funding1).isNotEqualTo(funding3);
        assertThat(funding1).isEqualTo(laterTimestamps).hasSameHashCodeAs(laterTimestamps);
    }
}
