// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import java.util.Locale;

/**
 * A method of a Python strategy or actor that the engine calls. Its Python name is {@link #pythonName()}.
 * The {@code pumatrader} package refuses a class that overrides an upstream hook missing here.
 */
public enum PythonHook {
    ON_START(false, false),
    ON_STOP(false, false),
    ON_RESUME(false, false),
    ON_RESET(false, false),
    ON_DISPOSE(false, false),
    ON_DEGRADE(false, false),
    ON_FAULT(false, false),
    ON_SAVE(false, false),
    ON_LOAD(true, false),
    ON_TIME_EVENT(true, false),
    ON_INSTRUMENT(true, false),
    ON_QUOTE(true, false),
    ON_TRADE(true, false),
    ON_BAR(true, false),
    ON_MARK_PRICE(true, false),
    ON_INDEX_PRICE(true, false),
    ON_FUNDING_RATE(true, false),
    ON_HISTORICAL_QUOTES(true, false),
    ON_HISTORICAL_TRADES(true, false),
    ON_HISTORICAL_BARS(true, false),
    ON_HISTORICAL_FUNDING_RATES(true, false),
    ON_DATA_RESPONSE(true, false),
    ON_MARKET_EXIT(false, true),
    POST_MARKET_EXIT(false, true),
    ON_ORDER_EVENT(true, true),
    ON_ORDER_INITIALIZED(true, true),
    ON_ORDER_DENIED(true, true),
    ON_ORDER_EMULATED(true, true),
    ON_ORDER_RELEASED(true, true),
    ON_ORDER_SUBMITTED(true, true),
    ON_ORDER_REJECTED(true, true),
    ON_ORDER_ACCEPTED(true, true),
    ON_ORDER_CANCELED(true, true),
    ON_ORDER_EXPIRED(true, true),
    ON_ORDER_TRIGGERED(true, true),
    ON_ORDER_PENDING_UPDATE(true, true),
    ON_ORDER_PENDING_CANCEL(true, true),
    ON_ORDER_MODIFY_DENIED(true, true),
    ON_ORDER_MODIFY_REJECTED(true, true),
    ON_ORDER_CANCEL_DENIED(true, true),
    ON_ORDER_CANCEL_REJECTED(true, true),
    ON_ORDER_UPDATED(true, true),
    ON_ORDER_FILLED(true, true),
    ON_ORDER_FILL_VOIDED(true, true),
    ON_POSITION_OPENED(true, true),
    ON_POSITION_CHANGED(true, true),
    ON_POSITION_CLOSED(true, true),
    ON_POSITION_EVENT(true, true);

    private final boolean takesArgument;
    private final boolean strategyOnly;
    private final String pythonName = name().toLowerCase(Locale.ROOT);

    PythonHook(boolean takesArgument, boolean strategyOnly) {
        this.takesArgument = takesArgument;
        this.strategyOnly = strategyOnly;
    }

    /** The method's name in Python, such as {@code on_quote}. */
    public String pythonName() {
        return pythonName;
    }

    /** Whether the hook receives data or an event, besides {@code self}. */
    public boolean takesArgument() {
        return takesArgument;
    }

    /** Whether only a strategy has the hook, and not an actor. */
    public boolean strategyOnly() {
        return strategyOnly;
    }
}
