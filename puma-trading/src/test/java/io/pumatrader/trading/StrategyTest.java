// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/strategy/core.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.trading;

import static io.pumatrader.model.orders.OrderTestKit.px;
import static io.pumatrader.model.orders.OrderTestKit.qty;
import static io.pumatrader.trading.StrategyFixture.ACCOUNT;
import static io.pumatrader.trading.StrategyFixture.BTCUSDT;
import static io.pumatrader.trading.StrategyFixture.STRATEGY;
import static io.pumatrader.trading.StrategyFixture.TRADER;
import static io.pumatrader.trading.StrategyFixture.accepted;
import static io.pumatrader.trading.StrategyFixture.market;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.component.ComponentState;
import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.messages.execution.QueryAccount;
import io.pumatrader.common.messages.execution.QueryOrder;
import io.pumatrader.core.Params;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.orders.Order;
import io.pumatrader.model.position.PositionTestKit;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's {@code StrategyCore} tests and general {@code Strategy} tests, and added ones. */
class StrategyTest {

    private static final StrategyId XNAS = new StrategyId("ExampleStrategy-XNAS");

    private final StrategyFixture fx = new StrategyFixture();

    private static TestStrategy strategy(@Nullable StrategyId id, @Nullable String tag) {
        return new TestStrategy(StrategyConfig.builder().strategyId(id).orderIdTag(tag).build());
    }

    // -- IDs -------------------------------------------------------------------------------------

    /** {@code test_strategy_core_new}, {@code test_strategy_creation}, {@code …_unregistered}. */
    @Test
    void newStrategy() {
        TestStrategy strategy = new TestStrategy(StrategyFixture.config().build());

        assertThat(strategy.strategyConfig()).isEqualTo(StrategyFixture.config().build());
        assertThat(strategy.strategyId()).isEqualTo(STRATEGY);
        assertThat(strategy.componentId().value()).isEqualTo("TEST-001");
        assertThat(strategy.orderIdTag()).isEqualTo("001");
        assertThat(strategy.isRegistered()).isFalse();
        assertThat(strategy.hooks).isEmpty();
    }

    /** {@code …_without_configured_id_…}: here the class names the strategy at once. */
    @Test
    void withoutAnIdTheClassNamesTheStrategy() {
        assertThat(new TestStrategy().strategyId().value()).isEqualTo("TestStrategy-000");
        assertThat(strategy(null, "T01").strategyId().value()).isEqualTo("TestStrategy-T01");
        assertThat(strategy(null, "T01").componentId().value()).isEqualTo("TestStrategy-T01");
        assertThat(new TestStrategy() {}.strategyId().value()).isEqualTo("TestStrategy-000");
    }

    @Test
    void theTagIsAddedToTheId() {
        TestStrategy strategy = strategy(XNAS, "T01");

        assertThat(strategy.strategyId().value()).isEqualTo("ExampleStrategy-XNAS-T01");
        assertThat(strategy.componentId().value()).isEqualTo("ExampleStrategy-XNAS-T01");
        assertThat(strategy.strategyConfig().strategyId()).isEqualTo(XNAS);
        assertThat(strategy.orderIdTag()).isEqualTo("T01");
    }

