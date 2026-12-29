// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------


package io.pumatrader.common.generators;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

/**
 * Over random start counts and clock steps: IDs never repeat, and a new generator that restores
 * from them in any order continues where the first one stopped.
 */
class IdGeneratorPropertiesTest {

    private static final TraderId TRADER = new TraderId("TRADER-007");
    private static final StrategyId STRATEGY = new StrategyId("EMACross-042");

    @Property
    void clientOrderIdsRestoreTheCount(
            @ForAll boolean hyphens,
            @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long initialCount,
            @ForAll @Size(min = 1, max = 30)
                    List<@LongRange(min = 0, max = 100_000_000_000_000L) Long> steps,
            @ForAll @IntRange(min = 0) int shuffleSeed) {
        TestClock clock = new TestClock(1);
        ClientOrderIdGenerator first = clientOrderIds(clock, initialCount, hyphens);
        List<ClientOrderId> ids = new ArrayList<>();
        for (long step : steps) {
            clock.setTime(clock.timestampNs() + step);
            ids.add(first.generate());
        }
        assertThat(new HashSet<>(ids)).hasSameSizeAs(ids);

        Collections.shuffle(ids, new Random(shuffleSeed));
        ClientOrderIdGenerator restored = clientOrderIds(clock, 0, hyphens);
        restored.restoreCount(ids);

        assertThat(restored.count()).isEqualTo(initialCount + steps.size());
        assertThat(restored.generate()).isEqualTo(first.generate());
    }

    @Property
    void orderListIdsRestoreTheCount(
            @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long initialCount,
            @ForAll @Size(min = 1, max = 30)
                    List<@LongRange(min = 0, max = 100_000_000_000_000L) Long> steps,
            @ForAll @IntRange(min = 0) int shuffleSeed) {
        TestClock clock = new TestClock(1);
        OrderListIdGenerator first =
                new OrderListIdGenerator(TRADER, STRATEGY, initialCount, clock);
        List<OrderListId> ids = new ArrayList<>();
        for (long step : steps) {
            clock.setTime(clock.timestampNs() + step);
            ids.add(first.generate());
        }
        assertThat(new HashSet<>(ids)).hasSameSizeAs(ids);

        Collections.shuffle(ids, new Random(shuffleSeed));
        OrderListIdGenerator restored = new OrderListIdGenerator(TRADER, STRATEGY, 0, clock);
        restored.restoreCount(ids);

        assertThat(restored.count()).isEqualTo(initialCount + steps.size());
        assertThat(restored.generate()).isEqualTo(first.generate());
    }

    private static ClientOrderIdGenerator clientOrderIds(
            TestClock clock, long initialCount, boolean hyphens) {
        return new ClientOrderIdGenerator(
                TRADER, STRATEGY, initialCount, clock, UuidSource.seeded(1), false, hyphens);
    }
}
