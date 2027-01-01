// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.cache.CacheView;
import io.pumatrader.common.component.Component;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.core.time.Clock;
import io.pumatrader.core.time.TimeEventCallback;
import io.pumatrader.model.identifiers.TraderId;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * What the {@code pumatrader} package uses of a strategy or actor written in Python, besides its
 * ordinary commands. Public only for Jep. The accessors throw {@link IllegalStateException} before
 * the component is registered.
 */
public sealed interface PythonComponent extends Component permits PythonActor, PythonStrategy {

    /** Sets the Python function that {@code hook} runs. */
    void bind(PythonHook hook, PyCallable method);

    /** Whether the component is registered. */
    boolean isRegistered();

    /** The trader ID, or null before the component is registered. */
    @Nullable TraderId trader();

    /** The component's logger. */
    ComponentLogger logger();

    /** The component's clock. */
    Clock engineClock();

    /** The cache, read-only. */
    CacheView engineCache();

    /** A timer callback that runs a Python function and logs its error. */
    TimeEventCallback timerCallback(PyCallable function);

    /** Sets the Python function that the next request runs when it completes, or null for none. */
    void completeNextWith(@Nullable PyCallable function);
}
