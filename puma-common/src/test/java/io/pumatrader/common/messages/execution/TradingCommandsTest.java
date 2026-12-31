// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/execution/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.messages.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.ParamValue;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.ExecAlgorithmId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.OrderListId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.orders.MutableOrder;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.orders.OrderList;
import io.pumatrader.model.orders.OrderTestKit;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Upstream's trading command tests from {@code mod.rs} and {@code cancel.rs}, and those marked as
 * added. Skipped: the serialization tests (phase 6) and the execution report test (phase 3).
 */
class TradingCommandsTest {

    private static final TraderId TRADER = new TraderId("TRADER-001");
    private static final ClientId CLIENT = new ClientId("EXTERNAL");
    private static final StrategyId STRATEGY = new StrategyId("STRATEGY-001");
    private static final InstrumentId AUDUSD = InstrumentId.parse("AUD/USD.SIM");
    private static final long TS_INIT = 1_000_000_000L;
    private static final Order ORDER =
            OrderTestKit.limit().clientOrderId("O-001").price("1.00000").build();
    private static final OrderInitialized INIT = ORDER.toInitEvent();
    private static final ClientOrderId ORDER_ID = ORDER.clientOrderId();

    private static UUID4 uuid(int n) {
        return OrderTestKit.uuid(n);
    }

    private static OrderList list(ClientOrderId... ids) {
        return new OrderList(new OrderListId("OL-001"), AUDUSD, STRATEGY, List.of(ids), TS_INIT);
    }

    private static SubmitOrderList submitList(OrderList list, List<OrderInitialized> inits) {
        return new SubmitOrderList(
                TRADER, CLIENT, STRATEGY, list, inits, null, null, null, uuid(2), TS_INIT, null);
    }

    private static ModifyOrder modify(
            @Nullable VenueOrderId venueOrderId, @Nullable Quantity quantity,
            @Nullable Price price, @Nullable Price triggerPrice) {
        return new ModifyOrder(TRADER, CLIENT, STRATEGY, AUDUSD, ORDER_ID, venueOrderId, quantity,
                price, triggerPrice, uuid(3), TS_INIT, null, null);
    }

    private static CancelOrder cancel(@Nullable VenueOrderId venueOrderId) {
        return new CancelOrder(TRADER, CLIENT, STRATEGY, AUDUSD, ORDER_ID, venueOrderId, uuid(5),
                TS_INIT, null, null);
    }

    private static CancelAllOrders cancelAll(@Nullable OrderSide side) {
        return new CancelAllOrders(
                TRADER, CLIENT, STRATEGY, AUDUSD, side, uuid(7), TS_INIT, null, null);
    }

    private static QueryOrder query(@Nullable VenueOrderId venueOrderId, @Nullable Params params) {
        return new QueryOrder(TRADER, CLIENT, STRATEGY, AUDUSD, ORDER_ID, venueOrderId, uuid(8),
                TS_INIT, params, null);
    }

    private static QueryAccount queryAccount(@Nullable ClientId clientId) {
        return new QueryAccount(
                TRADER, clientId, new AccountId("SIM-001"), uuid(9), TS_INIT, null, null);
    }

    /** One of each, as upstream's {@code trading_commands}. */
    private static List<TradingCommand> commands() {
        return List.of(
                new SubmitOrder(TRADER, CLIENT, STRATEGY, AUDUSD, ORDER_ID, INIT, null, null, null,
                        uuid(1), TS_INIT, null),
                submitList(list(ORDER_ID), List.of(INIT)),
                modify(null, null, null, null),
                new BatchModifyOrders(TRADER, CLIENT, STRATEGY, AUDUSD,
                        List.of(modify(null, null, null, null)), uuid(4), TS_INIT, null, null),
                cancel(null),
                new BatchCancelOrders(TRADER, CLIENT, STRATEGY, AUDUSD, List.of(cancel(null)),
                        uuid(6), TS_INIT, null, null),
                cancelAll(null),
                query(null, null),
                queryAccount(CLIENT));
    }

    // --- mod.rs ---------------------------------------------------------------------------------

    /**
     * Upstream's {@code trading_command_display_delegates_to_inner}. The Java command is the
     * inner value, so this pins the text of each.
     */
    @Test
    void displayOfEachCommand() {
        assertThat(commands()).extracting(TradingCommand::toString).containsExactly(
                "SubmitOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, position_id=None)",
                "SubmitOrderList(instrument_id=AUD/USD.SIM, order_list=OL-001, position_id=None)",
                "ModifyOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=None, quantity=None, price=None, trigger_price=None)",
                "BatchModifyOrders(instrument_id=AUD/USD.SIM, modifies=1)",
                "CancelOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=None)",
                "BatchCancelOrders(instrument_id=AUD/USD.SIM, cancels=1)",
                "CancelAllOrders(instrument_id=AUD/USD.SIM, order_side=NO_ORDER_SIDE)",
                "QueryOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=None)",
                "QueryAccount(client_id=Some(\"EXTERNAL\"), account_id=SIM-001)");
    }