    /** {@code …_uses_strategy_tag_when_…_omitted} and {@code …_accepts_usable_order_id_tag}. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "None", "XNAS"})
    void anUnsetOrEqualTagLeavesTheIdAlone(String tag) {
        TestStrategy strategy = strategy(XNAS, tag);

        assertThat(strategy.strategyId()).isEqualTo(XNAS);
        assertThat(strategy.orderIdTag()).isEqualTo("XNAS");
    }

    /** The two rejections of a tag and their panic forms. */
    @Test
    void aBadTagIsRefused() {
        assertThatThrownBy(() -> strategy(new StrategyId("HyphenTagStrategy-A-B"), "A-B"))
                .hasMessageContaining(
                        "`order_id_tag` cannot contain the '-' strategy ID separator, was 'A-B'");
        assertThatThrownBy(() -> strategy(XNAS, "T01\u20ac"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invalid string for 'value' contained a non-ASCII char, was "
                        + "'ExampleStrategy-XNAS-T01\u20ac'");
    }

    // -- Registration ----------------------------------------------------------------------------

    /** {@code test_strategy_core_register} and {@code test_strategy_registration}. */
    @Test
    void registration() {
        TestStrategy strategy = fx.strategy();

        assertThat(strategy.isRegistered()).isTrue();
        assertThat(strategy.state()).isEqualTo(ComponentState.READY);
        assertThat(strategy.factory().traderId()).isEqualTo(TRADER);
        assertThat(strategy.factory().strategyId()).isEqualTo(STRATEGY);
    }

    @Test
    void theTagIsInTheOrderIds() {
        OrderFactory orders = fx.register(strategy(XNAS, "T01")).factory();

        assertThat(orders.generateClientOrderId().value())
                .isEqualTo("O-19700101-000000-001-T01-1");
        assertThat(orders.generateOrderListId().value())
                .isEqualTo("OL-19700101-000000-001-T01-1");
    }

    /** {@code …_order_api_creates_orders} and {@code …_order_api_generates_ids}. */
    @Test
    void theFactoryBuildsOrders() {
        OrderFactory orders = fx.strategy().factory();

        Order market = orders.market(BTCUSDT, OrderSide.BUY, qty("1.0")).build();
        Order limit = orders.limit(BTCUSDT, OrderSide.SELL, qty("2.0"), px("100.00")).build();

        assertThat(market.orderType()).isEqualTo(OrderType.MARKET);
        assertThat(market.strategyId()).isEqualTo(STRATEGY);
        assertThat(market.clientOrderId().value()).isEqualTo("O-19700101-000000-001-001-1");
        assertThat(limit.orderType()).isEqualTo(OrderType.LIMIT);
        assertThat(limit.clientOrderId().value()).isEqualTo("O-19700101-000000-001-001-2");
        assertThat(orders.generateOrderListId().value())
                .isEqualTo("OL-19700101-000000-001-001-1");
    }

    @Test
    void theFactoryBuildsBrackets() {
        List<Order> orders = fx.strategy().factory()
                .bracket(BTCUSDT, OrderSide.BUY, qty("1.0"))
                .tpPrice(px("110.00")).slTriggerPrice(px("90.00")).build();

        assertThat(orders).extracting(Order::orderType)
                .containsExactly(OrderType.MARKET, OrderType.STOP_MARKET, OrderType.LIMIT);
        assertThat(orders).extracting(Order::orderListId).doesNotContainNull();
        assertThat(orders.stream().map(Order::orderListId).distinct()).hasSize(1);
    }

    /** Added: the config reaches the ID generator. */
    @Test
    void orderIdsFollowTheConfig() {
        var plain = fx.register(new TestStrategy(
                StrategyFixture.config().useHyphensInClientOrderIds(false).build()));
        assertThat(plain.factory().generateClientOrderId().value())
                .isEqualTo("O197001010000000010011");

        var uuids = new StrategyFixture().register(new TestStrategy(
                StrategyFixture.config().useUuidClientOrderIds(true).build()));
        assertThat(uuids.factory().generateClientOrderId().value()).hasSize(36);
    }

    /** {@code test_start_restores_order_id_count_when_strategy_overrides_on_start}. */
    @Test
    void startRestoresTheOrderIdCount() {
        fx.cached(market("O-19700101-000000-001-001-3"));
        TestStrategy strategy = fx.strategy();

        strategy.start();

        assertThat(strategy.factory().generateClientOrderId().value())
                .isEqualTo("O-19700101-000000-001-001-4");
    }

    /** Added: the counts are ready when {@code onStart} runs. */
    @Test
    void theCountIsRestoredBeforeOnStart() {
        fx.cached(market("O-19700101-000000-001-001-3"));
        var ids = new ArrayList<String>();
        fx.register(new TestStrategy(StrategyFixture.config().build()) {
            @Override
            protected void onStart() {
                ids.add(orderFactory().generateClientOrderId().value());
            }
        }).start();

        assertThat(ids).containsExactly("O-19700101-000000-001-001-4");
    }

    /** {@code test_submit_order_errors_when_strategy_not_registered}, for every command. */
    @Test
    void commandsNeedARegistration() {
        TestStrategy strategy = new TestStrategy();
        ClientOrderId id = new ClientOrderId("O-1");
        List<Runnable> commands = List.of(
                () -> strategy.submitOrder(market("O-1")),
                () -> strategy.submitOrderList(List.of(market("O-1"))),
                () -> strategy.modifyOrder(id, qty("1"), null, null),
                () -> strategy.modifyOrders(List.of(), null, null),
                () -> strategy.cancelOrder(id),
                () -> strategy.cancelOrders(List.of(id), null, null),
                () -> strategy.cancelAllOrders(BTCUSDT, null, null, true, null),
                () -> strategy.closePosition(PositionTestKit.stubPositionLong()),
                () -> strategy.closeAllPositions(BTCUSDT, null, CloseOptions.DEFAULT),
                () -> strategy.queryAccount(ACCOUNT, null, null),
                () -> strategy.queryOrder(market("O-1"), null, null),
                strategy::factory);

        assertThat(commands).allSatisfy(command -> assertThatThrownBy(command::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Strategy not registered: trader_id is not set"));
    }

    // -- Queries ---------------------------------------------------------------------------------

    /** The four {@code test_query_*} tests. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "BINANCE")
    void queriesGoToTheExecutionEngine(String client) {
        TestStrategy strategy = fx.strategy();
        ClientId clientId = client == null ? null : new ClientId(client);
        Params params = Params.builder().put("key", 1).build();
        Order order = accepted(market("O-1"));

        strategy.queryAccount(ACCOUNT, clientId, params);
        strategy.queryOrder(order, clientId, params);

        assertThat(fx.risk).isEmpty();
        assertThat(fx.exec).hasSize(2);
        assertThat(fx.exec.get(0)).isInstanceOfSatisfying(QueryAccount.class, query -> {
            assertThat(query.traderId()).isEqualTo(TRADER);
            assertThat(query.accountId()).isEqualTo(ACCOUNT);
            assertThat(query.clientId()).isEqualTo(clientId);
            assertThat(query.params()).isEqualTo(params);
        });
        assertThat(fx.exec.get(1)).isInstanceOfSatisfying(QueryOrder.class, query -> {
            assertThat(query.strategyId()).isEqualTo(STRATEGY);
            assertThat(query.instrumentId()).isEqualTo(BTCUSDT);
            assertThat(query.clientOrderId()).isEqualTo(order.clientOrderId());
            assertThat(query.venueOrderId()).isEqualTo(order.venueOrderId());
            assertThat(query.clientId()).isEqualTo(clientId);
            assertThat(query.params()).isEqualTo(params);
        });
    }

    /** Added: {@code logCommands} covers the order commands. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void commandsAreLoggedIfConfigured(boolean logCommands) {
        var strategy = fx.register(new TestStrategy(
                StrategyFixture.config().logCommands(logCommands).build()));

        strategy.queryAccount(ACCOUNT, null, null);

        assertThat(fx.logged(LogLevel.INFO)).filteredOn(line -> line.startsWith("[CMD]--> "))
                .hasSize(logCommands ? 1 : 0);
    }
}
