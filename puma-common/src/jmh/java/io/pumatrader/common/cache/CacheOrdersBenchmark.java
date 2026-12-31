// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;

import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.enums.OmsType;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.CryptoPerpetual;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.position.MutablePosition;
import io.pumatrader.model.position.Position;
import io.pumatrader.model.position.PositionTestKit;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * The cache's order and position paths (cache.md, step 5b): an order's whole lifecycle through
 * the cache (add, submitted, accepted, filled, with the events built in the operation), the open
 * orders and positions of one instrument among {@code open} of each, and the unrealized PnL of a
 * position at the latest quote.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
@SuppressWarnings("NullAway.Init") // JMH sets the parameters, and setUp the rest, before a run
public class CacheOrdersBenchmark {

    private static final int INSTRUMENTS = 10;

    @Param({"10", "1000"})
    int open;

    private Cache cache;
    private Cache lifecycleCache;
    private CryptoPerpetual[] instruments;
    private QueryFilter filter;
    private Position position;
    private long next;

    private static CryptoPerpetual instrument(int i) {
        InstrumentId id = InstrumentId.parse("PERP-" + i + ".DERIBIT");
        return PositionTestKit.audusdSim().toBuilder().instrumentId(id)
                .rawSymbol(new Symbol(id.symbol().value())).build();
    }

    @Setup
    public void setUp() {
        cache = new Cache();
        instruments = new CryptoPerpetual[INSTRUMENTS];
        for (int i = 0; i < INSTRUMENTS; i++) {
            instruments[i] = instrument(i);
            cache.addInstrument(instruments[i]);
        }
        for (int n = 0; n < open * INSTRUMENTS; n++) {
            CryptoPerpetual instrument = instruments[n % INSTRUMENTS];
            MutableOrder order = OrderTestKit.limit().instrumentId(instrument.id())
                    .clientOrderId("O-" + n).price("1.00000").quantity("100000").build();
            cache.addOrder(order, null, null, false);
            cache.updateOrder(event(order).submitted());
            cache.updateOrder(event(order).venueOrderId(new VenueOrderId("V-" + n)).accepted());
            MutablePosition p = new MutablePosition(instrument, PositionTestKit.spec(instrument)
                    .clientOrderId("O-P-" + n).tradeId("T-" + n).positionId("P-" + n).build());
            cache.addPosition(p, OmsType.HEDGING);
        }
        CryptoPerpetual first = instruments[0];
        filter = QueryFilter.instrument(first.id());
        position = cache.positionsOpen(filter, null).getFirst();
        cache.addQuote(new QuoteTick(first.id(), Price.parse("1.00010"), Price.parse("1.00020"),
                Quantity.of(100_000), Quantity.of(100_000), 1, 1));
    }

    @Setup(Level.Iteration)
    public void resetLifecycleCache() {
        lifecycleCache = new Cache();
    }

    @Benchmark
    public Order orderLifecycle() {
        long n = next++;
        MutableOrder order = OrderTestKit.market().instrumentId(instruments[0].id())
                .clientOrderId("O-L-" + n).side(OrderSide.BUY).quantity("100000").build();
        lifecycleCache.addOrder(order, null, null, false);
        lifecycleCache.updateOrder(event(order).submitted());
        lifecycleCache.updateOrder(event(order).venueOrderId(new VenueOrderId("V-L-" + n))
                .accepted());
        return lifecycleCache.updateOrder(fill(order).tradeId("T-L-" + n).build());
    }

    @Benchmark
    public List<Order> ordersOpenForInstrument() {
        return cache.ordersOpen(filter, null);
    }

    @Benchmark
    public int ordersOpenCountForInstrument() {
        return cache.ordersOpenCount(filter, null);
    }

    @Benchmark
    public List<Position> positionsOpenForInstrument() {
        return cache.positionsOpen(filter, null);
    }

    @Benchmark
    public int positionsOpenCountForInstrument() {
        return cache.positionsOpenCount(filter, null);
    }

    @Benchmark
    public @Nullable Money unrealizedPnl() {
        return cache.calculateUnrealizedPnl(position);
    }
}
