// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/config.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's {@code config.rs} capacity tests. The builder and the constructor are one here: the
 * record's constructor validates. Encoding, market data types and serde join in phase 6.
 */
class CacheConfigTest {

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 0", "1000001, 1", "1, 1000001", "2147483647, 1", "1, 2147483647"})
    void newRejectsInvalidCapacities(int dataCapacity, int barCapacity) {
        assertThatThrownBy(() -> new CacheConfig(dataCapacity, barCapacity, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void newAcceptsMaximumCapacities() {
        CacheConfig config = new CacheConfig(Capacity.MAX, Capacity.MAX, true);

        assertThat(config.dataCapacity()).isEqualTo(Capacity.MAX);
        assertThat(config.barCapacity()).isEqualTo(Capacity.MAX);
    }

    @Test
    void builderRejectsZeroDataCapacity() {
        assertThatThrownBy(() -> CacheConfig.defaults().withDataCapacity(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid data_capacity: must be in range [1, 1000000], was 0");
    }

    @Test
    void builderRejectsZeroBarCapacity() {
        assertThatThrownBy(() -> CacheConfig.defaults().withBarCapacity(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid bar_capacity: must be in range [1, 1000000], was 0");
    }

    @Test
    void builderAcceptsMaximumCapacities() {
        CacheConfig config = CacheConfig.defaults().withDataCapacity(Capacity.MAX)
                .withBarCapacity(Capacity.MAX);

        assertThat(config.dataCapacity()).isEqualTo(Capacity.MAX);
        assertThat(config.barCapacity()).isEqualTo(Capacity.MAX);
    }

    @ParameterizedTest
    @CsvSource({"1000001, 1, data_capacity", "1, 1000001, bar_capacity",
        "2147483647, 1, data_capacity", "1, 2147483647, bar_capacity"})
    void validateRejectsOversizedCapacities(int dataCapacity, int barCapacity, String field) {
        assertThatThrownBy(() -> new CacheConfig(dataCapacity, barCapacity, true))
                .hasMessageStartingWith("invalid " + field + ": must be in range");
    }

    @ParameterizedTest
    @CsvSource({"0, 1, data_capacity", "1, 0, bar_capacity"})
    void validateRejectsZeroCapacities(int dataCapacity, int barCapacity, String field) {
        assertThatThrownBy(() -> new CacheConfig(dataCapacity, barCapacity, true))
                .hasMessage("invalid " + field + ": must be in range [1, 1000000], was 0");
    }

    /** {@code test_deserialize_uses_positive_default_capacities}, as the defaults. */
    @Test
    void defaultsUsePositiveCapacities() {
        CacheConfig config = CacheConfig.defaults();

        assertThat(config.dataCapacity()).isEqualTo(10_000);
        assertThat(config.barCapacity()).isEqualTo(10_000);
        assertThat(config.dropInstrumentsOnReset()).isTrue();
    }

    @Test
    void bothCapacitiesInvalidReportsBoth() {
        assertThatThrownBy(() -> new CacheConfig(0, 0, true))
                .hasMessage("multiple config validation errors: invalid data_capacity: must be "
                        + "in range [1, 1000000], was 0; invalid bar_capacity: must be in range "
                        + "[1, 1000000], was 0");
    }
}
