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

import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Venue;
import java.util.HashMap;

/**
 * Topic and endpoint names ({@code MessagingSwitchboard}). The per-instrument names are built
 * once and cached; the caches are only looked up, never iterated. Names for types outside this
 * step's scope (books, pipelines, custom data, option data, signals, connection state and
 * reconciliation) join with their phases.
 */
public final class Switchboard {

    /** {@code clock.time_event}: time events, as the bus tap records them. */
    public static final Topic TIME_EVENT_TOPIC = Topic.of("clock.time_event");
    /** {@code data.response}. */
    public static final Topic DATA_RESPONSE_TOPIC = Topic.of("data.response");
    /** {@code events.risk}. */
    public static final Topic RISK_EVENTS_TOPIC = Topic.of("events.risk");
    /** {@code commands.system.shutdown}. */
    public static final Topic SHUTDOWN_SYSTEM_TOPIC = Topic.of("commands.system.shutdown");

    public static final Endpoint DATA_ENGINE_EXECUTE = Endpoint.of("DataEngine.execute");
    public static final Endpoint DATA_ENGINE_QUEUE_EXECUTE =
            Endpoint.of("DataEngine.queue_execute");
    public static final Endpoint DATA_ENGINE_PROCESS = Endpoint.of("DataEngine.process");
    public static final Endpoint DATA_ENGINE_PROCESS_DATA = Endpoint.of("DataEngine.process_data");
    public static final Endpoint DATA_ENGINE_RESPONSE = Endpoint.of("DataEngine.response");
    public static final Endpoint EXEC_ENGINE_EXECUTE = Endpoint.of("ExecEngine.execute");
    public static final Endpoint EXEC_ENGINE_QUEUE_EXECUTE =
            Endpoint.of("ExecEngine.queue_execute");
    public static final Endpoint EXEC_ENGINE_PROCESS = Endpoint.of("ExecEngine.process");
    public static final Endpoint EXEC_ENGINE_RECONCILE_EXECUTION_REPORT =
            Endpoint.of("ExecEngine.reconcile_execution_report");
    public static final Endpoint RISK_ENGINE_EXECUTE = Endpoint.of("RiskEngine.execute");
    public static final Endpoint RISK_ENGINE_QUEUE_EXECUTE =
            Endpoint.of("RiskEngine.queue_execute");
    public static final Endpoint RISK_ENGINE_PROCESS = Endpoint.of("RiskEngine.process");
    public static final Endpoint ORDER_EMULATOR_EXECUTE = Endpoint.of("OrderEmulator.execute");
    public static final Endpoint PORTFOLIO_UPDATE_ACCOUNT =
            Endpoint.of("Portfolio.update_account");
    public static final Endpoint PORTFOLIO_UPDATE_ORDER = Endpoint.of("Portfolio.update_order");

    private final HashMap<InstrumentId, Topic> quoteTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> tradeTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> markPriceTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> indexPriceTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> fundingRateTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> fundingSettlementTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> instrumentTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> instrumentStatusTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> instrumentCloseTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderSubmittedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderRejectedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderPendingUpdateTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderPendingCancelTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderModifyDeniedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderModifyRejectedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderCancelDeniedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderCancelRejectedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderCanceledTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderFilledTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderFillVoidedTopics = new HashMap<>();
    private final HashMap<InstrumentId, Topic> orderFillDeclinedTopics = new HashMap<>();
    private final HashMap<BarType, Topic> barTopics = new HashMap<>();
    private final HashMap<Venue, Topic> instrumentsTopics = new HashMap<>();
    private final HashMap<Venue, Pattern> instrumentsPatterns = new HashMap<>();
    private final HashMap<StrategyId, Topic> eventOrderTopics = new HashMap<>();
    private final HashMap<StrategyId, Topic> eventPositionTopics = new HashMap<>();
    private final HashMap<ClientOrderId, Topic> snapshotOrderTopics = new HashMap<>();
    private final HashMap<PositionId, Topic> snapshotPositionTopics = new HashMap<>();

