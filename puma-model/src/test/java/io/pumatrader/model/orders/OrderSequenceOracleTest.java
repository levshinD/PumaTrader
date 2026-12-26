// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.orders;

import static io.pumatrader.model.orders.OrderTestKit.event;
import static io.pumatrader.model.orders.OrderTestKit.fill;
import static io.pumatrader.model.orders.OrderTestKit.order;
import static io.pumatrader.model.orders.OrderTestKit.px;
import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Replays the scripted sequences of {@code oracle/order_sequences.py} and compares every step
 * with what NautilusTrader produced: whether the event was refused and with which message, the
 * status, quantities, average price, close time and the order's {@code Display}. Where the
 * oracle wheel is behind the pinned commit, {@code order-sequences-pinned.tsv} holds the pinned
 * result, with the upstream tests that pin it.
 */
class OrderSequenceOracleTest {

    private static final String RESOURCE = "/oracle/order-sequences.tsv";
    private static final String PINNED = "/oracle/order-sequences-pinned.tsv";
    private static final VenueOrderId VENUE_ORDER_ID = new VenueOrderId("V-001");
    private static final AccountId ACCOUNT_ID = new AccountId("SIM-001");

    record Row(String type, String action, String outcome, String status, String quantity,
            String filled, String leaves, String avgPx, String tsClosed, String display) { }

    static List<String[]> read(String resource) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                OrderSequenceOracleTest.class.getResourceAsStream(resource), resource);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t", -1)).toList();
        }
    }

    static Row row(String[] c) {
        return new Row(c[1], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10], c[11]);
    }

    /**
     * The oracle's rows, with the pinned rows in place of the ones where the wheel is behind the
     * pinned commit. A pinned row that the oracle already matches is stale and fails here.
     */
    static Stream<Arguments> cases() throws IOException {
        Map<String, Row> pinned = new LinkedHashMap<>();
        for (String[] c : read(PINNED)) {
            pinned.put(c[0] + "#" + c[2], row(c));
        }
        Map<String, List<Row>> cases = new LinkedHashMap<>();
        for (String[] c : read(RESOURCE)) {
            Row oracle = row(c);
            Row expected = pinned.remove(c[0] + "#" + c[2]);
            if (expected != null) {
                assertThat(expected).as("pinned row %s step %s now matches the oracle", c[0], c[2])
                        .isNotEqualTo(oracle);
            }
            cases.computeIfAbsent(c[0], k -> new ArrayList<>())
                    .add(expected == null ? oracle : expected);
        }
        assertThat(pinned).as("pinned rows with no oracle row").isEmpty();
        assertThat(cases).hasSizeGreaterThanOrEqualTo(20);
        return cases.entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    static OrderBase newOrder(String type) {
        OrderType kind = switch (type) {
            case "market" -> OrderType.MARKET;
            case "limit" -> OrderType.LIMIT;
            case "stop_market" -> OrderType.STOP_MARKET;
            case "stop_limit" -> OrderType.STOP_LIMIT;
            default -> throw new IllegalArgumentException(type);
        };
        return order(kind).clientOrderId(new ClientOrderId("O-19700101-000000-001-001-1"))
                .quantity("100").price("1.00000").triggerPrice("1.10000").build();
    }

    static OrderEvent toEvent(Order order, String action, long ts) {
        String[] args = action.split(":", -1);
        var e = event(order).account(ACCOUNT_ID).ts(ts).tsInit(ts);
        return switch (args[0]) {
            case "submit" -> e.submitted();
            case "accept" -> e.venueOrderId(VENUE_ORDER_ID).accepted();
            case "reject" -> e.rejected();
            case "deny" -> e.denied();
            case "emulate" -> e.emulated();
            case "release" -> e.released();
            case "cancel" -> e.canceled();
            case "expire" -> e.expired();
            case "trigger" -> e.triggered();
            case "pending_update" -> e.pendingUpdate();
            case "pending_cancel" -> e.pendingCancel();
            case "modify_rejected" -> e.modifyRejected();
            case "cancel_rejected" -> e.cancelRejected();
            case "update" -> {
                e.quantity(args[1]);
                for (int i = 2; i < args.length; i++) {
                    String[] option = args[i].split("=", -1);
                    switch (option[0]) {
                        case "price" -> e.price(px(option[1]));
                        case "trigger" -> e.triggerPrice(px(option[1]));
                        case "reconciliation" -> e.reconciliation(true);
                        default -> throw new IllegalArgumentException(action);
                    }
                }
                yield e.updated();
            }
            case "fill" -> fill(order).lastQty(args[1]).lastPx(args[2]).tradeId(args[3])
                    .venueOrderId(VENUE_ORDER_ID.value()).account(ACCOUNT_ID.value()).withoutPositionId()
                    .withoutCommission().ts(ts).build();
            case "void" -> {
                List<String> flags = List.of(args).subList(4, args.length);
                yield OrderTestKit.specVoid(order).venueOrderId(VENUE_ORDER_ID)
                        .accountId(ACCOUNT_ID).liquiditySide(LiquiditySide.MAKER)
                        .orderType(order.orderType()).voidedQty(args[1]).lastPx(args[2])
                        .tradeId(args[3]).reopened(flags.contains("reopened"))
                        .reconciliation(flags.contains("reconciliation")).ts(ts).build();
            }
            default -> throw new IllegalArgumentException(action);
        };
    }

    static String text(@Nullable Object value) {
        return value == null ? "None" : value.toString();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void matchesTheOracle(String name, List<Row> rows) {
        OrderBase order = newOrder(rows.getFirst().type());
        for (int step = 0; step < rows.size(); step++) {
            Row expected = rows.get(step);
            String outcome = "ok";
            if (step > 0) {
                try {
                    order.apply(toEvent(order, expected.action(), step * 10L));
                } catch (OrderException e) {
                    outcome = e.getMessage();
                }
            }
            Row actual = new Row(expected.type(), expected.action(), outcome,
                    order.status().name(), order.quantity().toString(),
                    order.filledQty().toString(), order.leavesQty().toString(),
                    text(order.avgPx()), text(order.tsClosed()), order.toString());
            assertThat(actual).as("%s step %d: %s", name, step, expected.action())
                    .isEqualTo(expected);
        }
        assertThat(OrderTestKit.state(OrderTestKit.replay(order)))
                .isEqualTo(OrderTestKit.state(order));
    }
}
