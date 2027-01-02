// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/generators/order_list_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.generators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UnixNanos;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Upstream's {@code order_list_id.rs} tests, and those marked as added. */
class OrderListIdGeneratorTest {

    private final TestClock clock = new TestClock(1);

    private static OrderListId id(String value) {
        return new OrderListId(value);
    }

    private OrderListIdGenerator generator(long initialCount) {
        return new OrderListIdGenerator(
                new TraderId("TRADER-001"), new StrategyId("S-001"), initialCount, clock);
    }

    @Test
    void init() {
        assertThat(generator(0).count()).isZero();
    }

    @Test
    void initWithInitialCount() {
        assertThat(generator(7).count()).isEqualTo(7);
    }

    @Test
    void generateFromStart() {
        OrderListIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-1"));
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-2"));
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-3"));
    }

    @Test
    void generateFromInitial() {
        OrderListIdGenerator generator = generator(5);

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-6"));
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-7"));
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-8"));
    }

    /** Upstream's {@code ..._persists_fixed_prefix_in_buffer_within_same_second}, by its IDs. */
    @Test
    void keepsPrefixWithinTheSameSecond() {
        OrderListIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-1"));
        clock.setTime(999_999_999);
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-2"));
    }

    @Test
    void refreshesPrefixWhenTheSecondChanges() {
        OrderListIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-1"));
        clock.setTime(1_000_000_000);
        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000001-001-001-2"));
    }

    @Test
    void reset() {
        OrderListIdGenerator generator = generator(0);
        generator.generate();
        generator.generate();
        generator.reset();

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-1"));
    }

    /** Added: every date and time field, padded. */
    @Test
    void formatsTheClockTimeInUtc() {
        clock.setTime(UnixNanos.parse("2026-02-03T04:05:06.789Z"));

        assertThat(generator(0).generate()).isEqualTo(id("OL-20260203-040506-001-001-1"));
    }

    /** Added. */
    @Test
    void setCountAndNegativeCounts() {
        OrderListIdGenerator generator = generator(0);
        generator.setCount(41);

        assertThat(generator.generate()).isEqualTo(id("OL-19700101-000000-001-001-42"));
        assertThatThrownBy(() -> generator.setCount(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> generator(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Added: the highest matching count wins, whatever the order and the other IDs. */
    @Test
    void restoreCountTakesTheHighestMatch() {
        OrderListIdGenerator generator = generator(3);

        generator.restoreCount(List.of(
                id("OL-20260101-120000-001-001-9"),
                id("OL-20260101-120000-001-001-12"),
                id("OL-20260101-120000-002-001-50"),
                id("OL-20260101-120000-001-002-50"),
                id("OL-20260101-120000-001-001-"),
                id("OL-20260101-120000-001-001--60"),
                id("OL-20260101-120000-001-001-7x"),
                id("OL-20260101-120000-001-001-99999999999999999999"),
                id("OL-20260101-120000-001-001-4")));

        assertThat(generator.count()).isEqualTo(12);
    }
}
