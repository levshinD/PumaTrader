// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * ADR 0004 acceptance benchmark: {@link Decimal} against {@code long} fixed-point and
 * {@link BigDecimal} (benchmark code only), on typical prices and quantities, plus the arithmetic
 * of one fill update (order average price fold, linear and inverse realized PnL).
 *
 * <p>Operands rotate through 1,024 seeded random values so the JIT cannot fold them.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
public class DecimalBenchmark {

    private static final int N = 1024;
    private static final MathContext RUST_LIKE = new MathContext(29);

    // Prices with 1 to 8 decimals, quantities with 0 to 8: the long fast paths.
    private final Decimal[] prices = new Decimal[N];
    private final Decimal[] quantities = new Decimal[N];
    // Mantissas above 64 bits: the 128-bit paths.
    private final Decimal[] wide = new Decimal[N];
    private final long[] rawPrices = new long[N];
    private final long[] rawQuantities = new long[N];
    private final BigDecimal[] bigPrices = new BigDecimal[N];
    private final BigDecimal[] bigQuantities = new BigDecimal[N];
    private final Decimal multiplier = Decimal.ONE;
    private int i;

    // Running order fill totals.
    private Decimal notional = Decimal.ZERO;
    private Decimal filledQty = Decimal.ZERO;

    public DecimalBenchmark() {
        SplittableRandom random = new SplittableRandom(20261224);
        for (int k = 0; k < N; k++) {
            int priceScale = 1 + random.nextInt(8);
            long priceMantissa = 1 + random.nextLong(100_000L * pow10(priceScale));
            prices[k] = Decimal.of(priceMantissa, priceScale);
            int qtyScale = random.nextInt(9);
            long qtyMantissa = 1 + random.nextLong(10_000L * pow10(qtyScale));
            quantities[k] = Decimal.of(qtyMantissa, qtyScale);
            wide[k] = Decimal.ofParts(random.nextInt(), random.nextInt(), 1 + random.nextInt(1 << 20),
                    random.nextBoolean(), random.nextInt(29));
            rawPrices[k] = priceMantissa * pow10(9 - priceScale);
            rawQuantities[k] = qtyMantissa * pow10(9 - qtyScale);
            bigPrices[k] = BigDecimal.valueOf(priceMantissa, priceScale);
            bigQuantities[k] = BigDecimal.valueOf(qtyMantissa, qtyScale);
        }
    }

    private static long pow10(int exponent) {
        long p = 1;
        for (int k = 0; k < exponent; k++) {
            p *= 10;
        }
        return p;
    }

    private int next() {
        i = (i + 1) & (N - 1);
        return i;
    }

    // --- Decimal, fast path -------------------------------------------------------------------

    @Benchmark
    public Decimal addFast() {
        int k = next();
        return prices[k].add(quantities[(k + 7) & (N - 1)]);
    }

    @Benchmark
    public Decimal multiplyFast() {
        int k = next();
        return prices[k].multiply(quantities[k]);
    }

    @Benchmark
    public Decimal divideTypical() {
        int k = next();
        return prices[k].divide(quantities[k]);
    }

    // --- Decimal, 128-bit path ----------------------------------------------------------------

    @Benchmark
    public Decimal addWide() {
        int k = next();
        return wide[k].saturatingAdd(wide[(k + 7) & (N - 1)]);
    }

    @Benchmark
    public Decimal multiplyWide() {
        int k = next();
        return wide[k].saturatingMultiply(prices[k]);
    }

    @Benchmark
    public Decimal divideWide() {
        int k = next();
        return wide[k].divide(prices[k]);
    }

    // --- One fill update ----------------------------------------------------------------------

    /** Order average-price fold, then linear and inverse realized PnL on the filled quantity. */
    @Benchmark
    public Decimal fillUpdate() {
        int k = next();
        Decimal qty = quantities[k];
        Decimal px = prices[k];
        Decimal exitPx = prices[(k + 13) & (N - 1)];

        // orders/mod.rs FillTotals::add and average
        notional = notional.saturatingAdd(qty.saturatingMultiply(px));
        filledQty = filledQty.saturatingAdd(qty);
        Decimal avgPx = notional.divide(filledQty);

        // position.rs linear: ((exit × qty) − (avgOpen × qty)) × multiplier
        Decimal linear = exitPx.multiply(qty).subtract(avgPx.multiply(qty)).multiply(multiplier)
                .roundDp(8);

        // position.rs inverse: qty × (qty ÷ basisCost − 1 ÷ exit) × multiplier
        Decimal basisCost = avgPx.multiply(qty);
        Decimal entry = qty.divide(basisCost);
        Decimal exit = Decimal.ONE.divide(exitPx);
        Decimal inverse = qty.multiply(entry.subtract(exit)).multiply(multiplier).roundDp(8);

        if ((k & (N - 1)) == 0) {
            notional = Decimal.ZERO;
            filledQty = Decimal.ZERO;
        }
        return linear.add(inverse);
    }

    // --- Baselines ----------------------------------------------------------------------------

    @Benchmark
    public long longAdd() {
        int k = next();
        return rawPrices[k] + rawQuantities[(k + 7) & (N - 1)];
    }

    @Benchmark
    public long longMultiply() {
        int k = next();
        return Math.multiplyHigh(rawPrices[k], rawQuantities[k]) ^ (rawPrices[k] * rawQuantities[k]);
    }

    @Benchmark
    public BigDecimal bigDecimalAdd() {
        int k = next();
        return bigPrices[k].add(bigQuantities[(k + 7) & (N - 1)]);
    }

    @Benchmark
    public BigDecimal bigDecimalMultiply() {
        int k = next();
        return bigPrices[k].multiply(bigQuantities[k]);
    }

    @Benchmark
    public BigDecimal bigDecimalDivide() {
        int k = next();
        return bigPrices[k].divide(bigQuantities[k], RUST_LIKE);
    }
}
