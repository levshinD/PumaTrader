// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/position.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.position;

import static io.pumatrader.model.position.PositionMath.add;
import static io.pumatrader.model.position.PositionMath.addPnl;
import static io.pumatrader.model.position.PositionMath.addRounded;
import static io.pumatrader.model.position.PositionMath.amount;
import static io.pumatrader.model.position.PositionMath.asF64;
import static io.pumatrader.model.position.PositionMath.check;
import static io.pumatrader.model.position.PositionMath.div;
import static io.pumatrader.model.position.PositionMath.invalid;
import static io.pumatrader.model.position.PositionMath.money;
import static io.pumatrader.model.position.PositionMath.mulRounded;
import static io.pumatrader.model.position.PositionMath.price;
import static io.pumatrader.model.position.PositionMath.proportion;
import static io.pumatrader.model.position.PositionMath.qty;
import static io.pumatrader.model.position.PositionMath.toQuantity;
import static io.pumatrader.model.position.PositionMath.quantityAdd;
import static io.pumatrader.model.position.PositionMath.sub;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.InstrumentClass;
import io.pumatrader.model.enums.OrderSide;
import io.pumatrader.model.enums.PositionSide;
import io.pumatrader.model.events.order.OrderFilled;
import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.PositionId;
import io.pumatrader.model.identifiers.StrategyId;
import io.pumatrader.model.identifiers.Symbol;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.model.identifiers.Venue;
import io.pumatrader.model.identifiers.VenueOrderId;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.FixedPoint;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * An open or closed position in one instrument, built from {@link OrderFilled} events.
 *
 * <p>A buy adds to a long or reduces a short, and a sell does the opposite. Adding updates the
 * open average; reducing realizes PnL on the closed quantity. When the quantity reaches zero the
 * position is flat and closed; a later fill with the same position ID reopens it and starts a new
 * cycle, which resets the realized PnL.
 *
 * <p>The signed quantity, average prices and cost accumulators are {@link Decimal}s, and every
 * {@link Money} result rounds half to even (ADR 0004). Inverse positions (quantity in quote units,
 * PnL in the base currency) keep the open average as the harmonic mean of the fill prices.
 *
 * <p>Positions are mutable and owned by the engine thread. An error leaves the position
 * unchanged.
 *
 * <p>Not ported yet: position adjustments, instrument settlement, fill voids and price
 * restatements, which upstream keeps in a replay journal. A fill that would restate the price of
 * a trade the position already holds is refused (see {@link #apply}).
 */
public final class Position {

    /** What applying a fill did ({@code PositionFillOutcome}). */
    public enum FillOutcome {
        /** The fill changed the position. */
        APPLIED,
        /** The fill repeats one the position already holds, and changed nothing. */
        IGNORED
    }

    // Identity and instrument terms, fixed for the position's life.
    private final TraderId traderId;
    private final StrategyId strategyId;
    private final InstrumentId instrumentId;
    private final PositionId id;
    private final AccountId accountId;
    private final int pricePrecision;
    private final int sizePrecision;
    private final Quantity multiplier;
    private final boolean isInverse;
    private final InstrumentClass instrumentClass;
    private final boolean allowsNegativePrice;
    private @Nullable Currency baseCurrency;
    private final Currency quoteCurrency;
    private final Currency settlementCurrency;

    // Fills: the current cycle's, and every fill applied, which stands in for upstream's replay
    // journal in the duplicate checks.
    private List<OrderFilled> events = new ArrayList<>();
    private Set<TradeId> tradeIds = new LinkedHashSet<>();
    private final List<OrderFilled> history = new ArrayList<>();

    // Derived state.
    private ClientOrderId openingOrderId;
    private @Nullable ClientOrderId closingOrderId;
    private OrderSide entry;
    private PositionSide side = PositionSide.FLAT;
    private Decimal signedQty = Decimal.ZERO;
    private Quantity quantity;
    private Quantity peakQty;
    private long tsInit;
    private long tsOpened;
    private long tsLast;
    private @Nullable Long tsClosed;
    private long durationNs;
    private Decimal avgPxOpen;
    private @Nullable Decimal avgPxClose;
    private double realizedReturn;
    private @Nullable Money realizedPnl;
    private Quantity buyQty;
    private Quantity sellQty;
    private LinkedHashMap<Currency, Money> commissions = new LinkedHashMap<>();
    private Decimal costOpen = Decimal.ZERO;
    private Decimal costClose = Decimal.ZERO;
    private Decimal qtyClosed = Decimal.ZERO;
    private Decimal realizedPnlRemainder = Decimal.ZERO;
    private Decimal inverseGrossPnlClosed = Decimal.ZERO;
    private Decimal inverseEntryNotionalClosed = Decimal.ZERO;

    /**
     * Opens a position on {@code instrument} from its first fill ({@code new_checked}).
     *
     * @throws IllegalArgumentException if the fill is for another instrument, has no position ID,
     *     or cannot be applied
     */
    public Position(Instrument instrument, OrderFilled fill) {
        checkEqual(instrument.id(), fill.instrumentId(), "instrument.id()", "fill.instrument_id");
        this.traderId = fill.traderId();
        this.strategyId = fill.strategyId();
        this.instrumentId = fill.instrumentId();
        this.id = fillPositionId(fill);
        this.accountId = fill.accountId();
        this.pricePrecision = instrument.pricePrecision();
        this.sizePrecision = instrument.sizePrecision();
        this.multiplier = instrument.multiplier();
        this.isInverse = instrument.isInverse();
        this.instrumentClass = instrument.instrumentClass();
        this.allowsNegativePrice = instrument.allowsNegativePrice();
        this.baseCurrency = instrument.baseCurrency().orElse(null);
        this.quoteCurrency = instrument.quoteCurrency();
        this.settlementCurrency = instrument.costCurrency();
        this.openingOrderId = fill.clientOrderId();
        this.entry = fill.orderSide();
        this.quantity = fill.lastQty();
        this.peakQty = fill.lastQty();
        this.tsInit = fill.tsInit();
        this.tsOpened = fill.tsEvent();
        this.tsLast = fill.tsEvent();
        this.avgPxOpen = price(fill.lastPx());
        this.buyQty = Quantity.zero(sizePrecision);
        this.sellQty = Quantity.zero(sizePrecision);
        applyFill(fill);
    }

    /** A copy of the derived state, with the same fill lists, for an all-or-nothing update. */
    private Position(Position other) {
        this.traderId = other.traderId;
        this.strategyId = other.strategyId;
        this.instrumentId = other.instrumentId;
        this.id = other.id;
        this.accountId = other.accountId;
        this.pricePrecision = other.pricePrecision;
        this.sizePrecision = other.sizePrecision;
        this.multiplier = other.multiplier;
        this.isInverse = other.isInverse;
        this.instrumentClass = other.instrumentClass;
        this.allowsNegativePrice = other.allowsNegativePrice;
        this.baseCurrency = other.baseCurrency;
        this.quoteCurrency = other.quoteCurrency;
        this.settlementCurrency = other.settlementCurrency;
        this.openingOrderId = other.openingOrderId;
        this.entry = other.entry;
        this.quantity = other.quantity;
        this.peakQty = other.peakQty;
        this.avgPxOpen = other.avgPxOpen;
        this.buyQty = other.buyQty;
        this.sellQty = other.sellQty;
        copyDerived(other, this);
    }

    private static void copyDerived(Position from, Position to) {
        to.openingOrderId = from.openingOrderId;
        to.closingOrderId = from.closingOrderId;
        to.entry = from.entry;
        to.side = from.side;
        to.signedQty = from.signedQty;
        to.quantity = from.quantity;
        to.peakQty = from.peakQty;
        to.tsInit = from.tsInit;
        to.tsOpened = from.tsOpened;
        to.tsLast = from.tsLast;
        to.tsClosed = from.tsClosed;
        to.durationNs = from.durationNs;
        to.avgPxOpen = from.avgPxOpen;
        to.avgPxClose = from.avgPxClose;
        to.realizedReturn = from.realizedReturn;
        to.realizedPnl = from.realizedPnl;
        to.buyQty = from.buyQty;
        to.sellQty = from.sellQty;
        to.commissions = new LinkedHashMap<>(from.commissions);
        to.costOpen = from.costOpen;
        to.costClose = from.costClose;
        to.qtyClosed = from.qtyClosed;
        to.realizedPnlRemainder = from.realizedPnlRemainder;
        to.inverseGrossPnlClosed = from.inverseGrossPnlClosed;
        to.inverseEntryNotionalClosed = from.inverseEntryNotionalClosed;
    }

    /** Upstream's {@code check_equal}, with its message. */
    private static void checkEqual(Object lhs, Object rhs, String lhsParam, String rhsParam) {
        if (!lhs.equals(rhs)) {
            throw invalid("'" + lhsParam + "' value of " + lhs + " was not equal to '" + rhsParam
                    + "' value of " + rhs);
        }
    }

    private static PositionId fillPositionId(OrderFilled fill) {
        PositionId positionId = fill.positionId();
        if (positionId == null) {
            throw invalid("`fill.position_id` was None");
        }
        return positionId;
    }

    // ---------------------------------------------------------------------------------------------
    // Applying fills
    // ---------------------------------------------------------------------------------------------

    /**
     * Applies a fill ({@code try_apply_with_outcome}).
     *
     * <p>A fill the position already holds (the same event ID, or a trade ID from an earlier
     * cycle) is ignored. A second fill for a trade in the current cycle is an error, unless it is
     * for the same order at a new price, which upstream applies as a price restatement and which
     * is refused here until restatements are ported.
     *
     * @return whether the fill changed the position
     * @throws IllegalArgumentException if the fill is for another instrument or position, repeats
     *     a trade ID, or its arithmetic cannot be represented
     * @throws UnsupportedOperationException if the fill would restate a trade's price
     */
    public FillOutcome apply(OrderFilled fill) {
        checkEqual(instrumentId, fill.instrumentId(), "self.instrument_id", "fill.instrument_id");
        checkEqual(id, fillPositionId(fill), "self.id", "fill.position_id");
        return applyFill(fill);
    }

    private FillOutcome applyFill(OrderFilled fill) {
        if (tradeIds.contains(fill.tradeId()) && historyHasEvent(fill)) {
            return FillOutcome.IGNORED;
        }
        Decimal lastPx = price(fill.lastPx());
        Decimal lastQty = qty(fill.lastQty());
        if (isPriceRestatement(fill)) {
            throw new UnsupportedOperationException("Position price restatements are not ported:"
                    + " trade_id " + fill.tradeId() + " was already applied at another price");
        }
        if ((side == PositionSide.FLAT || !tradeIds.contains(fill.tradeId()))
                && isDuplicateReplayFill(fill)) {
            return FillOutcome.IGNORED;
        }
        boolean resets = side == PositionSide.FLAT;
        if (!resets) {
            check(!tradeIds.contains(fill.tradeId()),
                    "`fill.trade_id` already contained in `trade_ids`");
        }
        Position next = new Position(this);
        next.prepareFill(fill, lastPx, lastQty, resets);
        copyDerived(next, this);
        if (resets) {
            events = new ArrayList<>();
            tradeIds = new LinkedHashSet<>();
        }
        events.add(fill);
        tradeIds.add(fill.tradeId());
        history.add(fill);
        assert invariantsHold() : "position invariants broken: " + this;
        return FillOutcome.APPLIED;
    }

    private boolean historyHasEvent(OrderFilled fill) {
        return history.stream().anyMatch(e -> e.eventId().equals(fill.eventId()));
    }

    /** Whether the fill repeats a trade in the position's history ({@code is_duplicate_replay_fill}). */
    private boolean isDuplicateReplayFill(OrderFilled fill) {
        if (tradeIds.contains(fill.tradeId())) {
            boolean continuesLatestFill = fill.causationId() != null && !events.isEmpty()
                    && events.getLast().tradeId().equals(fill.tradeId())
                    && events.getLast().eventId().equals(fill.causationId());
            return !continuesLatestFill || history.stream().anyMatch(e ->
                    e.tradeId().equals(fill.tradeId())
                            && Objects.equals(e.causationId(), fill.causationId()));
        }
        boolean historyStartsCurrentCycle = history.isEmpty() || (!events.isEmpty()
                && history.getFirst().eventId().equals(events.getFirst().eventId()));
        if (historyStartsCurrentCycle) {
            return false;
        }
        return history.stream().anyMatch(e -> e.tradeId().equals(fill.tradeId()));
    }

    /**
     * Whether the fill gives a trade of the current cycle a new price ({@code
     * is_price_restatement}).
     */
    private boolean isPriceRestatement(OrderFilled fill) {
        if (side == PositionSide.FLAT || quantity.isZero()
                || !tradeIds.contains(fill.tradeId())) {
            return false;
        }
        @Nullable OrderFilled previous = null;
        for (OrderFilled existing : history) {
            if (!existing.clientOrderId().equals(fill.clientOrderId())
                    || !existing.tradeId().equals(fill.tradeId())) {
                continue;
            }
            if (existing.eventId().equals(fill.eventId())) {
                break;
            }
            previous = existing;
        }
        return previous != null && !previous.lastPx().equals(fill.lastPx());
    }

    private void prepareFill(OrderFilled fill, Decimal lastPx, Decimal lastQty, boolean resets) {
        if (resets) {
            resetCycle(fill);
        }
        Money commission = fill.commission();
        if (commission != null) {
            commissions.put(commission.currency(), commissionTotal(commission));
        }
        handleOrderFill(fill, lastPx, lastQty);
        quantity = toQuantity(signedQty.abs(), sizePrecision);
        // Rust's max keeps the second operand on a tie.
        if (quantity.compareTo(peakQty) >= 0) {
            peakQty = quantity;
        }
        if (quantity.isZero()) {
            side = PositionSide.FLAT;
            signedQty = Decimal.ZERO;
            closingOrderId = fill.clientOrderId();
            tsClosed = fill.tsEvent();
            durationNs = Math.max(0, fill.tsEvent() - tsOpened);
        } else if (signedQty.signum() > 0) {
            entry = OrderSide.BUY;
            side = PositionSide.LONG;
        } else {
            entry = OrderSide.SELL;
            side = PositionSide.SHORT;
        }
        tsLast = fill.tsEvent();
    }

    private void resetCycle(OrderFilled fill) {
        buyQty = Quantity.zero(sizePrecision);
        sellQty = Quantity.zero(sizePrecision);
        commissions = new LinkedHashMap<>();
        openingOrderId = fill.clientOrderId();
        closingOrderId = null;
        peakQty = Quantity.zero(sizePrecision);
        tsInit = fill.tsInit();
        tsOpened = fill.tsEvent();
        tsClosed = null;
        durationNs = 0;
        avgPxOpen = price(fill.lastPx());
        realizedPnl = null;
        costOpen = Decimal.ZERO;
        resetCloseAccounting();
        realizedPnlRemainder = Decimal.ZERO;
    }

    private void resetCloseAccounting() {
        avgPxClose = null;
        realizedReturn = 0.0;
        costClose = Decimal.ZERO;
        qtyClosed = Decimal.ZERO;
        inverseGrossPnlClosed = Decimal.ZERO;
        inverseEntryNotionalClosed = Decimal.ZERO;
    }

    private Money commissionTotal(Money commission) {
        Money total = commissions.get(commission.currency());
        if (total == null) {
            return commission;
        }
        Money sum = total.checkedAdd(commission);
        if (sum == null) {
            throw invalid("position commission overflow");
        }
        return sum;
    }

    private void handleOrderFill(OrderFilled fill, Decimal lastPx, Decimal lastQty) {
        check(lastQty.signum() > 0, "fill quantity must be positive");
        Decimal priorQty = signedQty.abs();
        boolean increases = signedQty.isZero()
                || (signedQty.signum() > 0) == (fill.orderSide() == OrderSide.BUY);
        Money fee = fill.commission();
        Decimal commission = fee != null && fee.currency().equals(settlementCurrency)
                ? amount(fee) : Decimal.ZERO;

        if (increases) {
            openFill(lastPx, lastQty, priorQty);
            accumulatePnl(commission.negate());
        } else {
            closeFill(lastPx, min(lastQty, priorQty), priorQty, commission);
            if (lastQty.compareTo(priorQty) > 0) {
                Decimal openingQty = sub(lastQty, priorQty);
                costOpen = mulRounded(lastPx, openingQty);
                avgPxOpen = lastPx;
                resetCloseAccounting();
                buyQty = Quantity.zero(sizePrecision);
                sellQty = Quantity.zero(sizePrecision);
            }
        }

        Decimal signed = fill.orderSide() == OrderSide.BUY ? lastQty : lastQty.negate();
        signedQty = add(signedQty, signed);

        Quantity filled = !increases && lastQty.compareTo(priorQty) > 0
                ? toQuantity(sub(lastQty, priorQty), sizePrecision) : fill.lastQty();
        if (fill.orderSide() == OrderSide.BUY) {
            buyQty = quantityAdd(buyQty, filled, sizePrecision);
        } else {
            sellQty = quantityAdd(sellQty, filled, sizePrecision);
        }
    }

    private static Decimal min(Decimal a, Decimal b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    private boolean dividesNotionalByPrice() {
        return instrumentClass.dividesNotionalByPrice(isInverse);
    }

    private void openFill(Decimal lastPx, Decimal lastQty, Decimal priorQty) {
        Decimal openQty = add(priorQty, lastQty);
        if (!priorQty.isZero() && dividesNotionalByPrice()) {
            Decimal avgPx = avgPxOpen;
            check(avgPx.signum() > 0 && lastPx.signum() > 0, "inverse prices must be positive");
            // Cross-multiply the harmonic mean to avoid rounding reciprocal prices.
            Decimal numerator = mulRounded(mulRounded(openQty, avgPx), lastPx);
            Decimal denominator = addRounded(mulRounded(priorQty, lastPx),
                    mulRounded(lastQty, avgPx));
            avgPxOpen = div(numerator, denominator);
            costOpen = mulRounded(avgPxOpen, openQty);
        } else {
            costOpen = addRounded(costOpen, mulRounded(lastPx, lastQty));
            avgPxOpen = div(costOpen, openQty);
        }
    }

    private void closeFill(Decimal lastPx, Decimal closingQty, Decimal priorQty,
            Decimal commission) {
        boolean inverse = dividesNotionalByPrice();
        Decimal allocatedCost = inverse ? Decimal.ZERO
                : closingQty.equals(priorQty) ? costOpen
                : proportion(costOpen, closingQty, priorQty);

        PnlFromCost result = pnlFromCost(lastPx, closingQty, allocatedCost, priorQty, costOpen);
        Decimal pnl = result.pnl();

        Decimal nextCostOpen = inverse ? mulRounded(avgPxOpen, sub(priorQty, closingQty))
                : sub(costOpen, allocatedCost);
        Decimal nextCostClose = addRounded(costClose, mulRounded(lastPx, closingQty));
        Decimal nextQtyClosed = add(qtyClosed, closingQty);
        Decimal nextAvgPxClose = div(nextCostClose, nextQtyClosed);
        Decimal grossPnlClosed = inverseGrossPnlClosed;
        Decimal entryNotionalClosed = inverseEntryNotionalClosed;

        double nextReturn;
        Decimal entryValue = result.inverseEntryValue();
        if (entryValue != null) {
            Decimal entryNotional = mulRounded(mulRounded(closingQty, entryValue),
                    qty(multiplier));
            grossPnlClosed = addPnl(grossPnlClosed, pnl, settlementCurrency);
            entryNotionalClosed = addRounded(entryNotionalClosed, entryNotional);
            nextReturn = entryNotionalClosed.isZero() ? 0.0
                    : asF64(grossPnlClosed) / asF64(entryNotionalClosed);
        } else {
            nextReturn = calculateReturn(avgPxOpen, nextAvgPxClose);
        }

        accumulatePnl(addPnl(pnl, commission.negate(), settlementCurrency));
        costOpen = nextCostOpen;
        costClose = nextCostClose;
        qtyClosed = nextQtyClosed;
        avgPxClose = nextAvgPxClose;
        realizedReturn = nextReturn;
        inverseGrossPnlClosed = grossPnlClosed;
        inverseEntryNotionalClosed = entryNotionalClosed;
    }

    private void accumulatePnl(Decimal change) {
        Decimal total = addPnl(realizedDecimal(), change, settlementCurrency);
        Money rounded = money(total, settlementCurrency);
        realizedPnlRemainder = sub(total, amount(rounded));
        realizedPnl = rounded;
    }

    private Decimal realizedDecimal() {
        Decimal prior = Decimal.ZERO;
        Money pnl = realizedPnl;
        if (pnl != null) {
            checkEqual(pnl.currency(), settlementCurrency, "realized_pnl.currency",
                    "settlement_currency");
            prior = amount(pnl);
        }
        return add(prior, realizedPnlRemainder);
    }

    /** A PnL amount and, for inverse positions, the entry value per unit it was measured from. */
    private record PnlFromCost(Decimal pnl, @Nullable Decimal inverseEntryValue) {}

    /**
     * The PnL of closing {@code qty} at {@code lastPx} against {@code cost} ({@code
     * pnl_from_cost}). Linear: {@code lastPx × qty − cost}. Inverse: {@code qty × (priorQty ÷
     * basisCost − 1 ÷ lastPx)}. Negated for shorts, then times the multiplier unless it is 1.
     */
    private PnlFromCost pnlFromCost(Decimal lastPx, Decimal qty, Decimal cost, Decimal priorQty,
            Decimal basisCost) {
        Decimal difference;
        @Nullable Decimal entryValue = null;
        if (dividesNotionalByPrice()) {
            check(baseCurrency != null, "inverse position requires base currency");
            check(lastPx.signum() > 0 && basisCost.signum() > 0,
                    "inverse prices must be positive");
            Decimal entry = div(priorQty, basisCost);
            Decimal exit = div(Decimal.ONE, lastPx);
            difference = mulRounded(qty, addRounded(entry, exit.negate()));
            entryValue = entry;
        } else {
            difference = addRounded(mulRounded(lastPx, qty), cost.negate());
        }
        if (signedQty.signum() < 0) {
            difference = difference.negate();
        }
        if (multiplier.precision() <= FixedPoint.FIXED_PRECISION
                && multiplier.raw() == FixedPoint.FIXED_SCALAR) {
            return new PnlFromCost(difference, entryValue);
        }
        return new PnlFromCost(mulRounded(difference, PositionMath.qty(multiplier)), entryValue);
    }

    /** The return from {@code open} to {@code close} for the current side; package-private for tests. */
    double calculateReturn(Decimal open, Decimal close) {
        if (open.isZero()) {
            return 0.0;
        }
        double o = asF64(open);
        double c = asF64(close);
        double points = side == PositionSide.SHORT ? o - c : c - o;
        return points / o;
    }

    private boolean invariantsHold() {
        boolean sideMatches = switch (side) {
            case LONG -> signedQty.signum() > 0;
            case SHORT -> signedQty.signum() < 0;
            case FLAT -> signedQty.isZero();
        };
        return sideMatches && peakQty.compareTo(quantity) >= 0;
    }

    // ---------------------------------------------------------------------------------------------
    // PnL and valuation
    // ---------------------------------------------------------------------------------------------

    /**
     * The realized PnL increment of reducing the position by {@code quantity} at {@code last},
     * carrying the position's fractional PnL into the rounding ({@code try_realized_pnl}). The
     * quantity is capped at the open quantity.
     *
     * @throws IllegalArgumentException if inverse prices are not positive or the arithmetic
     *     cannot be represented
     */
    public Money realizedPnl(Price last, Quantity quantity) {
        Decimal open = signedQty.abs();
        Decimal q = min(qty(quantity), open);
        if (q.isZero()) {
            return Money.zero(settlementCurrency);
        }
        Decimal cost = q.equals(open) ? costOpen : proportion(costOpen, q, open);
        Decimal pnl = pnlFromCost(price(last), q, cost, open, costOpen).pnl();
        Decimal total = addPnl(realizedDecimal(), pnl, settlementCurrency);
        Money rounded = money(total, settlementCurrency);
        Money prior = realizedPnl != null ? realizedPnl : Money.zero(settlementCurrency);
        Money increment = rounded.checkedSubtract(prior);
        if (increment == null) {
            throw invalid("position PnL increment overflow");
        }
        return increment;
    }

    /**
     * The PnL of {@code quantity} between two average prices ({@code calculate_pnl}). The quantity
     * is capped at the open quantity.
     *
     * @throws IllegalArgumentException if inverse prices are not positive or the arithmetic
     *     cannot be represented
     */
    public Money calculatePnl(Decimal avgPxOpen, Decimal avgPxClose, Quantity quantity) {
        Decimal open = signedQty.abs();
        Decimal q = min(qty(quantity), open);
        if (q.isZero()) {
            return Money.zero(settlementCurrency);
        }
        Decimal cost = mulRounded(avgPxOpen, q);
        Decimal basisCost = mulRounded(avgPxOpen, open);
        return money(pnlFromCost(avgPxClose, q, cost, open, basisCost).pnl(), settlementCurrency);
    }

    /**
     * Realized plus unrealized PnL at {@code last} ({@code total_pnl}).
     *
     * @throws IllegalArgumentException if the PnL cannot be calculated or represented
     */
    public Money totalPnl(Price last) {
        Decimal total = addPnl(realizedDecimal(), unrealizedDecimal(last), settlementCurrency);
        return money(total, settlementCurrency);
    }

    /**
     * The PnL of the open quantity at {@code last} ({@code unrealized_pnl}); zero when flat.
     *
     * @throws IllegalArgumentException if the PnL cannot be calculated or represented
     */
    public Money unrealizedPnl(Price last) {
        return money(unrealizedDecimal(last), settlementCurrency);
    }

    private Decimal unrealizedDecimal(Price last) {
        if (side == PositionSide.FLAT) {
            return Decimal.ZERO;
        }
        Decimal open = signedQty.abs();
        return pnlFromCost(price(last), open, costOpen, open, costOpen).pnl();
    }

    /**
     * The notional value at {@code last}: in the base currency for inverse instruments, otherwise
     * in the settlement currency ({@code try_notional_value}).
     *
     * @throws IllegalArgumentException if an inverse position has no base currency, the price is
     *     not positive where notional divides by it, or the value cannot be represented
     */
    public Money notionalValue(Price last) {
        Currency currency;
        if (isInverse) {
            if (baseCurrency == null) {
                throw invalid("inverse position " + instrumentId + " has no base currency");
            }
            currency = baseCurrency;
        } else {
            currency = settlementCurrency;
        }
        return PositionMath.notional(quantity, last, multiplier, dividesNotionalByPrice(),
                currency);
    }

    // ---------------------------------------------------------------------------------------------
    // Queries
    // ---------------------------------------------------------------------------------------------

    /** The order side that would close the position, or null when flat. */
    public @Nullable OrderSide closingOrderSide() {
        return switch (side) {
            case LONG -> OrderSide.SELL;
            case SHORT -> OrderSide.BUY;
            case FLAT -> null;
        };
    }

    /** Whether {@code side} differs from the entry side. */
    public boolean isOppositeSide(OrderSide side) {
        return entry != side;
    }

    public Symbol symbol() {
        return instrumentId.symbol();
    }

    public Venue venue() {
        return instrumentId.venue();
    }

    /** The number of fills in the current cycle. */
    public int eventCount() {
        return events.size();
    }

    /** The current cycle's fills, in order. */
    public List<OrderFilled> events() {
        return Collections.unmodifiableList(events);
    }

    /** The current cycle's distinct client order IDs, sorted. */
    public List<ClientOrderId> clientOrderIds() {
        return sortedDistinct(OrderFilled::clientOrderId);
    }

    /** The current cycle's distinct venue order IDs, sorted. */
    public List<VenueOrderId> venueOrderIds() {
        return sortedDistinct(OrderFilled::venueOrderId);
    }

    /** The current cycle's distinct trade IDs, sorted. */
    public List<TradeId> tradeIds() {
        return sortedDistinct(OrderFilled::tradeId);
    }

    private <T extends Comparable<T>> List<T> sortedDistinct(Function<OrderFilled, T> key) {
        TreeSet<T> values = new TreeSet<>();
        for (OrderFilled fill : events) {
            values.add(key.apply(fill));
        }
        return List.copyOf(values);
    }

    /** The current cycle's last fill, or null. */
    public @Nullable OrderFilled lastEvent() {
        return events.isEmpty() ? null : events.getLast();
    }

    /** The current cycle's last trade ID, or null. */
    public @Nullable TradeId lastTradeId() {
        return events.isEmpty() ? null : events.getLast().tradeId();
    }

    public boolean isLong() {
        return side == PositionSide.LONG;
    }

    public boolean isShort() {
        return side == PositionSide.SHORT;
    }

    /** Whether the position holds a quantity and has no close time. */
    public boolean isOpen() {
        return side != PositionSide.FLAT && tsClosed == null;
    }

    /** Whether the position is flat with a close time. */
    public boolean isClosed() {
        return side == PositionSide.FLAT && tsClosed != null;
    }

    /** The commissions of the current cycle, one per currency in first-seen order. */
    public List<Money> commissions() {
        return List.copyOf(commissions.values());
    }

    /** The commissions of the current cycle by currency, in first-seen order. */
    public Map<Currency, Money> commissionsByCurrency() {
        return Collections.unmodifiableMap(commissions);
    }

    // ---------------------------------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------------------------------

    public TraderId traderId() {
        return traderId;
    }

    public StrategyId strategyId() {
        return strategyId;
    }

    public InstrumentId instrumentId() {
        return instrumentId;
    }

    public PositionId id() {
        return id;
    }

    public AccountId accountId() {
        return accountId;
    }

    /** The order that opened the current cycle. */
    public ClientOrderId openingOrderId() {
        return openingOrderId;
    }

    /** The order that last closed the position, or null while open. */
    public @Nullable ClientOrderId closingOrderId() {
        return closingOrderId;
    }

    /** The side of the order that opened the current direction. */
    public OrderSide entry() {
        return entry;
    }

    public PositionSide side() {
        return side;
    }

    /** The signed quantity: positive long, negative short. */
    public Decimal signedQty() {
        return signedQty;
    }

    /** The open quantity, {@code |signedQty|}. */
    public Quantity quantity() {
        return quantity;
    }

    /** The largest quantity reached in the current cycle. */
    public Quantity peakQty() {
        return peakQty;
    }

    public int pricePrecision() {
        return pricePrecision;
    }

    public int sizePrecision() {
        return sizePrecision;
    }

    public Quantity multiplier() {
        return multiplier;
    }

    public boolean isInverse() {
        return isInverse;
    }

    public InstrumentClass instrumentClass() {
        return instrumentClass;
    }

    /**
     * Whether the instrument allowed negative prices when the position opened ({@code
     * allows_negative_price}). The cache values positions with it when the instrument is not
     * cached.
     */
    public boolean allowsNegativePrice() {
        return allowsNegativePrice;
    }

    public @Nullable Currency baseCurrency() {
        return baseCurrency;
    }

    public Currency quoteCurrency() {
        return quoteCurrency;
    }

    /** The currency PnL is realized in: the instrument's cost currency. */
    public Currency settlementCurrency() {
        return settlementCurrency;
    }

    public long tsInit() {
        return tsInit;
    }

    public long tsOpened() {
        return tsOpened;
    }

    public long tsLast() {
        return tsLast;
    }

    public @Nullable Long tsClosed() {
        return tsClosed;
    }

    /** Nanoseconds from opening to the last close, never negative. */
    public long durationNs() {
        return durationNs;
    }

    public Decimal avgPxOpen() {
        return avgPxOpen;
    }

    /** The average closing price of the current cycle, or null before any reduction. */
    public @Nullable Decimal avgPxClose() {
        return avgPxClose;
    }

    /**
     * The return of the closed quantity, a reporting ratio. For inverse positions it is gross
     * closing PnL over the entry notional those closes consumed, without fees.
     */
    public double realizedReturn() {
        return realizedReturn;
    }

    /** The realized PnL of the current cycle, net of settlement-currency commissions. */
    public @Nullable Money realizedPnl() {
        return realizedPnl;
    }

    /** The bought quantity of the current direction. */
    public Quantity buyQty() {
        return buyQty;
    }

    /** The sold quantity of the current direction. */
    public Quantity sellQty() {
        return sellQty;
    }

    /** The cost basis of the open quantity. */
    public Decimal costOpen() {
        return costOpen;
    }

    /** The sum of closing price times quantity in the current direction. */
    public Decimal costClose() {
        return costClose;
    }

    /** The quantity closed in the current direction. */
    public Decimal qtyClosed() {
        return qtyClosed;
    }

    /** The part of the realized PnL below one raw {@link Money} unit, carried forward. */
    public Decimal realizedPnlRemainder() {
        return realizedPnlRemainder;
    }

    /** Gross PnL of inverse closes in the current direction. */
    public Decimal inverseGrossPnlClosed() {
        return inverseGrossPnlClosed;
    }

    /** Entry notional consumed by inverse closes in the current direction. */
    public Decimal inverseEntryNotionalClosed() {
        return inverseEntryNotionalClosed;
    }

    /** For a test that stands in for upstream editing the field: drops the base currency. */
    void clearBaseCurrencyForTest() {
        baseCurrency = null;
    }

    // ---------------------------------------------------------------------------------------------
    // Object
    // ---------------------------------------------------------------------------------------------

    /** Positions are equal when their IDs are. */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Position position && id.equals(position.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    /** Upstream's form, such as {@code Position(LONG 100_000 AUD/USD.SIM, id=1)}. */
    @Override
    public String toString() {
        String qty = quantity.equals(Quantity.zero(sizePrecision)) ? ""
                : quantity.toFormattedString() + " ";
        return "Position(" + side + " " + qty + instrumentId + ", id=" + id + ")";
    }
}
