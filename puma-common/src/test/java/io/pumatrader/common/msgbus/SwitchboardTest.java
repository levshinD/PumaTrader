// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/switchboard.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Upstream's {@code switchboard.rs} tests of the names in scope. The book, pipeline, custom,
 * queue and socket state, and reconciliation names join with their phases.
 */
class SwitchboardTest {

    private static final InstrumentId ID = InstrumentId.parse("ESZ24.XCME");

    private final Switchboard switchboard = new Switchboard();

    @Test
    void systemTopics() {
        assertThat(Switchboard.DATA_RESPONSE_TOPIC.value()).isEqualTo("data.response");
        assertThat(Switchboard.TIME_EVENT_TOPIC.value()).isEqualTo("clock.time_event");
        assertThat(Switchboard.RISK_EVENTS_TOPIC.value()).isEqualTo("events.risk");
        assertThat(Switchboard.SHUTDOWN_SYSTEM_TOPIC.value())
                .isEqualTo("commands.system.shutdown");
    }

    @Test
    void engineEndpoints() {
        assertThat(Stream.of(Switchboard.DATA_ENGINE_EXECUTE,
                Switchboard.DATA_ENGINE_QUEUE_EXECUTE, Switchboard.DATA_ENGINE_PROCESS,
                Switchboard.DATA_ENGINE_PROCESS_DATA, Switchboard.DATA_ENGINE_RESPONSE,
                Switchboard.EXEC_ENGINE_EXECUTE, Switchboard.EXEC_ENGINE_QUEUE_EXECUTE,
                Switchboard.EXEC_ENGINE_PROCESS, Switchboard.EXEC_ENGINE_RECONCILE_EXECUTION_REPORT,
                Switchboard.RISK_ENGINE_EXECUTE, Switchboard.RISK_ENGINE_QUEUE_EXECUTE,
                Switchboard.RISK_ENGINE_PROCESS, Switchboard.ORDER_EMULATOR_EXECUTE,
                Switchboard.PORTFOLIO_UPDATE_ACCOUNT, Switchboard.PORTFOLIO_UPDATE_ORDER)
                .map(Endpoint::value))
                .containsExactly("DataEngine.execute", "DataEngine.queue_execute",
                        "DataEngine.process", "DataEngine.process_data", "DataEngine.response",
                        "ExecEngine.execute", "ExecEngine.queue_execute", "ExecEngine.process",
                        "ExecEngine.reconcile_execution_report", "RiskEngine.execute",
                        "RiskEngine.queue_execute", "RiskEngine.process", "OrderEmulator.execute",
                        "Portfolio.update_account", "Portfolio.update_order");
    }

    static Stream<Arguments> instrumentTopics() {
        return Stream.of(
                Arguments.of((Function<Switchboard, Topic>) s -> s.quotesTopic(ID),
                        "data.quotes.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.tradesTopic(ID),
                        "data.trades.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.markPriceTopic(ID),
                        "data.mark_prices.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.indexPriceTopic(ID),
                        "data.index_prices.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.fundingRateTopic(ID),
                        "data.funding_rates.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.fundingSettlementTopic(ID),
                        "events.funding_settlements.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.instrumentTopic(ID),
                        "data.instrument.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.instrumentStatusTopic(ID),
                        "data.status.XCME.ESZ24"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.instrumentCloseTopic(ID),
                        "data.close.XCME.ESZ24"));
    }

    @ParameterizedTest
    @MethodSource("instrumentTopics")
    void instrumentTopic(Function<Switchboard, Topic> topic, String expected) {
        Topic first = topic.apply(switchboard);

        assertThat(first.value()).isEqualTo(expected);
        assertThat(topic.apply(switchboard)).isSameAs(first);
    }

    static Stream<Arguments> orderEventTopics() {
        return Stream.of(
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderSubmittedTopic(ID),
                        "events.order_submitted.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderRejectedTopic(ID),
                        "events.order_rejected.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderPendingUpdateTopic(ID),
                        "events.order_pending_update.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderPendingCancelTopic(ID),
                        "events.order_pending_cancel.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderModifyDeniedTopic(ID),
                        "events.order_modify_denied.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderModifyRejectedTopic(ID),
                        "events.order_modify_rejected.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderCancelDeniedTopic(ID),
                        "events.order_cancel_denied.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderCancelRejectedTopic(ID),
                        "events.order_cancel_rejected.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderCanceledTopic(ID),
                        "events.order_canceled.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderFilledTopic(ID),
                        "events.order_filled.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderFillVoidedTopic(ID),
                        "events.order_fill_voided.ESZ24.XCME"),
                Arguments.of((Function<Switchboard, Topic>) s -> s.orderFillDeclinedTopic(ID),
                        "events.order_fill_declined.ESZ24.XCME"));
    }

    @ParameterizedTest
    @MethodSource("orderEventTopics")
    void orderEventTopic(Function<Switchboard, Topic> topic, String expected) {
        assertThat(topic.apply(switchboard).value()).isEqualTo(expected);
    }

    /** {@code test_order_event_topic_does_not_match_strategy_order_pattern}. */
    @ParameterizedTest
    @MethodSource("orderEventTopics")
    void orderEventTopicDoesNotMatchStrategyOrderPattern(Function<Switchboard, Topic> topic,
            String expected) {
        assertThat(Pattern.of("events.order.*").matches(topic.apply(switchboard))).isFalse();
    }

    @Test
    void barsTopic() {
        BarType barType = BarType.parse("ESZ24.XCME-1-MINUTE-LAST-INTERNAL");

        assertThat(switchboard.barsTopic(barType).value())
                .isEqualTo("data.bars.ESZ24.XCME-1-MINUTE-LAST-INTERNAL");
    }

    @Test
    void strategyAndSnapshotTopics() {
        assertThat(switchboard.eventOrderTopic(new StrategyId("S-001")).value())
                .isEqualTo("events.order.S-001");
        assertThat(switchboard.eventPositionTopic(new StrategyId("S-001")).value())
                .isEqualTo("events.position.S-001");
        assertThat(switchboard.snapshotOrderTopic(new ClientOrderId("O-123")).value())
                .isEqualTo("snapshots.order.O-123");
        assertThat(switchboard.snapshotPositionTopic(new PositionId("P-456")).value())
                .isEqualTo("snapshots.position.P-456");
    }

    @Test
    void instrumentsPatternMatchesInstrumentTopicOfItsVenueOnly() {
        Pattern pattern = switchboard.instrumentsPattern(new Venue("XCME"));

        assertThat(pattern.value()).isEqualTo("data.instrument.XCME.*");
        assertThat(pattern.matches(switchboard.instrumentTopic(ID))).isTrue();
        assertThat(pattern.matches(switchboard.instrumentTopic(InstrumentId.parse("BTC.OTHER"))))
                .isFalse();
        assertThat(switchboard.instrumentsTopic(new Venue("XCME")).value())
                .isEqualTo("data.instrument.XCME");
        assertThat(switchboard.instrumentsPattern(new Venue("XCME"))).isSameAs(pattern);
    }
}
