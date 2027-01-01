// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.TimeEventCallback;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * The Python functions that one component calls: the hooks that its class overrides, and the
 * callbacks that it gives to timers and requests. Every function returns null, a result, or a
 * {@link PythonFailure}, and never raises.
 */
final class PythonCallbacks {

    private final Object owner;
    private final Map<PythonHook, PyCallable> hooks = new EnumMap<>(PythonHook.class);

    /** @param owner the component, whose text starts the message of each error */
    PythonCallbacks(Object owner) {
        this.owner = owner;
    }

    void bind(PythonHook hook, PyCallable method) {
        hooks.put(hook, method);
    }

    /** Runs a hook without an argument. Returns false if the Python class does not override it. */
    boolean run(PythonHook hook) {
        PyCallable method = hooks.get(hook);
        if (method == null) {
            return false;
        }
        PythonFailure.check(method.call(), describe(hook));
        return true;
    }

    /** Runs a hook with its argument, if the Python class overrides it. */
    void run(PythonHook hook, Object argument) {
        PyCallable method = hooks.get(hook);
        if (method != null) {
            PythonFailure.check(method.call(argument), describe(hook));
        }
    }

    /** Runs {@code on_save}, or {@code otherwise} if the Python class does not override it. */
    SequencedMap<String, byte[]> save(Supplier<SequencedMap<String, byte[]>> otherwise) {
        PyCallable method = hooks.get(PythonHook.ON_SAVE);
        if (method == null) {
            return otherwise.get();
        }
        Object saved = method.call();
        PythonFailure.check(saved, describe(PythonHook.ON_SAVE));
        var state = new LinkedHashMap<String, byte[]>();
        ((Map<?, ?>) saved).forEach((key, value) -> state.put((String) key, (byte[]) value));
        return state;
    }

    private String describe(PythonHook hook) {
        return owner + "." + hook.pythonName();
    }

    /**
     * A timer's own callback. As upstream, it runs in any state of the component, and a Python
     * error in it is only logged.
     *
     * @param log logs an error
     */
    TimeEventCallback timer(PyCallable function, Consumer<String> log) {
        return event -> {
            try {
                PythonFailure.check(function.call(event), owner + " timer " + event.name());
            } catch (PythonExecutionException e) {
                log.accept(e.getMessage());
            }
        };
    }

    /** What a request runs when it completes, or null for no function. */
    @Nullable Consumer<UUID4> completion(@Nullable PyCallable function) {
        if (function == null) {
            return null;
        }
        return id -> PythonFailure.check(function.call(id.toString()), owner + " request " + id);
    }
}
