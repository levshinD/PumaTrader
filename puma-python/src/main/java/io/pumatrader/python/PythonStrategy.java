// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/trading/src/python/strategy.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.common.factories.OrderFactory;
import io.pumatrader.common.logging.ComponentLogger;
import io.pumatrader.model.data.QuoteTick;
import io.pumatrader.model.identifiers.TraderId;
import io.pumatrader.trading.Strategy;
import io.pumatrader.trading.StrategyConfig;
import java.util.EnumMap;
import java.util.Map;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * The Java side of a strategy written in Python ({@code PyStrategy}). To the engine it is a
 * {@link Strategy} like any other. Load one with {@link PythonHost#load}.
 *
 * <p>Each hook that the Python class overrides is called on the engine thread; the others never
 * enter Python. An error in Python becomes a {@link PythonExecutionException} with the traceback,
 * so it is handled as an exception from a Java strategy is. A Java {@link Error} thrown under
 * Python code comes out unchanged.
 */
public final class PythonStrategy extends Strategy {

    private final Map<PythonHook, PyCallable> hooks = new EnumMap<>(PythonHook.class);

    /** Called by the {@code pumatrader} package. The config must have a strategy ID. */
    public PythonStrategy(StrategyConfig config) {
        super(config);
        if (config.strategyId() == null) {
            throw new IllegalArgumentException("A Python strategy's config needs a strategy ID");
        }
    }

    /** Called by the {@code pumatrader} package: the Python method that {@code hook} runs. */
    public void bind(PythonHook hook, PyCallable method) {
        hooks.put(hook, method);
    }

    /** The order factory, for the Python side. @throws IllegalStateException if not registered */
    public OrderFactory factory() {
        return orderFactory();
    }

    /** The logger, for the Python side. @throws IllegalStateException if not registered */
    public ComponentLogger logger() {
        return log();
    }

    /** The trader ID, for the Python side: null before the strategy is registered. */
    public @Nullable TraderId trader() {
        return isRegistered() ? traderId() : null;
    }

    /** Runs a hook without an argument. Returns false if the Python class does not override it. */
    private boolean run(PythonHook hook) {
        PyCallable method = hooks.get(hook);
        if (method == null) {
            return false;
        }
        PythonFailure.check(method.call(), describe(hook));
        return true;
    }

    private void run(PythonHook hook, Object argument) {
        PyCallable method = hooks.get(hook);
        if (method != null) {
            PythonFailure.check(method.call(argument), describe(hook));
        }
    }

    private String describe(PythonHook hook) {
        return strategyId() + "." + hook.pythonName();
    }

    @Override
    protected void onStart() {
        if (!run(PythonHook.ON_START)) {
            super.onStart();
        }
    }

    @Override
    protected void onStop() {
        if (!run(PythonHook.ON_STOP)) {
            super.onStop();
        }
    }

    @Override
    protected void onResume() {
        if (!run(PythonHook.ON_RESUME)) {
            super.onResume();
        }
    }

    @Override
    protected void onReset() {
        if (!run(PythonHook.ON_RESET)) {
            super.onReset();
        }
    }

    @Override
    protected void onDispose() {
        run(PythonHook.ON_DISPOSE);
    }

    @Override
    protected void onDegrade() {
        run(PythonHook.ON_DEGRADE);
    }

    @Override
    protected void onFault() {
        run(PythonHook.ON_FAULT);
    }

    @Override
    protected void onQuote(QuoteTick quote) {
        run(PythonHook.ON_QUOTE, quote);
    }
}