    @Test
    void accessorsReportTheInnerIdentity() {
        for (TradingCommand command : commands()) {
            assertThat(command.traderId()).isEqualTo(TRADER);
            assertThat(command.clientId()).isEqualTo(CLIENT);
            assertThat(command.tsInit()).isEqualTo(TS_INIT);
            assertThat(command.params()).isNull();
            assertThat(command.causationId()).isNull();
            if (command instanceof QueryAccount) {
                assertThat(command.strategyId()).isNull();
            } else {
                assertThat(command.strategyId()).isEqualTo(STRATEGY);
                assertThat(command.instrumentId()).isEqualTo(AUDUSD);
            }
        }
    }

    @Test
    void paramsExposeTheInnerParams() {
        Params params = Params.of("reduce_only", new ParamValue.Text("true"));
        TradingCommand command = query(null, params);

        assertThat(command.params()).isEqualTo(params);
    }

    @Test
    void instrumentIdThrowsForQueryAccount() {
        assertThatThrownBy(() -> queryAccount(CLIENT).instrumentId())
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("No instrument ID for command");
    }

    // --- cancel.rs ------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"BUY, BUY", ", NO_ORDER_SIDE"})
    void cancelAllOrdersDisplay(@Nullable OrderSide side, String expected) {
        assertThat(cancelAll(side)).hasToString(
                "CancelAllOrders(instrument_id=AUD/USD.SIM, order_side=" + expected + ")");
    }

    @Test
    void batchCancelOrdersDisplay() {
        BatchCancelOrders command = new BatchCancelOrders(TRADER, null, STRATEGY, AUDUSD,
                List.of(cancel(null), cancel(null)), uuid(1), 0, null, null);

        assertThat(command)
                .hasToString("BatchCancelOrders(instrument_id=AUD/USD.SIM, cancels=2)");
    }

    // --- Added ----------------------------------------------------------------------------------

    @Test
    void displayWithOptionalValues() {
        VenueOrderId venueOrderId = new VenueOrderId("V-001");
        PositionId positionId = new PositionId("P-001");

        assertThat(modify(venueOrderId, Quantity.parse("2"), Price.parse("1.25"),
                Price.parse("1.20"))).hasToString(
                "ModifyOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=Some(\"V-001\"), quantity=2, price=1.25, "
                        + "trigger_price=1.20)");
        assertThat(cancel(venueOrderId)).hasToString(
                "CancelOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=Some(\"V-001\"))");
        assertThat(query(venueOrderId, null)).hasToString(
                "QueryOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "venue_order_id=Some(\"V-001\"))");
        assertThat(queryAccount(null))
                .hasToString("QueryAccount(client_id=None, account_id=SIM-001)");
        assertThat(SubmitOrder.fromOrder(ORDER, TRADER, null, positionId, uuid(1), 0)).hasToString(
                "SubmitOrder(instrument_id=AUD/USD.SIM, client_order_id=O-001, "
                        + "position_id=P-001)");
        assertThat(new SubmitOrderList(TRADER, null, STRATEGY, list(ORDER_ID), List.of(INIT), null,
                positionId, null, uuid(1), 0, null)).hasToString(
                "SubmitOrderList(instrument_id=AUD/USD.SIM, order_list=OL-001, "
                        + "position_id=P-001)");
    }

    /** The definition is the order as it is now, not the one it started with. */
    @Test
    void fromOrderTakesTheOrdersCurrentFields() {
        MutableOrder order = OrderTestKit.accepted(OrderTestKit.limit()
                .clientOrderId("O-002")
                .price("1.00000")
                .quantity("10")
                .execAlgorithmId(new ExecAlgorithmId("TWAP"))
                .execSpawnId(new ClientOrderId("O-002"))
                .build());
        order.apply(OrderTestKit.event(order).quantity(Quantity.parse("20")).updated());

        SubmitOrder command = SubmitOrder.fromOrder(
                order, TRADER, CLIENT, new PositionId("P-001"), uuid(1), TS_INIT);

        assertThat(command).isEqualTo(new SubmitOrder(TRADER, CLIENT, order.strategyId(),
                order.instrumentId(), order.clientOrderId(), order.toInitEvent(),
                new ExecAlgorithmId("TWAP"), new PositionId("P-001"), null, uuid(1), TS_INIT,
                null));
        assertThat(command.orderInit().quantity()).isEqualTo(Quantity.parse("20"));
    }

    @Test
    void submitOrderListRefusesInitsThatDoNotMatch() {
        Order secondOrder = OrderTestKit.limit().clientOrderId("O-002").price("1.00000").build();
        OrderInitialized second = secondOrder.toInitEvent();
        OrderList list = list(ORDER_ID, second.clientOrderId());

        assertThat(submitList(list, List.of(INIT, second)).orderInits())
                .containsExactly(INIT, second);
        assertThatThrownBy(() -> submitList(list, List.of(INIT)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("order_inits.len()");
        assertThatThrownBy(() -> submitList(list, List.of(second, INIT)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("order_init.client_order_id");
    }

    @Test
    void batchesCopyTheirLists() {
        List<CancelOrder> cancels = new ArrayList<>(List.of(cancel(null)));
        BatchCancelOrders command = new BatchCancelOrders(
                TRADER, null, STRATEGY, AUDUSD, cancels, uuid(1), 0, null, null);

        cancels.clear();

        assertThat(command.cancels()).containsExactly(cancel(null));
    }
}
