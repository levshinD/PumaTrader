// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/orders/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.events.order.OrderEventType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The transition table against upstream's {@code OrderStatus::transition}, extracted from the
 * source into {@code orders/order-status-transitions.csv}: each listed rule holds, and every
 * pair the file does not list is refused.
 */
class OrderStatusTransitionsTest {

    static Map<OrderStatus, Map<OrderEventType, OrderStatus>> upstreamRules() throws IOException {
        Map<OrderStatus, Map<OrderEventType, OrderStatus>> rules = new EnumMap<>(OrderStatus.class);
        try (InputStream in = Objects.requireNonNull(OrderStatusTransitionsTest.class
                .getResourceAsStream("/orders/order-status-transitions.csv"))) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .toList()) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] cells = line.split(",", -1);
                rules.computeIfAbsent(OrderStatus.valueOf(cells[0]),
                        s -> new EnumMap<>(OrderEventType.class))
                        .put(OrderEventType.valueOf(cells[1]), OrderStatus.valueOf(cells[2]));
            }
        }
        return rules;
    }

    @ParameterizedTest(name = "{0} + {1} -> {2}")
    @CsvFileSource(resources = "/orders/order-status-transitions.csv", delimiter = ',')
    void upstreamRuleHolds(OrderStatus from, OrderEventType event, OrderStatus to) {
        assertThat(OrderStatusTransitions.transition(from, event)).isEqualTo(to);
    }

    @Test
    void tableHasExactlyUpstreamsRules() throws IOException {
        assertThat(OrderStatusTransitions.rules()).isEqualTo(upstreamRules());
        assertThat(OrderStatusTransitions.rules().values().stream().mapToInt(Map::size).sum())
                .isEqualTo(90);
    }

    @ParameterizedTest
    @EnumSource(OrderStatus.class)
    void everyUnlistedPairIsRefused(OrderStatus from) throws IOException {
        Map<OrderEventType, OrderStatus> row = upstreamRules().getOrDefault(from, Map.of());
        for (OrderEventType event : OrderEventType.values()) {
            if (event == OrderEventType.MODIFY_DENIED || event == OrderEventType.CANCEL_DENIED) {
                assertThat(OrderStatusTransitions.transition(from, event)).isEqualTo(from);
            } else if (row.containsKey(event)) {
                assertThat(OrderStatusTransitions.next(from, event)).isEqualTo(row.get(event));
            } else {
                assertThat(OrderStatusTransitions.next(from, event)).as("%s + %s", from, event)
                        .isNull();
                assertThatThrownBy(() -> OrderStatusTransitions.transition(from, event))
                        .isInstanceOfSatisfying(OrderException.class, e -> assertThat(e.kind())
                                .isEqualTo(OrderException.Kind.INVALID_STATE_TRANSITION))
                        .hasMessage("Invalid order state transition");
            }
        }
    }

    @Test
    void initializedIsNeverATarget() {
        // A second OrderInitialized is refused before the table, as AlreadyInitialized
        for (Map<OrderEventType, OrderStatus> row : OrderStatusTransitions.rules().values()) {
            assertThat(row).doesNotContainKey(OrderEventType.INITIALIZED);
        }
    }

    @Test
    void rulesAreUnmodifiable() {
        assertThatThrownBy(() -> OrderStatusTransitions.rules().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> OrderStatusTransitions.rules().get(OrderStatus.ACCEPTED)
                .clear()).isInstanceOf(UnsupportedOperationException.class);
    }
}
