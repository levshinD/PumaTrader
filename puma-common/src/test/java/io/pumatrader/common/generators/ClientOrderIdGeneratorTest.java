// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/generators/client_order_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.generators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.UnixNanos;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Upstream's {@code client_order_id.rs} tests, and those marked as added. */
class ClientOrderIdGeneratorTest {

    private final TestClock clock = new TestClock(1);

    private static ClientOrderId id(String value) {
        return new ClientOrderId(value);
    }

    private ClientOrderIdGenerator generator(long initialCount) {
        return generator(initialCount, false, true);
    }

    private ClientOrderIdGenerator generator(
            long initialCount, boolean useUuids, boolean useHyphens) {
        return new ClientOrderIdGenerator(new TraderId("TRADER-001"), new StrategyId("S-001"),
                initialCount, clock, UuidSource.seeded(7), useUuids, useHyphens);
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
        ClientOrderIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-1"));
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-2"));
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-3"));
    }

    @Test
    void generateFromInitial() {
        ClientOrderIdGenerator generator = generator(5);

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-6"));
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-7"));
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-8"));
    }

    /** Upstream's {@code ..._persists_fixed_prefix_in_buffer_within_same_second}, by its IDs. */
    @Test
    void keepsPrefixWithinTheSameSecond() {
        ClientOrderIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-1"));
        clock.setTime(999_999_999);
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-2"));
    }

    @Test
    void refreshesPrefixWhenTheSecondChanges() {
        ClientOrderIdGenerator generator = generator(0);

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-1"));
        clock.setTime(1_000_000_000);
        assertThat(generator.generate()).isEqualTo(id("O-19700101-000001-001-001-2"));
    }

    @Test
    void reset() {
        ClientOrderIdGenerator generator = generator(0);
        generator.generate();
        generator.generate();
        generator.reset();

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-1"));
    }

    /** Added: every date and time field, padded. */
    @Test
    void formatsTheClockTimeInUtc() {
        clock.setTime(UnixNanos.parse("2026-02-03T04:05:06.789Z"));

        assertThat(generator(0).generate()).isEqualTo(id("O-20260203-040506-001-001-1"));
    }

    /** Added. */
    @Test
    void setCountAndNegativeCounts() {
        ClientOrderIdGenerator generator = generator(0);
        generator.setCount(41);

        assertThat(generator.generate()).isEqualTo(id("O-19700101-000000-001-001-42"));
        assertThatThrownBy(() -> generator.setCount(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> generator(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Added: the highest matching count wins, whatever the order and the other IDs. */
    @Test
    void restoreCountTakesTheHighestMatch() {
        ClientOrderIdGenerator generator = generator(3);

        generator.restoreCount(List.of(
                id("O-20260101-120000-001-001-9"),
                id("O-20260101-120000-001-001-12"),
                id("O-20260101-120000-002-001-50"),
                id("O-20260101-120000-001-002-50"),
                id("O-20260101-120000-001-001-"),
                id("O-20260101-120000-001-001--60"),
                id("O-20260101-120000-001-001-7x"),
                id("O-20260101-120000-001-001-99999999999999999999"),
                id("O-20260101-120000-001-001-4")));

        assertThat(generator.count()).isEqualTo(12);
    }

    @ParameterizedTest
    @CsvSource({
        "true, O-19700101-000000-001-001-12, 12",
        "false, O1970010100000000100112, 12",
        "true, O1970010100000000100112, 3",
        "true, O-19700101-000000-001-001-2, 3",
        "true, O-1, 3",
        "true, 2d89666b-1a1e-4a75-b193-4eb3b454c757, 3"
    })
    void restoreCount(boolean useHyphens, String clientOrderId, long expected) {
        ClientOrderIdGenerator generator = generator(3, false, useHyphens);

        generator.restoreCount(List.of(id(clientOrderId)));

        assertThat(generator.count()).isEqualTo(expected);
    }

    @Test
    void generateWithHyphensRemoved() {
        assertThat(generator(0, false, false).generate())
                .isEqualTo(id("O197001010000000010011"));
    }

    /** Upstream's {@code test_generate_persists_compact_fixed_prefix_in_buffer}, by its IDs. */
    @Test
    void keepsCompactPrefixWithinTheSameSecond() {
        ClientOrderIdGenerator generator = generator(0, false, false);

        assertThat(generator.generate()).isEqualTo(id("O197001010000000010011"));
        assertThat(generator.generate()).isEqualTo(id("O197001010000000010012"));
    }

    @Test
    void generateUuid() {
        assertThat(generator(0, true, true).generate().value()).hasSize(36).contains("-");
    }

    @Test
    void generateUuidWithHyphensRemoved() {
        assertThat(generator(0, true, false).generate().value()).hasSize(32).doesNotContain("-");
    }

    /** Added: UUIDs come from the seeded source and leave the count alone. */
    @Test
    void uuidsAreSeededAndDoNotCount() {
        ClientOrderIdGenerator generator = generator(3, true, true);
        UuidSource expected = UuidSource.seeded(7);

        assertThat(generator.generate()).isEqualTo(id(expected.next().toString()));
        assertThat(generator.generate()).isEqualTo(id(expected.next().toString()));
        assertThat(generator.count()).isEqualTo(3);
    }
}
