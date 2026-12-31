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
 * A method of a Python strategy that the engine calls. Its Python name is {@link #pythonName()}.
 * The {@code pumatrader} package refuses a strategy that overrides an upstream hook missing here.
 */
public enum PythonHook {
    ON_START(false),
    ON_STOP(false),
    ON_RESUME(false),
    ON_RESET(false),
    ON_DISPOSE(false),
    ON_DEGRADE(false),
    ON_FAULT(false),
    ON_QUOTE(true);

    private final boolean takesArgument;
    private final String pythonName = name().toLowerCase(Locale.ROOT);

    PythonHook(boolean takesArgument) {
        this.takesArgument = takesArgument;
    }

    /** The method's name in Python, such as {@code on_quote}. */
    public String pythonName() {
        return pythonName;
    }

    /** Whether the hook receives data or an event, besides {@code self}. */
    public boolean takesArgument() {
        return takesArgument;
    }
}
