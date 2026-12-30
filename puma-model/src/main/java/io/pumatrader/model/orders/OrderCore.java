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

import io.pumatrader.core.Decimal;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.enums.ContingencyType;
import io.pumatrader.model.enums.LiquiditySide;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.OrderStatus;
import io.pumatrader.model.enums.OrderType;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.enums.TimeInForce;
import io.pumatrader.model.enums.TriggerType;
import io.pumatrader.model.events.order.OrderAccepted;
import io.pumatrader.model.events.order.OrderCancelDenied;
import io.pumatrader.model.events.order.OrderCancelRejected;
import io.pumatrader.model.events.order.OrderCanceled;
import io.pumatrader.model.events.order.OrderDenied;
import io.pumatrader.model.events.order.OrderEmulated;
import io.pumatrader.model.events.order.OrderEvent;
import io.pumatrader.model.events.order.OrderExpired;
import io.pumatrader.model.events.order.OrderFillVoided;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.events.order.OrderInitialized;
import io.pumatrader.model.events.order.OrderModifyDenied;
import io.pumatrader.model.events.order.OrderModifyRejected;
import io.pumatrader.model.events.order.OrderPendingCancel;
import io.pumatrader.model.events.order.OrderPendingUpdate;
import io.pumatrader.model.events.order.OrderRejected;
import io.pumatrader.model.events.order.OrderReleased;
import io.pumatrader.model.events.order.OrderSubmitted;
import io.pumatrader.model.events.order.OrderTriggered;
import io.pumatrader.model.events.order.OrderUpdated;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The event-sourced state every order type shares, as upstream's {@code OrderCore}. Build it from
 * an {@link OrderInitialized} and change it only through {@link #apply}.
 *
 * <p>Besides the status table, it tracks the modify and cancel commands in flight: each is
 * matched to its outcome by {@code causationId}, or first in, first out when there is none, and
 * the status is restored when it resolves. Upsized quantities stay tracked until the venue
 * answers.
 *
 * <p>Mutable and owned by the engine thread (CLAUDE.md).
 */
public final class OrderCore {

    /** Tags market orders the engine creates from standalone fill reports. */
    public static final String FILL_REPORT_ORDER_TAG = "FILL_REPORT";

    /** Marks a zero limit price used to rebuild an unfilled terminal external order. */
    public static final String RECONCILIATION_PRICE_UNKNOWN_TAG = "RECONCILIATION_PRICE_UNKNOWN";

    /** The reason a local in-flight check gives when it times out an unanswered command. */
    public static final String INFLIGHT_TIMEOUT_REASON = "INFLIGHT_TIMEOUT";

    /** A modify or cancel command in flight. */
    private record PendingCommand(
            OrderStatus status, @Nullable UUID4 causationId, @Nullable Quantity quantity) {

        boolean isUpsizeAbove(Quantity current) {
            return status == OrderStatus.PENDING_UPDATE
                    && quantity != null
                    && quantity.compareTo(current) > 0;
        }
    }

    /** An upsize whose command resolved or timed out before the venue confirmed it. */
    private record PendingQuantityUpsize(@Nullable UUID4 causationId, Quantity quantity) {}

    /**
     * The running fold for the average price: total notional and quantity, each saturating at
     * Decimal's bounds as upstream's {@code FillTotals}.
     */
    static final class FillTotals {
        private Decimal notional = Decimal.ZERO;
        private Decimal quantity = Decimal.ZERO;

        Decimal notional() {
            return notional;
        }

        Decimal quantity() {
            return quantity;
        }

        void add(Decimal qty, Decimal price) {
            notional = notional.saturatingAdd(qty.saturatingMultiply(price));
            quantity = quantity.saturatingAdd(qty);
        }

        @Nullable Decimal average() {
            return notional.checkedDivide(quantity);
        }
    }

    /** What the history holds for one trade ID: the latest fill price, and any void. */
    private static final class FillRecord {
        private @Nullable Price lastPx;
        private boolean isVoided;

        void update(OrderEvent event) {
            if (event instanceof OrderFilled fill) {
                lastPx = fill.lastPx();
            } else if (event instanceof OrderFillVoided) {
                isVoided = true;
            }
        }
    }

    private final List<OrderEvent> events = new ArrayList<>();
    private final List<PendingCommand> pendingCommands = new ArrayList<>();
    private @Nullable OrderStatus pendingPreviousStatus;
    private final List<PendingQuantityUpsize> pendingQuantityUpsizes = new ArrayList<>();
    private @Nullable FillTotals fillTotals = new FillTotals();
    // Looked up only, never iterated, so its order cannot reach output.
    private final Map<TradeId, FillRecord> fillIndex = new HashMap<>();
    private @Nullable LiquiditySide matchingLiquiditySide;
    private final Map<Currency, Money> commissions = new LinkedHashMap<>();
    private final List<VenueOrderId> venueOrderIds = new ArrayList<>();
    private final List<TradeId> tradeIds = new ArrayList<>();
    private @Nullable OrderStatus previousStatus;
    private OrderStatus status = OrderStatus.INITIALIZED;
    private final TraderId traderId;
    private final StrategyId strategyId;
    private final InstrumentId instrumentId;
    private final ClientOrderId clientOrderId;
    private @Nullable VenueOrderId venueOrderId;
    private @Nullable PositionId positionId;
    private @Nullable AccountId accountId;
    private @Nullable TradeId lastTradeId;
    private final OrderSide side;
    private final OrderType orderType;
    private Quantity quantity;
    private final TimeInForce timeInForce;
    private @Nullable LiquiditySide liquiditySide = LiquiditySide.NO_LIQUIDITY_SIDE;
    private final boolean isReduceOnly;
    private boolean isQuoteQuantity;
    private @Nullable TriggerType emulationTrigger;
    private final @Nullable ContingencyType contingencyType;
    private @Nullable OrderListId orderListId;
    private final @Nullable List<ClientOrderId> linkedOrderIds;
    private final @Nullable ClientOrderId parentOrderId;
    private final @Nullable ExecAlgorithmId execAlgorithmId;
    private final @Nullable Map<String, String> execAlgorithmParams;
    private final @Nullable ClientOrderId execSpawnId;
    private @Nullable List<String> tags;
    private Quantity filledQty;
    private Quantity voidedQty;
    private Quantity nonReopenedVoidedQty;
    private Quantity leavesQty;
    private Quantity overfillQty;
    private @Nullable Decimal avgPx;
    private @Nullable Decimal slippage;
    private final UUID4 initId;
    private final long tsInit;
    private @Nullable Long tsSubmitted;
    private @Nullable Long tsAccepted;
    private @Nullable Long tsClosed;
    private long tsLast;

    /** Builds the state for the order {@code init} defines; its first event is {@code init}. */
    public OrderCore(OrderInitialized init) {
        events.add(init);
        traderId = init.traderId();
        strategyId = init.strategyId();
        instrumentId = init.instrumentId();
        clientOrderId = init.clientOrderId();
        side = init.orderSide();
        orderType = init.orderType();
        quantity = init.quantity();
        timeInForce = init.timeInForce();
        isReduceOnly = init.reduceOnly();
        isQuoteQuantity = init.quoteQuantity();
        emulationTrigger = init.emulationTrigger();
        contingencyType = init.contingencyType();
        orderListId = init.orderListId();
        linkedOrderIds = init.linkedOrderIds();
        parentOrderId = init.parentOrderId();
        execAlgorithmId = init.execAlgorithmId();
        execAlgorithmParams = init.execAlgorithmParams();
        execSpawnId = init.execSpawnId();
        tags = init.tags();
        int precision = init.quantity().precision();
        filledQty = Quantity.zero(precision);
        voidedQty = Quantity.zero(precision);
        nonReopenedVoidedQty = Quantity.zero(precision);
        leavesQty = init.quantity();
        overfillQty = Quantity.zero(precision);
        initId = init.eventId();
        tsInit = init.tsEvent();
        tsLast = init.tsEvent();
    }

    // --- Applying events ---------------------------------------------------------------------

    /**
     * Applies {@code event} to the order, in upstream's order: identity, duplicate and restated
     * fills, the trigger rule, the transition, then the event's handler. The event is appended to
     * the history last.
     *
     * @throws OrderException if the order cannot apply the event; the order is then unchanged
     */
    public void apply(OrderEvent event) {
        validateEventIdentity(event);

        if (event instanceof OrderFillVoided voided) {
            validateFillVoid(voided);
        }

        boolean hasPriorFillVoid = false;

        // Check for a duplicate fill before the transition, to stay consistent
        if (event instanceof OrderFilled fill) {
            FillRecord record = fillIndex.get(fill.tradeId());
            hasPriorFillVoid = record != null && record.isVoided;
            Price lastPx = record == null ? null : record.lastPx;
            if (lastPx != null) {
                if (lastPx.equals(fill.lastPx())) {
                    throw OrderException.duplicateFill(fill.tradeId());
                }
                restateFillPrice(event);
                return;
            }
        }

        if (event instanceof OrderTriggered && !Order.TRIGGERABLE_ORDER_TYPES.contains(orderType)) {
            throw OrderException.invalidOrderEvent();
        }

        if (event instanceof OrderInitialized) {
            throw OrderException.alreadyInitialized();
        }

        // A replayed expiry must not overwrite a later fill's status or timestamps
        if (event instanceof OrderExpired
                && (status == OrderStatus.EXPIRED || status == OrderStatus.FILLED)
                && fillFollowsLastExpiry()) {
            pushEvent(event);
            return;
        }

        OrderStatus newStatus = transitionForEvent(event);

        if (event instanceof OrderFilled fill) {
            validateFillTotals(fill);
        }

        OrderStatus rejectionStatus;
        if ((event instanceof OrderModifyRejected && status == OrderStatus.PENDING_UPDATE)
                || (event instanceof OrderCancelRejected && status == OrderStatus.PENDING_CANCEL)) {
            if (previousStatus == null) {
                throw OrderException.noPreviousState();
            }
            rejectionStatus = previousStatus;
        } else {
            rejectionStatus = status;
        }

        if (event instanceof OrderUpdated update) {
            validateUpdateFields(update);
        }

        OrderStatus sourceStatus = status;

        // Save the current status as the previous one for every event except command refusals,
        // which must keep the status from before the pending state, and except in a pending
        // state, so that several pending requests keep the status from before the first
        boolean refusal = event instanceof OrderModifyDenied
                || event instanceof OrderModifyRejected
                || event instanceof OrderCancelDenied
                || event instanceof OrderCancelRejected;
        if (!refusal
                && status != OrderStatus.PENDING_UPDATE
                && status != OrderStatus.PENDING_CANCEL) {
            previousStatus = status;
        }

        boolean hadPendingUpsize = event instanceof OrderUpdated && hasPendingUpsizeCommand();
        status = newStatus;
        recordPendingCommand(event, sourceStatus);

        switch (event) {
            case OrderInitialized ignored -> throw OrderException.alreadyInitialized();
            case OrderDenied e -> tsClosed = e.tsEvent();
            case OrderModifyDenied e -> commandRefused(
                    e.causationId(), OrderStatus.PENDING_UPDATE, null, e.tsEvent());
            case OrderCancelDenied e -> commandRefused(
                    e.causationId(), OrderStatus.PENDING_CANCEL, null, e.tsEvent());
            case OrderEmulated ignored -> {
                // Nothing else
            }
            case OrderReleased ignored -> emulationTrigger = null;
            case OrderSubmitted e -> {
                accountId = e.accountId();
                tsSubmitted = e.tsEvent();
            }
            case OrderRejected e -> tsClosed = e.tsEvent();
            case OrderAccepted e -> {
                accountId = e.accountId();
                venueOrderId = e.venueOrderId();
                venueOrderIds.add(e.venueOrderId());
                tsAccepted = e.tsEvent();
            }
            case OrderPendingUpdate ignored -> {
                // Nothing else
            }
            case OrderPendingCancel ignored -> {
                // Nothing else
            }
            case OrderModifyRejected e -> modifyRejected(e, rejectionStatus);
            case OrderCancelRejected e -> commandRefused(
                    e.causationId(), OrderStatus.PENDING_CANCEL, rejectionStatus, e.tsEvent());
            case OrderUpdated e -> updated(e, hadPendingUpsize);
            case OrderTriggered ignored -> {
                // Nothing else
            }
            case OrderCanceled e -> tsClosed = e.tsEvent();
            case OrderExpired e -> tsClosed = e.tsEvent();
            case OrderFilled e -> filled(e, sourceStatus);
            case OrderFillVoided e -> fillVoided(e, sourceStatus);
        }

        recordEvent(event, hasPriorFillVoid);
    }

    private boolean fillFollowsLastExpiry() {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i) instanceof OrderExpired) {
                for (int j = i + 1; j < events.size(); j++) {
                    if (events.get(j) instanceof OrderFilled) {
                        return true;
                    }
                }
                return false;
            }
        }
        return false;
    }

    private void validateEventIdentity(OrderEvent event) {
        if (!clientOrderId.equals(event.clientOrderId())) {
            throw OrderException.invariant("Event client_order_id " + event.clientOrderId()
                    + " does not match order client_order_id " + clientOrderId);
        }
        if (!strategyId.equals(event.strategyId())) {
            throw OrderException.invariant("Event strategy_id " + event.strategyId()
                    + " does not match order strategy_id " + strategyId);
        }
        if (event instanceof OrderFilled fill
                && isFillReportOrder()
                && (!fill.instrumentId().equals(instrumentId)
                        || fill.orderSide() != side
                        || !fill.accountId().equals(accountId)
                        || !fill.venueOrderId().equals(venueOrderId))) {
            throw OrderException.invalidOrderEvent();
        }
    }

    private OrderStatus transitionForEvent(OrderEvent event) {
        boolean isRecloseAfterFill = status == OrderStatus.CANCELED
                && event instanceof OrderCanceled
                && fillSinceLastCancel();

        OrderStatus legacyAfterZeroLeavesStatus = null;
        if (status == OrderStatus.FILLED && !filledQty.isZero() && closedByZeroLeavesUpdate()) {
            legacyAfterZeroLeavesStatus = switch (event) {
                case OrderPendingUpdate ignored -> OrderStatus.PENDING_UPDATE;
                case OrderUpdated updated when !updated.reconciliation()
                        && updated.quantity().compareTo(filledQty) > 0 ->
                        OrderStatus.PARTIALLY_FILLED;
                case OrderPendingCancel ignored -> OrderStatus.PENDING_CANCEL;
                case OrderModifyRejected ignored -> OrderStatus.FILLED;
                case OrderModifyDenied ignored -> OrderStatus.FILLED;
                case OrderCancelRejected ignored -> OrderStatus.FILLED;
                case OrderCancelDenied ignored -> OrderStatus.FILLED;
                case OrderFilled ignored -> OrderStatus.FILLED;
                case OrderCanceled cancel when cancel.venueOrderId() == null
                        || cancel.venueOrderId().equals(venueOrderId) -> OrderStatus.CANCELED;
                case OrderExpired ignored -> OrderStatus.EXPIRED;
                default -> null;
            };
        }

        if (isRecloseAfterFill) {
            return OrderStatus.CANCELED;
        } else if (legacyAfterZeroLeavesStatus != null) {
            return legacyAfterZeroLeavesStatus;
        } else if (status == OrderStatus.FILLED
                && event instanceof OrderFilled
                && isFillReportOrder()) {
            return OrderStatus.FILLED;
        }
        return OrderStatusTransitions.transition(status, event.kind());
    }

    private boolean fillSinceLastCancel() {
        for (int i = events.size() - 1; i >= 0; i--) {
            OrderEvent e = events.get(i);
            if (e instanceof OrderCanceled) {
                return false;
            }
            if (e instanceof OrderFilled) {
                return true;
            }
        }
        return false;
    }

    private void validateFillTotals(OrderFilled fill) {
        if (filledQty.checkedAdd(fill.lastQty()) == null) {
            throw OrderException.invariant("filled quantity overflowed Quantity raw bounds: "
                    + filledQty + " + " + fill.lastQty());
        }
        Money commission = fill.commission();
        if (commission != null) {
            Money total = commissions.get(commission.currency());
            if (total != null && total.checkedAdd(commission) == null) {
                throw OrderException.invariant("cumulative commission overflowed Money bounds: "
                        + total + " + " + commission);
            }
        }
    }

    private boolean closedByZeroLeavesUpdate() {
        boolean sawZeroLeavesUpdate = false;
        boolean sawFill = false;

        for (int i = events.size() - 1; i >= 0; i--) {
            OrderEvent event = events.get(i);
            boolean refusal = event instanceof OrderModifyRejected
                    || event instanceof OrderModifyDenied
                    || event instanceof OrderCancelRejected
                    || event instanceof OrderCancelDenied;
            if (refusal && !sawFill) {
                continue;
            }
            if (event instanceof OrderUpdated updated
                    && !sawFill
                    && !updated.reconciliation()
                    && updated.quantity().compareTo(filledQty) <= 0) {
                sawZeroLeavesUpdate = true;
            } else if (event instanceof OrderFilled && sawZeroLeavesUpdate) {
                sawFill = true;
            } else if (event instanceof OrderUpdated updated && sawFill) {
                return updated.quantity().compareTo(filledQty) > 0;
            } else if (event instanceof OrderInitialized init && sawFill) {
                return init.quantity().compareTo(filledQty) > 0;
            } else if (!sawZeroLeavesUpdate) {
                return false;
            }
        }
        return false;
    }

    // Reject an update carrying fields the order type cannot hold, before any change. Runs after
    // the identity and transition checks, so those are reported first.
    private void validateUpdateFields(OrderUpdated update) {
        boolean invalidFields = switch (orderType) {
            case MARKET -> update.price() != null || update.triggerPrice() != null;
            case STOP_MARKET, MARKET_IF_TOUCHED, TRAILING_STOP_MARKET -> update.price() != null;
            case LIMIT, MARKET_TO_LIMIT -> update.triggerPrice() != null;
            case STOP_LIMIT, LIMIT_IF_TOUCHED, TRAILING_STOP_LIMIT -> false;
        };
        if (invalidFields) {
            throw OrderException.invalidOrderEvent();
        }
    }

    private void recordEvent(OrderEvent event, boolean hasPriorFillVoid) {
        if (status.isClosed()) {
            pendingCommands.clear();
            pendingPreviousStatus = null;
            pendingQuantityUpsizes.clear();
        }
        if (hasPriorFillVoid) {
            // The next fill must rebuild the fold rather than reuse it
            fillTotals = null;
        }
        tsLast = event.tsEvent();
        pushEvent(event);
    }

    private void pushEvent(OrderEvent event) {
        TradeId tradeId = switch (event) {
            case OrderFilled fill -> fill.tradeId();
            case OrderFillVoided voided -> voided.tradeId();
            default -> null;
        };
        if (tradeId != null) {
            fillIndex.computeIfAbsent(tradeId, id -> new FillRecord()).update(event);
        }
        events.add(event);
    }

    // --- Pending commands --------------------------------------------------------------------

    private void commandRefused(@Nullable UUID4 causationId, OrderStatus kind,
            @Nullable OrderStatus legacyStatus, long tsEvent) {
        OrderStatus previous = pendingPreviousStatus;
        boolean hadPendingUpsize = hasPendingUpsizeCommand();

        if (causationId != null) {
            boolean matched = false;
            for (int i = 0; i < pendingCommands.size(); i++) {
                PendingCommand pending = pendingCommands.get(i);
                if (pending.status() == kind && causationId.equals(pending.causationId())) {
                    pendingCommands.remove(i);
                    matched = true;
                    break;
                }
            }
            if (kind == OrderStatus.PENDING_UPDATE) {
                for (int i = 0; i < pendingQuantityUpsizes.size(); i++) {
                    if (causationId.equals(pendingQuantityUpsizes.get(i).causationId())) {
                        pendingQuantityUpsizes.remove(i);
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                return;
            }
        } else if (legacyStatus != null) {
            if (kind == OrderStatus.PENDING_UPDATE) {
                int index = indexOfPending(OrderStatus.PENDING_UPDATE);
                if (!pendingQuantityUpsizes.isEmpty()) {
                    pendingQuantityUpsizes.remove(0);
                } else if (index >= 0) {
                    pendingCommands.remove(index);
                } else if (status != OrderStatus.PENDING_UPDATE) {
                    return;
                }
            } else {
                pendingCommands.removeIf(pending -> pending.status() == kind);
            }
        } else {
            return;
        }

        if (pendingCommands.isEmpty()) {
            pendingPreviousStatus = null;
        }

        if (kind == OrderStatus.PENDING_UPDATE
                && !(previous != null && previous.isClosed())
                && settleAfterAmendmentOutcome(tsEvent, false, hadPendingUpsize)) {
            return;
        }

        restoreStatusAfterPendingRemoval(previous, legacyStatus);
    }

    private void modifyRejected(OrderModifyRejected event, OrderStatus rejectionStatus) {
        if (event.reconciliation() && event.reason().equals(INFLIGHT_TIMEOUT_REASON)) {
            timeOutPendingUpdates(event.causationId(), rejectionStatus);
        } else {
            commandRefused(event.causationId(), OrderStatus.PENDING_UPDATE, rejectionStatus,
                    event.tsEvent());
        }
    }

    private void timeOutPendingUpdates(@Nullable UUID4 causationId,
            @Nullable OrderStatus legacyStatus) {
        OrderStatus previous = pendingPreviousStatus;

        if (causationId != null) {
            int index = -1;
            for (int i = 0; i < pendingCommands.size(); i++) {
                PendingCommand pending = pendingCommands.get(i);
                if (pending.status() == OrderStatus.PENDING_UPDATE
                        && causationId.equals(pending.causationId())) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return;
            }
            retainPendingQuantityUpsize(pendingCommands.remove(index));
        } else if (legacyStatus != null) {
            List<PendingCommand> retained = new ArrayList<>(pendingCommands.size());
            List<PendingCommand> taken = new ArrayList<>(pendingCommands);
            pendingCommands.clear();
            for (PendingCommand pending : taken) {
                if (pending.status() == OrderStatus.PENDING_UPDATE) {
                    retainPendingQuantityUpsize(pending);
                } else {
                    retained.add(pending);
                }
            }
            pendingCommands.addAll(retained);
        } else {
            return;
        }

        if (pendingCommands.isEmpty()) {
            pendingPreviousStatus = null;
        }

        restoreStatusAfterPendingRemoval(previous, legacyStatus);
    }

    private void restoreStatusAfterPendingRemoval(@Nullable OrderStatus previous,
            @Nullable OrderStatus legacyStatus) {
        if (status != OrderStatus.PENDING_UPDATE && status != OrderStatus.PENDING_CANCEL) {
            return;
        }

        OrderStatus restored;
        if (previous != null && previous.isClosed()) {
            restored = previous;
        } else if (filledQty.isZero()) {
            restored = previous != null ? previous
                    : legacyStatus != null ? legacyStatus : previousStatus;
        } else {
            restored = OrderStatus.PARTIALLY_FILLED;
        }

        if (!pendingCommands.isEmpty()) {
            status = pendingCommands.getLast().status();
        } else if (restored != null) {
            status = restored;
        }
    }

    private void recordPendingCommand(OrderEvent event, OrderStatus sourceStatus) {
        switch (event) {
            case OrderPendingUpdate e -> pushPendingCommand(new PendingCommand(
                    OrderStatus.PENDING_UPDATE, e.causationId(), e.quantity()), sourceStatus);
            case OrderPendingCancel e -> pushPendingCommand(new PendingCommand(
                    OrderStatus.PENDING_CANCEL, e.causationId(), null), sourceStatus);
            case OrderAccepted ignored -> {
                movePendingQuantityUpsizes();
                pendingPreviousStatus = null;
            }
            case OrderTriggered ignored -> {
                movePendingQuantityUpsizes();
                pendingPreviousStatus = null;
            }
            case OrderUpdated e -> resolvePendingUpdate(e);
            default -> {
                // Nothing to record
            }
        }
    }

    private void movePendingQuantityUpsizes() {
        if (pendingCommands.isEmpty()) {
            return;
        }
        List<PendingCommand> taken = new ArrayList<>(pendingCommands);
        pendingCommands.clear();
        for (PendingCommand pending : taken) {
            retainPendingQuantityUpsize(pending);
        }
    }

    private void retainPendingQuantityUpsize(PendingCommand pending) {
        Quantity requested = pending.quantity();
        if (!pending.isUpsizeAbove(quantity) || requested == null) {
            return;
        }
        PendingQuantityUpsize entry = new PendingQuantityUpsize(pending.causationId(), requested);
        UUID4 commandId = pending.causationId();
        boolean duplicate = commandId != null
                ? pendingQuantityUpsizes.stream()
                        .anyMatch(upsize -> commandId.equals(upsize.causationId()))
                : pendingQuantityUpsizes.contains(entry);
        if (!duplicate) {
            pendingQuantityUpsizes.add(entry);
        }
    }

    /** How an update without a causation ID resolves the pending commands. */
    private sealed interface Resolution {
        Resolution NONE = new None();

        record None() implements Resolution {}

        record PendingQuantityUpsizeThrough(int index) implements Resolution {}

        record PendingUpdateThrough(int matchedIndex, boolean clearPendingUpsizes)
                implements Resolution {}
    }

    private Resolution matchUncorrelatedUpdate(Quantity updateQty) {
        if (pendingCommands.isEmpty() && pendingQuantityUpsizes.isEmpty()) {
            return Resolution.NONE;
        }

        if (updateQty.equals(quantity)) {
            int matched = indexOfPending(OrderStatus.PENDING_UPDATE);
            if (matched >= 0) {
                Quantity requested = pendingCommands.get(matched).quantity();
                if (requested == null || requested.equals(updateQty)) {
                    return new Resolution.PendingUpdateThrough(matched, false);
                }
            }
            return Resolution.NONE;
        }

        for (int i = 0; i < pendingQuantityUpsizes.size(); i++) {
            if (pendingQuantityUpsizes.get(i).quantity().equals(updateQty)) {
                return new Resolution.PendingQuantityUpsizeThrough(i);
            }
        }

        for (int i = 0; i < pendingCommands.size(); i++) {
            PendingCommand pending = pendingCommands.get(i);
            if (pending.status() == OrderStatus.PENDING_UPDATE
                    && updateQty.equals(pending.quantity())) {
                return new Resolution.PendingUpdateThrough(i, true);
            }
        }

        for (int i = 0; i < pendingQuantityUpsizes.size(); i++) {
            if (pendingQuantityUpsizes.get(i).quantity().compareTo(updateQty) <= 0) {
                return new Resolution.PendingQuantityUpsizeThrough(i);
            }
        }

        int first = indexOfPending(OrderStatus.PENDING_UPDATE);
        if (first >= 0) {
            Quantity requested = pendingCommands.get(first).quantity();
            boolean matches;
            if (requested == null) {
                matches = true;
            } else if (updateQty.compareTo(quantity) > 0) {
                matches = requested.compareTo(quantity) > 0 && requested.compareTo(updateQty) <= 0;
            } else {
                matches = requested.compareTo(quantity) < 0;
            }
            if (matches) {
                boolean clearPendingUpsizes = updateQty.compareTo(quantity) > 0 && requested != null;
                int matchedIndex = updateQty.compareTo(quantity) < 0
                        ? extendClampedDownsizeMatch(first, updateQty)
                        : first;
                return new Resolution.PendingUpdateThrough(matchedIndex, clearPendingUpsizes);
            }
        }

        return Resolution.NONE;
    }

    private int extendClampedDownsizeMatch(int matchedIndex, Quantity updateQty) {
        Quantity requested = pendingCommands.get(matchedIndex).quantity();
        Quantity prevQty = requested != null ? requested : quantity;
        int matched = matchedIndex;

        for (int i = matchedIndex + 1; i < pendingCommands.size(); i++) {
            PendingCommand pending = pendingCommands.get(i);
            if (pending.status() != OrderStatus.PENDING_UPDATE) {
                continue;
            }
            Quantity qty = pending.quantity();
            if (qty != null
                    && updateQty.compareTo(qty) < 0
                    && qty.compareTo(quantity) < 0
                    && qty.compareTo(prevQty) <= 0) {
                matched = i;
                prevQty = qty;
            } else {
                break;
            }
        }
        return matched;
    }

    private void resolvePendingUpdate(OrderUpdated event) {
        if (pendingCommands.isEmpty() && pendingQuantityUpsizes.isEmpty()) {
            return;
        }

        UUID4 cause = event.causationId();
        if (cause != null) {
            pendingCommands.removeIf(pending -> pending.status() == OrderStatus.PENDING_UPDATE
                    && cause.equals(pending.causationId()));
            pendingQuantityUpsizes.removeIf(upsize -> cause.equals(upsize.causationId()));
            return;
        }

        switch (matchUncorrelatedUpdate(event.quantity())) {
            case Resolution.None ignored -> {
                // Nothing resolved
            }
            case Resolution.PendingQuantityUpsizeThrough through ->
                    pendingQuantityUpsizes.subList(0, through.index() + 1).clear();
            case Resolution.PendingUpdateThrough through -> {
                if (through.clearPendingUpsizes()) {
                    pendingQuantityUpsizes.clear();
                }
                prunePendingUpdatesThrough(through.matchedIndex());
            }
        }
    }

    private void prunePendingUpdatesThrough(int matchedIndex) {
        List<PendingCommand> kept = new ArrayList<>(pendingCommands.size());
        for (int i = 0; i < pendingCommands.size(); i++) {
            PendingCommand pending = pendingCommands.get(i);
            if (pending.status() != OrderStatus.PENDING_UPDATE || i > matchedIndex) {
                kept.add(pending);
            }
        }
        pendingCommands.clear();
        pendingCommands.addAll(kept);
    }

    private void pushPendingCommand(PendingCommand command, OrderStatus sourceStatus) {
        boolean isPendingSource = sourceStatus == OrderStatus.PENDING_UPDATE
                || sourceStatus == OrderStatus.PENDING_CANCEL;

        if (pendingCommands.isEmpty() || !isPendingSource) {
            if (!isPendingSource) {
                movePendingQuantityUpsizes();
            }
            pendingPreviousStatus = isPendingSource
                    ? (previousStatus != null ? previousStatus : sourceStatus)
                    : sourceStatus;
        }

        UUID4 commandId = command.causationId();
        boolean duplicate = commandId != null
                ? pendingCommands.stream().anyMatch(pending ->
                        pending.status() == command.status()
                                && commandId.equals(pending.causationId()))
                : pendingCommands.contains(command);
        if (!duplicate) {
            pendingCommands.add(command);
        }
    }

    boolean hasPendingUpsizeCommand() {
        for (PendingCommand pending : pendingCommands) {
            if (pending.isUpsizeAbove(quantity)) {
                return true;
            }
        }
        for (PendingQuantityUpsize upsize : pendingQuantityUpsizes) {
            if (upsize.quantity().compareTo(quantity) > 0) {
                return true;
            }
        }
        return false;
    }

    private int indexOfPending(OrderStatus kind) {
        for (int i = 0; i < pendingCommands.size(); i++) {
            if (pendingCommands.get(i).status() == kind) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The largest fill quantity the confirmed quantity and any pending modify requests allow.
     */
    public Quantity pendingFillQuantityLimit() {
        if (pendingCommands.isEmpty() && pendingQuantityUpsizes.isEmpty()) {
            return quantity;
        }
        Quantity max = quantity;
        for (PendingCommand pending : pendingCommands) {
            Quantity requested = pending.quantity();
            if (pending.status() == OrderStatus.PENDING_UPDATE && requested != null) {
                max = max(max, requested);
            }
        }
        for (PendingQuantityUpsize upsize : pendingQuantityUpsizes) {
            max = max(max, upsize.quantity());
        }
        return max;
    }

    /**
     * The causation IDs of the pending modify commands an update to {@code updateQty} without a
     * causation ID would resolve, null where a command was recorded without one.
     */
    public List<@Nullable UUID4> resolvedPendingUpdateCommandIds(Quantity updateQty) {
        if (matchUncorrelatedUpdate(updateQty)
                instanceof Resolution.PendingUpdateThrough through) {
            List<@Nullable UUID4> ids = new ArrayList<>();
            for (PendingCommand pending : pendingCommands.subList(0, through.matchedIndex() + 1)) {
                if (pending.status() == OrderStatus.PENDING_UPDATE) {
                    ids.add(pending.causationId());
                }
            }
            return Collections.unmodifiableList(ids);
        }
        return List.of();
    }

    /** The causation ID of the oldest pending modify command, or null. */
    public @Nullable UUID4 oldestPendingUpdateCommandId() {
        int index = indexOfPending(OrderStatus.PENDING_UPDATE);
        return index < 0 ? null : pendingCommands.get(index).causationId();
    }

    /** The causation IDs of the commands in flight, of {@code kind} if it is not null. */
    public List<UUID4> pendingCommandIds(@Nullable OrderStatus kind) {
        List<UUID4> ids = new ArrayList<>();
        for (PendingCommand pending : pendingCommands) {
            UUID4 id = pending.causationId();
            if ((kind == null || pending.status() == kind) && id != null) {
                ids.add(id);
            }
        }
        return Collections.unmodifiableList(ids);
    }

    /**
     * The command-tracking state, for comparing two orders in tests as upstream compares their
     * serialized forms.
     */
    String pendingState() {
        return "previous=" + pendingPreviousStatus + ", commands=" + pendingCommands
                + ", upsizes=" + pendingQuantityUpsizes;
    }

    /** Whether timed-out or superseded upsizes still wait for the venue's answer. */
    public boolean hasPendingQuantityUpsizes() {
        return !pendingQuantityUpsizes.isEmpty();
    }

    /** Whether recorded modify commands still wait for an answer. */
    public boolean hasPendingUpdateCommand() {
        return !status.isClosed()
                && (status == OrderStatus.PENDING_UPDATE
                        || indexOfPending(OrderStatus.PENDING_UPDATE) >= 0);
    }

    /** Whether recorded cancel commands still wait for an answer. */
    public boolean hasPendingCancelCommand() {
        return !status.isClosed()
                && (status == OrderStatus.PENDING_CANCEL
                        || indexOfPending(OrderStatus.PENDING_CANCEL) >= 0);
    }

    // --- Updates -----------------------------------------------------------------------------

    private void updated(OrderUpdated event, boolean hadPendingUpsize) {
        boolean terminalReconciliation = event.reconciliation() && event.causationId() == null;
        boolean settleVoided = (hadPendingUpsize || terminalReconciliation)
                && leavesQty.isZero()
                && !nonReopenedVoidedQty.isZero();
        applyUpdatedQuantity(event.quantity());

        if (!pendingQuantityUpsizes.isEmpty()) {
            Quantity current = quantity;
            pendingQuantityUpsizes.removeIf(upsize -> upsize.quantity().compareTo(current) <= 0);
        }

        if (status == OrderStatus.PENDING_UPDATE || status == OrderStatus.PENDING_CANCEL) {
            OrderStatus previous = filledQty.isZero()
                    ? (pendingPreviousStatus != null ? pendingPreviousStatus : previousStatus)
                    : OrderStatus.PARTIALLY_FILLED;
            if (previous != null) {
                status = pendingCommands.isEmpty() ? previous : pendingCommands.getLast().status();
            }
        } else if ((status == OrderStatus.ACCEPTED || status == OrderStatus.TRIGGERED)
                && !filledQty.isZero()
                && pendingCommands.isEmpty()) {
            status = OrderStatus.PARTIALLY_FILLED;
        }

        if (pendingCommands.isEmpty()) {
            pendingPreviousStatus = null;
        }

        settleAfterAmendmentOutcome(event.tsEvent(), terminalReconciliation, settleVoided);

        if (!status.isClosed()) {
            tsClosed = null;
        }

        VenueOrderId updatedVenueOrderId = event.venueOrderId();
        if (updatedVenueOrderId != null && !updatedVenueOrderId.equals(venueOrderId)) {
            venueOrderId = updatedVenueOrderId;
            venueOrderIds.add(updatedVenueOrderId);
        }

        isQuoteQuantity = event.isQuoteQuantity();
    }

    private boolean settleAfterAmendmentOutcome(long tsEvent, boolean reconciliation,
            boolean settleVoided) {
        if (status == OrderStatus.FILLED
                || (!reconciliation && (status.isClosed() || hasPendingUpsizeCommand()))) {
            return false;
        }
        if (!filledQty.isZero() && filledQty.compareTo(quantity) >= 0) {
            status = OrderStatus.FILLED;
            tsClosed = tsEvent;
            return true;
        }
        if (settleVoided && leavesQty.isZero() && !voidedQty.isZero()) {
            status = OrderStatus.VOIDED;
            tsClosed = tsEvent;
            return true;
        }
        return false;
    }

    /**
     * Applies a new order quantity from an {@link OrderUpdated}, keeping the leaves quantity net
     * of any voided quantity that is not working again.
     */
    void applyUpdatedQuantity(Quantity newQuantity) {
        quantity = newQuantity;
        int precision = Math.max(quantity.precision(), filledQty.precision());
        Quantity unfilledQty;
        if (filledQty.compareTo(quantity) > 0) {
            overfillQty = filledQty.subtract(quantity);
            unfilledQty = Quantity.zero(precision);
        } else {
            overfillQty = Quantity.zero(precision);
            unfilledQty = quantity.subtract(filledQty);
        }
        Quantity voided = nonReopenedVoidedQty;
        // A terminal update sets the quantity to the filled quantity, so a non-reopened void can
        // exceed what is unfilled without anything being wrong
        leavesQty = voided.compareTo(unfilledQty) > 0
                ? Quantity.zero(Math.max(unfilledQty.precision(), voided.precision()))
                : unfilledQty.subtract(voided);
    }

    // --- Fills -------------------------------------------------------------------------------

    private void filled(OrderFilled event, OrderStatus sourceStatus) {
        Quantity newFilledQty = Objects.requireNonNull(
                filledQty.checkedAdd(event.lastQty()), "fill quantity bounds pre-checked");

        if (isFillReportOrder() && newFilledQty.compareTo(quantity) > 0) {
            quantity = newFilledQty;
            leavesQty = event.lastQty();
        }

        if (newFilledQty.compareTo(quantity) > 0) {
            overfillQty = newFilledQty.subtract(quantity);
        } else if (!overfillQty.isZero()) {
            overfillQty = Quantity.zero(Math.max(newFilledQty.precision(), quantity.precision()));
        }

        Quantity newLeavesQty = event.lastQty().compareTo(leavesQty) <= 0
                ? leavesQty.subtract(event.lastQty())
                : Quantity.zero(Math.max(leavesQty.precision(), event.lastQty().precision()));

        updateFillStatus(event, sourceStatus, newFilledQty, newLeavesQty);

        boolean isHistoricalVenueOrderId = venueOrderId != null
                && !venueOrderId.equals(event.venueOrderId())
                && venueOrderIds.contains(event.venueOrderId());
        if (!isHistoricalVenueOrderId) {
            venueOrderId = event.venueOrderId();
        }

        if (event.positionId() != null) {
            positionId = event.positionId();
        }
        tradeIds.add(event.tradeId());
        lastTradeId = event.tradeId();
        liquiditySide = event.liquiditySide();
        matchingLiquiditySide = null;
        filledQty = newFilledQty;
        leavesQty = newLeavesQty;
        tsLast = event.tsEvent();

        Money commission = event.commission();
        if (commission != null) {
            commissions.merge(commission.currency(), commission, Money::add);
        }

        if (tsAccepted == null) {
            // The first fill sets the accepted time if nothing set it before
            tsAccepted = event.tsEvent();
        }

        FillTotals totals = fillTotals;
        if (totals == null) {
            totals = fillTotalsFromEvents();
            fillTotals = totals;
        }
        totals.add(event.lastQty().asDecimal(), event.lastPx().asDecimal());
        avgPx = totals.average();
    }

    private void updateFillStatus(OrderFilled event, OrderStatus sourceStatus,
            Quantity newFilledQty, Quantity newLeavesQty) {
        boolean settles = sourceStatus.isClosed() || !hasPendingUpsizeCommand();
        if (newFilledQty.compareTo(quantity) >= 0 && settles) {
            status = OrderStatus.FILLED;
            tsClosed = event.tsEvent();
        } else if (newFilledQty.compareTo(quantity) < 0
                && newLeavesQty.isZero()
                && !voidedQty.isZero()
                && settles) {
            status = OrderStatus.VOIDED;
            tsClosed = event.tsEvent();
        } else if (sourceStatus == OrderStatus.CANCELED || sourceStatus == OrderStatus.EXPIRED) {
            status = sourceStatus;
        } else {
            status = OrderStatus.PARTIALLY_FILLED;
            if (isFillReportOrder()) {
                tsClosed = null;
            }
            if (sourceStatus == OrderStatus.PENDING_UPDATE
                    || sourceStatus == OrderStatus.PENDING_CANCEL) {
                previousStatus = status;
                status = sourceStatus;
            }
        }
    }

    /**
     * Whether this is a market order the engine created from a standalone fill report: built
     * during reconciliation, tagged {@link #FILL_REPORT_ORDER_TAG}, and never submitted.
     */
    public boolean isFillReportOrder() {
        return orderType == OrderType.MARKET
                && tsSubmitted == null
                && events.getFirst() instanceof OrderInitialized init
                && init.reconciliation()
                && init.tags() != null
                && init.tags().contains(FILL_REPORT_ORDER_TAG);
    }

    private void restateFillPrice(OrderEvent event) {
        tsLast = event.tsEvent();
        pushEvent(event);
        FillTotals totals = fillTotalsFromEvents();
        avgPx = totals.average();
        fillTotals = totals;
    }

    // The fold over each trade's effective quantity at its latest price.
    private FillTotals fillTotalsFromEvents() {
        FillTotals totals = new FillTotals();
        for (EffectiveFill fill : effectiveFills()) {
            totals.add(fill.quantity().asDecimal(), fill.price());
        }
        return totals;
    }

    // --- Fill voids --------------------------------------------------------------------------

    /** One fill as it counts now: its first quantity net of voids, at its latest price. */
    private record EffectiveFill(long tsEvent, Quantity quantity, Decimal price) { }

    private List<EffectiveFill> effectiveFills() {
        Map<TradeId, OrderFillVoided> corrections = fillCorrections(null);
        Map<TradeId, Decimal> prices = accountingPrices();
        List<EffectiveFill> fills = new ArrayList<>();
        for (OrderFilled fill : quantityFills()) {
            Quantity effective = fill.lastQty()
                    .subtract(removedFillQty(fill, corrections.get(fill.tradeId())));
            if (!effective.isZero()) {
                Decimal price = prices.getOrDefault(fill.tradeId(), fill.lastPx().asDecimal());
                fills.add(new EffectiveFill(fill.tsEvent(), effective, price));
            }
        }
        return fills;
    }

    // Each trade's first fill, in history order; later fills of a trade only restate its price.
    private List<OrderFilled> quantityFills() {
        Set<TradeId> seen = new HashSet<>();
        List<OrderFilled> fills = new ArrayList<>();
        for (OrderEvent event : events) {
            if (event instanceof OrderFilled fill && seen.add(fill.tradeId())) {
                fills.add(fill);
            }
        }
        return fills;
    }

    // Each trade's latest fill price. Looked up only.
    private Map<TradeId, Decimal> accountingPrices() {
        Map<TradeId, Decimal> prices = new HashMap<>();
        for (OrderEvent event : events) {
            if (event instanceof OrderFilled fill) {
                prices.put(fill.tradeId(), fill.lastPx().asDecimal());
            }
        }
        return prices;
    }

    // Each trade's latest void, in order of the trade's first void, as upstream's IndexMap.
    private Map<TradeId, OrderFillVoided> fillCorrections(@Nullable OrderFillVoided additional) {
        Map<TradeId, OrderFillVoided> corrections = new LinkedHashMap<>();
        for (OrderEvent event : events) {
            if (event instanceof OrderFillVoided voided) {
                corrections.put(voided.tradeId(), voided);
            }
        }
        if (additional != null) {
            corrections.put(additional.tradeId(), additional);
        }
        return corrections;
    }

    private static Quantity removedFillQty(OrderFilled fill,
            @Nullable OrderFillVoided correction) {
        if (correction == null) {
            return Quantity.zero(fill.lastQty().precision());
        }
        return correction.voidedQty().compareTo(fill.lastQty()) <= 0
                ? correction.voidedQty()
                : fill.lastQty();
    }

    private void validateFillVoid(OrderFillVoided event) {
        OrderFilled fill = null;
        for (OrderEvent candidate : events) {
            if (candidate instanceof OrderFilled f && f.tradeId().equals(event.tradeId())) {
                fill = f;
                break;
            }
        }

        if (event.voidedQty().isZero()) {
            throw OrderException.overVoid(event.tradeId());
        }

        OrderFillVoided previous = latestFillVoid(event.tradeId());
        if (previous != null) {
            if (event.voidedQty().compareTo(previous.voidedQty()) < 0) {
                throw OrderException.staleFillVoid(event.tradeId());
            }
            if (event.voidedQty().equals(previous.voidedQty())
                    && Objects.equals(event.commissionVoided(), previous.commissionVoided())
                    && event.isReopened() == previous.isReopened()) {
                throw OrderException.duplicateFillVoid(event.tradeId());
            }
        }

        if (fill == null) {
            validateUnrecordedFillVoid(event);
            return;
        }

        if (!fill.venueOrderId().equals(event.venueOrderId())
                || !fill.accountId().equals(event.accountId())
                || fill.orderSide() != event.orderSide()
                || fill.orderType() != event.orderType()
                || !fill.lastPx().equals(event.lastPx())
                || !fill.currency().equals(event.currency())
                || fill.liquiditySide() != event.liquiditySide()
                || !Objects.equals(fill.positionId(), event.positionId())) {
            throw OrderException.invalidOrderEvent();
        }

        if (event.voidedQty().compareTo(fill.lastQty()) > 0) {
            throw OrderException.overVoid(event.tradeId());
        }

        validateFillVoidCommission(fill, event, previous);
    }

    // A void for a fill this order never recorded, as reconciliation can report.
    private void validateUnrecordedFillVoid(OrderFillVoided event) {
        if (event.isReopened() || !matchesFillVoidIdentity(event)) {
            throw OrderException.invalidOrderEvent();
        }
        Money commission = event.commissionVoided();
        if (event.voidedQty().compareTo(quantity) > 0
                || (commission != null && !commission.isZero())) {
            throw OrderException.overVoid(event.tradeId());
        }
    }

    private boolean matchesFillVoidIdentity(OrderFillVoided event) {
        return event.traderId().equals(traderId)
                && event.instrumentId().equals(instrumentId)
                && event.orderSide() == side
                && event.orderType() == orderType
                && (event.venueOrderId().equals(venueOrderId)
                        || venueOrderIds.contains(event.venueOrderId()))
                && event.accountId().equals(accountId);
    }

    private static void validateFillVoidCommission(OrderFilled fill, OrderFillVoided event,
            @Nullable OrderFillVoided previous) {
        Money commission = fill.commission();
        Money voided = event.commissionVoided();
        Money prior = previous == null ? null : previous.commissionVoided();
        boolean valid;
        if (commission == null) {
            valid = voided == null || voided.isZero();
        } else if (voided == null) {
            valid = prior == null;
        } else {
            valid = commission.currency().equals(voided.currency())
                    && commission.isPositive() == voided.isPositive()
                    && commission.isNegative() == voided.isNegative()
                    && voided.abs().compareTo(commission.abs()) <= 0
                    && (prior == null || voided.abs().compareTo(prior.abs()) >= 0);
        }
        if (!valid) {
            throw OrderException.invalidFillVoidCommission(event.tradeId());
        }
    }

    private @Nullable OrderFillVoided latestFillVoid(TradeId tradeId) {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i) instanceof OrderFillVoided voided
                    && voided.tradeId().equals(tradeId)) {
                return voided;
            }
        }
        return null;
    }

    private void fillVoided(OrderFillVoided event, OrderStatus sourceStatus) {
        boolean hasLocalFill = false;
        for (OrderEvent candidate : events) {
            if (candidate instanceof OrderFilled fill && fill.tradeId().equals(event.tradeId())) {
                hasLocalFill = true;
                break;
            }
        }
        Quantity nonReopened = recomputeFillState(event);
        Quantity unfilledQty = quantity.saturatingSubtract(filledQty);
        Quantity workingLeaves = unfilledQty.saturatingSubtract(nonReopened);

        if (sourceStatus == OrderStatus.VOIDED || (!hasLocalFill && !event.isReopened())) {
            status = OrderStatus.VOIDED;
            leavesQty = Quantity.zero(quantity.precision());
        } else if (sourceStatus == OrderStatus.CANCELED || sourceStatus == OrderStatus.EXPIRED) {
            status = sourceStatus;
            leavesQty = unfilledQty;
        } else if (workingLeaves.isZero()
                && (sourceStatus.isClosed()
                        || (event.reconciliation() && !event.isReopened())
                        || !hasPendingUpsizeCommand())) {
            status = OrderStatus.VOIDED;
            leavesQty = workingLeaves;
        } else if (sourceStatus == OrderStatus.PENDING_UPDATE
                || sourceStatus == OrderStatus.PENDING_CANCEL) {
            if (filledQty.isZero() && previousStatus == OrderStatus.PARTIALLY_FILLED) {
                OrderStatus restored = pendingPreviousStatus == OrderStatus.TRIGGERED
                        ? OrderStatus.TRIGGERED
                        : OrderStatus.ACCEPTED;
                previousStatus = restored;
                if (pendingPreviousStatus != null) {
                    pendingPreviousStatus = restored;
                }
            }
            status = sourceStatus;
            leavesQty = workingLeaves;
        } else if (sourceStatus == OrderStatus.TRIGGERED) {
            status = sourceStatus;
            leavesQty = workingLeaves;
        } else {
            status = filledQty.isZero() ? OrderStatus.ACCEPTED : OrderStatus.PARTIALLY_FILLED;
            leavesQty = workingLeaves;
        }

        if (status.isOpen()) {
            tsClosed = null;
        } else if (status.isClosed() && tsClosed == null) {
            tsClosed = event.tsEvent();
        }
    }

    /**
     * Rebuilds the fill-derived state from each trade's first fill, net of its latest void, at
     * its latest price, and returns the voided quantity that does not become working again.
     */
    private Quantity recomputeFillState(@Nullable OrderFillVoided additional) {
        Map<TradeId, OrderFillVoided> corrections = fillCorrections(additional);
        int precision = quantity.precision();

        FillTotals totals = new FillTotals();
        Quantity filled = Quantity.zero(precision);
        Quantity voided = Quantity.zero(precision);
        Quantity nonReopened = Quantity.zero(precision);
        Map<Currency, Money> rebuiltCommissions = new LinkedHashMap<>();
        List<TradeId> rebuiltTradeIds = new ArrayList<>();
        TradeId rebuiltLastTradeId = null;
        PositionId rebuiltPositionId = null;
        LiquiditySide rebuiltLiquiditySide = LiquiditySide.NO_LIQUIDITY_SIDE;
        Set<TradeId> matched = new HashSet<>();
        Map<TradeId, Decimal> prices = accountingPrices();

        for (OrderFilled fill : quantityFills()) {
            OrderFillVoided correction = corrections.get(fill.tradeId());
            if (correction != null) {
                matched.add(fill.tradeId());
            }
            Quantity removed = removedFillQty(fill, correction);
            Quantity effective = fill.lastQty().subtract(removed);
            voided = voided.saturatingAdd(removed);
            if (correction != null && !correction.isReopened()) {
                nonReopened = nonReopened.saturatingAdd(removed);
            }

            if (!effective.isZero()) {
                Decimal price = prices.getOrDefault(fill.tradeId(), fill.lastPx().asDecimal());
                totals.add(effective.asDecimal(), price);
                filled = filled.saturatingAdd(effective);
                rebuiltTradeIds.add(fill.tradeId());
                rebuiltLastTradeId = fill.tradeId();
                if (fill.positionId() != null) {
                    rebuiltPositionId = fill.positionId();
                }
                rebuiltLiquiditySide = fill.liquiditySide();
            }

            Money commission = fill.commission();
            if (commission != null) {
                Money voidedCommission = correction == null ? null : correction.commissionVoided();
                Money surviving = voidedCommission == null || voidedCommission.isZero()
                        ? commission
                        : commission.subtract(voidedCommission);
                if (!surviving.isZero()) {
                    rebuiltCommissions.merge(surviving.currency(), surviving, Money::add);
                }
            }
        }

        for (Map.Entry<TradeId, OrderFillVoided> correction : corrections.entrySet()) {
            if (!matched.contains(correction.getKey())) {
                voided = voided.saturatingAdd(correction.getValue().voidedQty());
            }
        }

        filledQty = filled;
        voidedQty = voided;
        nonReopenedVoidedQty = nonReopened;
        overfillQty = filledQty.saturatingSubtract(quantity);
        avgPx = totals.average();
        fillTotals = totals;
        commissions.clear();
        commissions.putAll(rebuiltCommissions);
        tradeIds.clear();
        tradeIds.addAll(rebuiltTradeIds);
        lastTradeId = rebuiltLastTradeId;
        positionId = rebuiltPositionId;
        liquiditySide = rebuiltLiquiditySide;
        matchingLiquiditySide = null;
        return nonReopened;
    }

    /**
     * The filled quantity and average price counting only fills at or before {@code ts}, net of
     * the voids applied so far, as upstream's {@code OrderAny::fill_totals_through}.
     */
    Order.FillTotalsThrough fillTotalsThrough(long ts) {
        boolean anyLater = false;
        for (OrderEvent event : events) {
            if (event instanceof OrderFilled fill && fill.tsEvent() > ts) {
                anyLater = true;
                break;
            }
        }
        if (!anyLater) {
            return new Order.FillTotalsThrough(filledQty, avgPx);
        }
        Quantity filled = Quantity.zero(quantity.precision());
        FillTotals totals = new FillTotals();
        for (EffectiveFill fill : effectiveFills()) {
            if (fill.tsEvent() <= ts) {
                filled = filled.saturatingAdd(fill.quantity());
                totals.add(fill.quantity().asDecimal(), fill.price());
            }
        }
        return new Order.FillTotalsThrough(filled, totals.average());
    }

    /** Sets the slippage of the average price against {@code price}, by side, as upstream. */
    void setSlippage(Price price) {
        Decimal avg = avgPx;
        slippage = null;
        if (avg == null) {
            return;
        }
        Decimal current = price.asDecimal();
        if (side == OrderSide.BUY && avg.compareTo(current) > 0) {
            slippage = avg.checkedSubtract(current);
        } else if (side == OrderSide.SELL && avg.compareTo(current) < 0) {
            slippage = current.checkedSubtract(avg);
        }
    }

    void clearSlippage() {
        slippage = null;
    }

    /** Removes {@code tag} from the order's tags, as upstream's {@code retain}. */
    void removeTag(String tag) {
        List<String> current = tags;
        if (current != null && current.contains(tag)) {
            tags = current.stream().filter(t -> !t.equals(tag)).toList();
        }
    }

    /** Whether an order of the given side and leaves quantity would only reduce the position. */
    boolean wouldReduceOnly(PositionSide positionSide, Quantity positionQty) {
        return switch (positionSide) {
            case FLAT -> false;
            case LONG -> side == OrderSide.SELL && leavesQty.compareTo(positionQty) <= 0;
            case SHORT -> side == OrderSide.BUY && leavesQty.compareTo(positionQty) <= 0;
        };
    }

    // Rust's Ord::max returns the second argument when the two are equal.
    private static Quantity max(Quantity a, Quantity b) {
        return a.compareTo(b) > 0 ? a : b;
    }

    // --- State -------------------------------------------------------------------------------

    OrderStatus status() {
        return status;
    }

    @Nullable OrderStatus previousStatus() {
        return previousStatus;
    }

    /** Clears the previous status, to reach states only corrupt input produces, for tests. */
    void clearPreviousStatus() {
        previousStatus = null;
    }

    TraderId traderId() {
        return traderId;
    }

    StrategyId strategyId() {
        return strategyId;
    }

    InstrumentId instrumentId() {
        return instrumentId;
    }

    ClientOrderId clientOrderId() {
        return clientOrderId;
    }

    @Nullable VenueOrderId venueOrderId() {
        return venueOrderId;
    }

    @Nullable PositionId positionId() {
        return positionId;
    }

    void setPositionId(@Nullable PositionId value) {
        positionId = value;
    }

    @Nullable AccountId accountId() {
        return accountId;
    }

    @Nullable TradeId lastTradeId() {
        return lastTradeId;
    }

    OrderSide side() {
        return side;
    }

    OrderType orderType() {
        return orderType;
    }

    Quantity quantity() {
        return quantity;
    }

    void setQuantity(Quantity value) {
        quantity = value;
    }

    TimeInForce timeInForce() {
        return timeInForce;
    }

    @Nullable LiquiditySide liquiditySide() {
        return liquiditySide;
    }

    void setLiquiditySide(LiquiditySide value) {
        liquiditySide = value;
    }

    @Nullable LiquiditySide matchingLiquiditySide() {
        return matchingLiquiditySide != null ? matchingLiquiditySide : liquiditySide;
    }

    void setMatchingLiquiditySide(LiquiditySide value) {
        matchingLiquiditySide = value;
    }

    boolean isReduceOnly() {
        return isReduceOnly;
    }

    boolean isQuoteQuantity() {
        return isQuoteQuantity;
    }

    void setQuoteQuantity(boolean value) {
        isQuoteQuantity = value;
    }

    @Nullable TriggerType emulationTrigger() {
        return emulationTrigger;
    }

    void setEmulationTrigger(@Nullable TriggerType value) {
        emulationTrigger = value;
    }

    @Nullable ContingencyType contingencyType() {
        return contingencyType;
    }

    @Nullable OrderListId orderListId() {
        return orderListId;
    }

    /** Puts the order in a list, here and in its first event ({@code set_order_list_id}). */
    void setOrderListId(OrderListId id) {
        events.set(0, ((OrderInitialized) events.getFirst()).withOrderListId(id));
        orderListId = id;
    }

    @Nullable List<ClientOrderId> linkedOrderIds() {
        return linkedOrderIds;
    }

    @Nullable ClientOrderId parentOrderId() {
        return parentOrderId;
    }

    @Nullable ExecAlgorithmId execAlgorithmId() {
        return execAlgorithmId;
    }

    @Nullable Map<String, String> execAlgorithmParams() {
        return execAlgorithmParams;
    }

    @Nullable ClientOrderId execSpawnId() {
        return execSpawnId;
    }

    @Nullable List<String> tags() {
        return tags;
    }

    Quantity filledQty() {
        return filledQty;
    }

    Quantity voidedQty() {
        return voidedQty;
    }

    Quantity nonReopenedVoidedQty() {
        return nonReopenedVoidedQty;
    }

    Quantity leavesQty() {
        return leavesQty;
    }

    void setLeavesQty(Quantity value) {
        leavesQty = value;
    }

    // For tests that stand in for upstream's edited serde snapshots
    void setStatus(OrderStatus value) {
        status = value;
    }

    Quantity overfillQty() {
        return overfillQty;
    }

    @Nullable Decimal avgPx() {
        return avgPx;
    }

    @Nullable Decimal slippage() {
        return slippage;
    }

    UUID4 initId() {
        return initId;
    }

    long tsInit() {
        return tsInit;
    }

    @Nullable Long tsSubmitted() {
        return tsSubmitted;
    }

    @Nullable Long tsAccepted() {
        return tsAccepted;
    }

    @Nullable Long tsClosed() {
        return tsClosed;
    }

    long tsLast() {
        return tsLast;
    }

    Map<Currency, Money> commissions() {
        return Collections.unmodifiableMap(commissions);
    }

    List<OrderEvent> events() {
        return Collections.unmodifiableList(events);
    }

    List<VenueOrderId> venueOrderIds() {
        return Collections.unmodifiableList(venueOrderIds);
    }

    List<TradeId> tradeIds() {
        return Collections.unmodifiableList(tradeIds);
    }

    OrderInitialized initEvent() {
        return (OrderInitialized) events.getFirst();
    }
}
