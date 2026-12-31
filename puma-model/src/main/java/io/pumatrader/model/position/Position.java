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
import io.pumatrader.model.types.Currency;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * An open or closed position in one instrument, read-only: its fills, quantity, average prices
 * and PnL. The engine changes it through {@link MutablePosition}.
 *
 * <p>This is a live view. A position kept by a strategy shows later fills, where upstream hands
 * out copies; save the values to keep them. Positions are owned by the engine thread; never
 * share one across threads (CLAUDE.md). Optional values are null when absent.
 */
public sealed interface Position permits MutablePosition {

    /**
     * The realized PnL increment of reducing the position by {@code quantity} at {@code last},
     * carrying the position's fractional PnL into the rounding ({@code try_realized_pnl}). The
     * quantity is capped at the open quantity.
     *
     * @throws IllegalArgumentException if inverse prices are not positive or the arithmetic
     *     cannot be represented
     */
    Money realizedPnl(Price last, Quantity quantity);

    /**
     * The PnL of {@code quantity} between two average prices ({@code calculate_pnl}). The quantity
     * is capped at the open quantity.
     *
     * @throws IllegalArgumentException if inverse prices are not positive or the arithmetic
     *     cannot be represented
     */
    Money calculatePnl(Decimal avgPxOpen, Decimal avgPxClose, Quantity quantity);

    /**
     * Realized plus unrealized PnL at {@code last} ({@code total_pnl}).
     *
     * @throws IllegalArgumentException if the PnL cannot be calculated or represented
     */
    Money totalPnl(Price last);

    /**
     * The PnL of the open quantity at {@code last} ({@code unrealized_pnl}); zero when flat.
     *
     * @throws IllegalArgumentException if the PnL cannot be calculated or represented
     */
    Money unrealizedPnl(Price last);

    /**
     * The notional value at {@code last}: in the base currency for inverse instruments, otherwise
     * in the settlement currency ({@code try_notional_value}).
     *
     * @throws IllegalArgumentException if an inverse position has no base currency, the price is
     *     not positive where notional divides by it, or the value cannot be represented
     */
    Money notionalValue(Price last);

    /** The order side that would close the position, or null when flat. */
    @Nullable OrderSide closingOrderSide();

    /** Whether {@code side} differs from the entry side. */
    boolean isOppositeSide(OrderSide side);

    Symbol symbol();

    Venue venue();

    /** The number of fills in the current cycle. */
    int eventCount();

    /** The current cycle's fills, in order. */
    List<OrderFilled> events();

    /** The current cycle's distinct client order IDs, sorted. */
    List<ClientOrderId> clientOrderIds();

    /** The current cycle's distinct venue order IDs, sorted. */
    List<VenueOrderId> venueOrderIds();

    /** The current cycle's distinct trade IDs, sorted. */
    List<TradeId> tradeIds();

    /** The current cycle's last fill, or null. */
    @Nullable OrderFilled lastEvent();

    /** The current cycle's last trade ID, or null. */
    @Nullable TradeId lastTradeId();

    boolean isLong();

    boolean isShort();

    /** Whether the position holds a quantity and has no close time. */
    boolean isOpen();

    /** Whether the position is flat with a close time. */
    boolean isClosed();

    /** The commissions of the current cycle, one per currency in first-seen order. */
    List<Money> commissions();

    /** The commissions of the current cycle by currency, in first-seen order. */
    Map<Currency, Money> commissionsByCurrency();

    TraderId traderId();

    StrategyId strategyId();

    InstrumentId instrumentId();

    PositionId id();

    AccountId accountId();

    /** The order that opened the current cycle. */
    ClientOrderId openingOrderId();

    /** The order that last closed the position, or null while open. */
    @Nullable ClientOrderId closingOrderId();

    /** The side of the order that opened the current direction. */
    OrderSide entry();

    PositionSide side();

    /** The signed quantity: positive long, negative short. */
    Decimal signedQty();

    /** The open quantity, {@code |signedQty|}. */
    Quantity quantity();

    /** The largest quantity reached in the current cycle. */
    Quantity peakQty();

    int pricePrecision();

    int sizePrecision();

    Quantity multiplier();

    boolean isInverse();

    InstrumentClass instrumentClass();

    /**
     * Whether the instrument allowed negative prices when the position opened ({@code
     * allows_negative_price}). The cache values positions with it when the instrument is not
     * cached.
     */
    boolean allowsNegativePrice();

    @Nullable Currency baseCurrency();

    Currency quoteCurrency();

    /** The currency PnL is realized in: the instrument's cost currency. */
    Currency settlementCurrency();

    long tsInit();

    long tsOpened();

    long tsLast();

    @Nullable Long tsClosed();

    /** Nanoseconds from opening to the last close, never negative. */
    long durationNs();

    Decimal avgPxOpen();

    /** The average closing price of the current cycle, or null before any reduction. */
    @Nullable Decimal avgPxClose();

    /**
     * The return of the closed quantity, a reporting ratio. For inverse positions it is gross
     * closing PnL over the entry notional those closes consumed, without fees.
     */
    double realizedReturn();

    /** The realized PnL of the current cycle, net of settlement-currency commissions. */
    @Nullable Money realizedPnl();

    /** The bought quantity of the current direction. */
    Quantity buyQty();

    /** The sold quantity of the current direction. */
    Quantity sellQty();

    /** The cost basis of the open quantity. */
    Decimal costOpen();

    /** The sum of closing price times quantity in the current direction. */
    Decimal costClose();

    /** The quantity closed in the current direction. */
    Decimal qtyClosed();

    /** The part of the realized PnL below one raw {@link Money} unit, carried forward. */
    Decimal realizedPnlRemainder();

    /** Gross PnL of inverse closes in the current direction. */
    Decimal inverseGrossPnlClosed();

    /** Entry notional consumed by inverse closes in the current direction. */
    Decimal inverseEntryNotionalClosed();
}