    /** {@code data.quotes.{venue}.{symbol}}. */
    public Topic quotesTopic(InstrumentId instrumentId) {
        return quoteTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.quotes." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.trades.{venue}.{symbol}}. */
    public Topic tradesTopic(InstrumentId instrumentId) {
        return tradeTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.trades." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.mark_prices.{venue}.{symbol}}. */
    public Topic markPriceTopic(InstrumentId instrumentId) {
        return markPriceTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.mark_prices." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.index_prices.{venue}.{symbol}}. */
    public Topic indexPriceTopic(InstrumentId instrumentId) {
        return indexPriceTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.index_prices." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.funding_rates.{venue}.{symbol}}. */
    public Topic fundingRateTopic(InstrumentId instrumentId) {
        return fundingRateTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.funding_rates." + id.venue() + "." + id.symbol()));
    }

    /** {@code events.funding_settlements.{venue}.{symbol}}. */
    public Topic fundingSettlementTopic(InstrumentId instrumentId) {
        return fundingSettlementTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("events.funding_settlements." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.instrument.{venue}.{symbol}}. */
    public Topic instrumentTopic(InstrumentId instrumentId) {
        return instrumentTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.instrument." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.status.{venue}.{symbol}}. */
    public Topic instrumentStatusTopic(InstrumentId instrumentId) {
        return instrumentStatusTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.status." + id.venue() + "." + id.symbol()));
    }

    /** {@code data.close.{venue}.{symbol}}. */
    public Topic instrumentCloseTopic(InstrumentId instrumentId) {
        return instrumentCloseTopics.computeIfAbsent(instrumentId,
                id -> Topic.of("data.close." + id.venue() + "." + id.symbol()));
    }

    /** {@code events.order_submitted.{instrumentId}}. */
    public Topic orderSubmittedTopic(InstrumentId instrumentId) {
        return orderSubmittedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_submitted." + id));
    }

    /** {@code events.order_rejected.{instrumentId}}. */
    public Topic orderRejectedTopic(InstrumentId instrumentId) {
        return orderRejectedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_rejected." + id));
    }

    /** {@code events.order_pending_update.{instrumentId}}. */
    public Topic orderPendingUpdateTopic(InstrumentId instrumentId) {
        return orderPendingUpdateTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_pending_update." + id));
    }

    /** {@code events.order_pending_cancel.{instrumentId}}. */
    public Topic orderPendingCancelTopic(InstrumentId instrumentId) {
        return orderPendingCancelTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_pending_cancel." + id));
    }

    /** {@code events.order_modify_denied.{instrumentId}}. */
    public Topic orderModifyDeniedTopic(InstrumentId instrumentId) {
        return orderModifyDeniedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_modify_denied." + id));
    }

    /** {@code events.order_modify_rejected.{instrumentId}}. */
    public Topic orderModifyRejectedTopic(InstrumentId instrumentId) {
        return orderModifyRejectedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_modify_rejected." + id));
    }

    /** {@code events.order_cancel_denied.{instrumentId}}. */
    public Topic orderCancelDeniedTopic(InstrumentId instrumentId) {
        return orderCancelDeniedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_cancel_denied." + id));
    }

    /** {@code events.order_cancel_rejected.{instrumentId}}. */
    public Topic orderCancelRejectedTopic(InstrumentId instrumentId) {
        return orderCancelRejectedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_cancel_rejected." + id));
    }

    /** {@code events.order_canceled.{instrumentId}}. */
    public Topic orderCanceledTopic(InstrumentId instrumentId) {
        return orderCanceledTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_canceled." + id));
    }

    /** {@code events.order_filled.{instrumentId}}. */
    public Topic orderFilledTopic(InstrumentId instrumentId) {
        return orderFilledTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_filled." + id));
    }

    /** {@code events.order_fill_voided.{instrumentId}}. */
    public Topic orderFillVoidedTopic(InstrumentId instrumentId) {
        return orderFillVoidedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_fill_voided." + id));
    }

    /** {@code events.order_fill_declined.{instrumentId}}. */
    public Topic orderFillDeclinedTopic(InstrumentId instrumentId) {
        return orderFillDeclinedTopics.computeIfAbsent(instrumentId, id -> Topic.of("events.order_fill_declined." + id));
    }

    /** {@code data.bars.{barType}}. */
    public Topic barsTopic(BarType barType) {
        return barTopics.computeIfAbsent(barType, type -> Topic.of("data.bars." + type));
    }

    /** {@code data.instrument.{venue}}. */
    public Topic instrumentsTopic(Venue venue) {
        return instrumentsTopics.computeIfAbsent(venue, v -> Topic.of("data.instrument." + v));
    }

    /** {@code data.instrument.{venue}.*}: every instrument of the venue. */
    public Pattern instrumentsPattern(Venue venue) {
        return instrumentsPatterns.computeIfAbsent(venue,
                v -> Pattern.of("data.instrument." + v + ".*"));
    }

    /** {@code events.order.{strategyId}}: the order events of a strategy. */
    public Topic eventOrderTopic(StrategyId strategyId) {
        return eventOrderTopics.computeIfAbsent(strategyId,
                id -> Topic.of("events.order." + id));
    }

    /** {@code events.position.{strategyId}}: the position events of a strategy. */
    public Topic eventPositionTopic(StrategyId strategyId) {
        return eventPositionTopics.computeIfAbsent(strategyId,
                id -> Topic.of("events.position." + id));
    }

    /** {@code snapshots.order.{clientOrderId}}. */
    public Topic snapshotOrderTopic(ClientOrderId clientOrderId) {
        return snapshotOrderTopics.computeIfAbsent(clientOrderId,
                id -> Topic.of("snapshots.order." + id));
    }

    /** {@code snapshots.position.{positionId}}. */
    public Topic snapshotPositionTopic(PositionId positionId) {
        return snapshotPositionTopics.computeIfAbsent(positionId,
                id -> Topic.of("snapshots.position." + id));
    }
}
