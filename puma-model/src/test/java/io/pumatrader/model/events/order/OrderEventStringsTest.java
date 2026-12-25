// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.RustDebug;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks every event's {@code toString} ({@code Display}) and {@code toDebugString}
 * ({@code Debug}) against NautilusTrader, from {@code oracle/order_event_strings.py}. Each case
 * here builds the same event as the case of the same name in that script.
 */
class OrderEventStringsTest {

    private static final String RESOURCE = "/oracle/order-event-strings.tsv";

    private static final TraderId T = new TraderId("TRADER-001");
    private static final StrategyId S = new StrategyId("EMACross-001");
    private static final InstrumentId I = InstrumentId.parse("BTCUSDT.COINBASE");
    private static final ClientOrderId C = new ClientOrderId("O-19700101-000000-001-001-1");
    private static final VenueOrderId V = new VenueOrderId("V-001");
    private static final AccountId A = new AccountId("SIM-001");
    private static final UUID4 U = UUID4.parse("16578139-a945-4b65-b46c-bc131a15d8e7");
    private static final long TS_EVENT = 1_000;
    private static final long TS_INIT = 2_000;
    private static final Price PX = Price.parse("22000.50");
    private static final Quantity QTY = Quantity.parse("1500.25");

    static Stream<Arguments> oracleRows() throws IOException {
        return rows().stream().map(r -> Arguments.of(r[0], r[1], r[2]));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("oracleRows")
    void stringFormsMatchTheOracle(String name, String display, String debug) {
        OrderEvent event = event(name);

        assertThat(event.toString()).isEqualTo(display);
        assertThat(event.toDebugString()).isEqualTo(debug);
    }

    @Test
    void everyEventTypeHasAnOracleCase() throws IOException {
        List<String> types = rows().stream().map(r -> event(r[0]).typeName()).distinct().toList();

        assertThat(types).hasSize(OrderEvent.class.getPermittedSubclasses().length);
    }

    @Test
    void debugStrEscapesAsRust() {
        assertThat(RustDebug.str("a\"b\\c\nd\re\tf\0g\u0001h é"))
                .isEqualTo("\"a\\\"b\\\\c\\nd\\re\\tf\\0g\\u{1}h é\"");
    }

    private static List<String[]> rows() throws IOException {
        try (InputStream in = Objects.requireNonNull(
                        OrderEventStringsTest.class.getResourceAsStream(RESOURCE), RESOURCE);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            List<String[]> rows = reader.lines().map(line -> line.split("\t", -1)).toList();
            assertThat(rows).allSatisfy(r -> assertThat(r).hasSize(3));
            return rows;
        }
    }

    /** The event for an oracle case, built as {@code oracle/order_event_strings.py} builds it. */
    static OrderEvent event(String name) {
        return switch (name) {
            case "initialized.minimal" -> new OrderInitialized(T, S, I, C, OrderSide.BUY,
                    OrderType.MARKET, QTY, TimeInForce.DAY, false, false, false, false, U,
                    TS_EVENT, TS_INIT, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null);
            case "initialized.full" -> {
                Map<String, String> params = new LinkedHashMap<>();
                params.put("horizon_secs", "20");
                params.put("say \"hi\"", "a\\b");
                yield new OrderInitialized(T, S, I, C, OrderSide.SELL, OrderType.STOP_LIMIT, QTY,
                        TimeInForce.GTC, true, true, true, false, U, TS_EVENT, TS_INIT, PX, null,
                        Price.parse("21000.00"), TriggerType.LAST_PRICE, null, null, null, null,
                        null, TriggerType.BID_ASK, InstrumentId.parse("ETHUSDT.COINBASE"),
                        ContingencyType.OTO, new OrderListId("OL-1"),
                        List.of(new ClientOrderId("O-2"), new ClientOrderId("O-3")),
                        new ClientOrderId("O-0"), new ExecAlgorithmId("TWAP"), params,
                        new ClientOrderId("O-9"), List.of("tag-1", "tag-2"), null);
            }
            case "initialized.empty-lists" -> new OrderInitialized(T, S, I, C, OrderSide.BUY,
                    OrderType.LIMIT, QTY, TimeInForce.GTC, false, false, false, false, U,
                    TS_EVENT, TS_INIT, PX, null, null, null, null, null, null, null, null, null,
                    null, null, null, List.of(), null, null, Map.of(), null, List.of(), null);
            case "denied" ->
                    new OrderDenied(T, S, I, C, "RATE_LIMIT_EXCEEDED", U, TS_EVENT, TS_INIT, null);
            case "emulated" -> new OrderEmulated(T, S, I, C, U, TS_EVENT, TS_INIT, null);
            case "released" -> new OrderReleased(T, S, I, C, PX, U, TS_EVENT, TS_INIT, null);
            case "submitted" -> new OrderSubmitted(T, S, I, C, A, U, TS_EVENT, TS_INIT, null);
            case "accepted" ->
                    new OrderAccepted(T, S, I, C, V, A, U, TS_EVENT, TS_INIT, false, null);
            case "rejected" -> new OrderRejected(T, S, I, C, A, "POST_ONLY_WOULD_EXECUTE", U,
                    TS_EVENT, TS_INIT, false, true, null);
            case "canceled.minimal" ->
                    new OrderCanceled(T, S, I, C, U, TS_EVENT, TS_INIT, false, null, null, null,
                            null);
            case "canceled.full" -> new OrderCanceled(T, S, I, C, U, TS_EVENT, TS_INIT, true, V,
                    A, "not-enough-liquidity", null);
            case "expired.minimal" ->
                    new OrderExpired(T, S, I, C, U, TS_EVENT, TS_INIT, false, null, null, null);
            case "expired.full" ->
                    new OrderExpired(T, S, I, C, U, TS_EVENT, TS_INIT, false, V, A, null);
            case "triggered.minimal" ->
                    new OrderTriggered(T, S, I, C, U, TS_EVENT, TS_INIT, false, null, null, null);
            case "triggered.full" ->
                    new OrderTriggered(T, S, I, C, U, TS_EVENT, TS_INIT, false, V, A, null);
            case "pending-update.minimal" -> new OrderPendingUpdate(T, S, I, C, null, U, TS_EVENT,
                    TS_INIT, false, null, null, null);
            case "pending-update.full" -> new OrderPendingUpdate(T, S, I, C, A, U, TS_EVENT,
                    TS_INIT, false, V, null, null);
            case "pending-cancel.minimal" -> new OrderPendingCancel(T, S, I, C, null, U, TS_EVENT,
                    TS_INIT, false, null, null);
            case "pending-cancel.full" ->
                    new OrderPendingCancel(T, S, I, C, A, U, TS_EVENT, TS_INIT, false, V, null);
            case "modify-denied" -> new OrderModifyDenied(T, S, I, C, "COMMAND_NOT_SENT", U,
                    TS_EVENT, TS_INIT, V, A, null);
            case "modify-rejected.minimal" -> new OrderModifyRejected(T, S, I, C,
                    "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, false, null, null, null);
            case "modify-rejected.full" -> new OrderModifyRejected(T, S, I, C,
                    "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, false, V, A, null);
            case "cancel-denied" -> new OrderCancelDenied(T, S, I, C, "COMMAND_NOT_SENT", U,
                    TS_EVENT, TS_INIT, null, null, null);
            case "cancel-rejected.minimal" -> new OrderCancelRejected(T, S, I, C,
                    "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, false, null, null, null);
            case "cancel-rejected.full" -> new OrderCancelRejected(T, S, I, C,
                    "ORDER_DOES_NOT_EXIST", U, TS_EVENT, TS_INIT, false, V, A, null);
            case "updated.minimal" -> new OrderUpdated(T, S, I, C, null, null, QTY, null, null,
                    null, false, U, TS_EVENT, TS_INIT, false, null);
            case "updated.full" -> new OrderUpdated(T, S, I, C, V, A, QTY, PX,
                    Price.parse("21000.00"), Price.parse("20500.00"), true, U, TS_EVENT, TS_INIT,
                    false, null);
            case "filled.minimal" -> new OrderFilled(T, S, I, C, V, A, new TradeId("T-1"),
                    OrderSide.BUY, OrderType.LIMIT, QTY, PX, Currency.USDT, LiquiditySide.MAKER,
                    U, TS_EVENT, TS_INIT, false, null, null, null, null);
            case "filled.full" -> new OrderFilled(T, S, I, C, V, A, new TradeId("T-1"),
                    OrderSide.SELL, OrderType.MARKET, QTY, PX, Currency.USDT,
                    LiquiditySide.TAKER, U, TS_EVENT, TS_INIT, true, new PositionId("P-1"),
                    Money.parse("12.2 USDT"), Map.of("liquidation", "true"), null);
            case "fill-voided.minimal" -> new OrderFillVoided(T, S, I, C, V, A,
                    "CORRECTION-001", new TradeId("T-1"), QTY, null, OrderSide.BUY,
                    OrderType.MARKET, PX, Currency.USDT, LiquiditySide.TAKER, null, null, null, U,
                    TS_EVENT, TS_INIT, false, false, null);
            case "fill-voided.full" -> new OrderFillVoided(T, S, I, C, V, A, "CORRECTION-001",
                    new TradeId("T-1"), QTY, Money.parse("2.50 USDT"), OrderSide.BUY,
                    OrderType.MARKET, PX, Currency.USDT, LiquiditySide.TAKER,
                    new PositionId("P-1"), "exchange bust", Map.of("source", "venue"), U,
                    TS_EVENT, TS_INIT, true, true, null);
            default -> throw new IllegalArgumentException("unknown oracle case: " + name);
        };
    }
}
