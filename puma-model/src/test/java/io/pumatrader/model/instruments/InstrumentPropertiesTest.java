// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.instruments;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Scale;

/** Properties of the instrument operations, checked against {@link BigDecimal} where exact. */
class InstrumentPropertiesTest {

    private final CryptoPerpetual linear = InstrumentStubs.linearBtcusdt();
    private final CryptoPerpetual inverse = InstrumentStubs.btcusdInversePerp();

    /** On a grid as fine as its precision, a made price or quantity always normalizes unchanged. */
    @Property
    void madeValuesNormalize(@ForAll @DoubleRange(min = -1e6, max = 1e6) @Scale(9) double price,
            @ForAll @DoubleRange(min = 0, max = 1e6) @Scale(9) double size) {
        Price made = linear.makePrice(price);
        assertThat(linear.normalizePrice(made)).isEqualTo(made);
        Quantity qty = linear.makeQty(Math.max(size, 1e-6));
        assertThat(linear.normalizeQty(qty)).isEqualTo(qty);
    }

    /** Linear notional is exact: {@code qty × price}, rounded half to even to USDT's 8 decimals. */
    @Property
    void linearNotionalMatchesBigDecimal(
            @ForAll @LongRange(min = 1, max = 9_000_000_000L) long qtyMicros,
            @ForAll @LongRange(min = 1, max = 100_000_000L) long priceCents) {
        Quantity qty = Quantity.fromRaw(qtyMicros * 1_000, 6);
        Price price = Price.fromRaw(priceCents * 10_000_000, 2);
        BigDecimal expected = BigDecimal.valueOf(qtyMicros, 6)
                .multiply(BigDecimal.valueOf(priceCents, 2))
                .setScale(8, RoundingMode.HALF_EVEN);
        if (expected.compareTo(BigDecimal.valueOf(Money.RAW_MAX, 9)) > 0) {
            return;
        }
        Money notional = linear.calculateNotionalValue(qty, price);
        assertThat(new BigDecimal(notional.asDecimal().toString())).isEqualByComparingTo(expected);
    }

    /**
     * Inverse notional {@code qty ÷ price} matches the exact quotient rounded half to even to BTC's
     * 8 decimals. {@code Decimal} rounds the quotient to 28 digits first, which could only differ
     * on a tie that the exact quotient misses by under 1e-20.
     */
    @Property
    void inverseNotionalMatchesBigDecimal(
            @ForAll @LongRange(min = 1, max = 1_000_000_000L) long contracts,
            @ForAll @LongRange(min = 1, max = 20_000_000L) long halfDollars) {
        Quantity qty = Quantity.of(contracts);
        Price price = Price.fromRaw(halfDollars * 500_000_000L, 1);
        BigDecimal expected = BigDecimal.valueOf(contracts)
                .divide(BigDecimal.valueOf(halfDollars * 5, 1), 8, RoundingMode.HALF_EVEN);
        Money notional = inverse.calculateNotionalValue(qty, price);
        assertThat(notional.currency()).isEqualTo(inverse.baseCurrency().orElseThrow());
        assertThat(new BigDecimal(notional.asDecimal().toString())).isEqualByComparingTo(expected);
    }

    /**
     * Stepping from a decimal lands on the grid, on the correct side of the value. Values start at
     * 100 and end at 9,000,000, so 50 steps stay inside the price limits.
     */
    @Property
    void nextPriceIsOnGridAndOnTheRightSide(
            @ForAll @LongRange(min = 100_000_000L, max = 9_000_000_000_000L) long valueMicros,
            @ForAll @IntRange(min = 0, max = 50) int n) {
        BigDecimal value = BigDecimal.valueOf(valueMicros, 6);
        long tick = inverse.priceIncrement().raw();
        Price bid = inverse.nextPrice(OrderSide.BUY,
                InstrumentStubs.dec(value.toPlainString()), n).orElseThrow();
        Price ask = inverse.nextPrice(OrderSide.SELL,
                InstrumentStubs.dec(value.toPlainString()), n).orElseThrow();
        assertThat(bid.raw() % tick).isZero();
        assertThat(ask.raw() % tick).isZero();
        BigDecimal bidValue = BigDecimal.valueOf(bid.raw(), 9);
        BigDecimal askValue = BigDecimal.valueOf(ask.raw(), 9);
        BigDecimal step = BigDecimal.valueOf(tick, 9);
        assertThat(bidValue).isLessThanOrEqualTo(value.subtract(step.multiply(BigDecimal.valueOf(n))));
        assertThat(bidValue).isGreaterThan(value.subtract(step.multiply(BigDecimal.valueOf(n + 1))));
        assertThat(askValue).isGreaterThanOrEqualTo(value.add(step.multiply(BigDecimal.valueOf(n))));
        assertThat(askValue).isLessThan(value.add(step.multiply(BigDecimal.valueOf(n + 1))));
    }
}
