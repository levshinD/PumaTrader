// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/clock/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A clock's callbacks: a default handler, and callbacks by timer name ({@code CallbackRegistry}).
 *
 * <p>Each registered callback is wrapped in a revocation scope, one for the default handler and
 * one for the named callbacks. Revoking a scope ({@link #cancelDefaultHandler}, {@link #clear})
 * makes every callback wrapped in it do nothing, including handlers already matched to events
 * and queued but not yet run. Callbacks registered afterwards get a new scope. Replacing a
 * callback keeps the scope, so a handler queued with the old callback still runs.
 *
 * <p>The registry is used only on the engine thread, so a scope is a plain flag. Named callbacks
 * are looked up by name and never iterated, so a {@code HashMap} cannot leak its order.
 */
final class CallbackRegistry {

    /** A revocation scope. */
    private static final class Scope {
        private boolean revoked;
    }

    private @Nullable TimeEventCallback defaultCallback;
    private @Nullable Scope defaultScope;
    private final Map<String, TimeEventCallback> callbacks = new HashMap<>();
    private @Nullable Scope namedScope;

    private static TimeEventCallback scoped(TimeEventCallback callback, Scope scope) {
        return event -> {
            if (!scope.revoked) {
                callback.call(event);
            }
        };
    }

    void registerDefaultHandler(TimeEventCallback callback) {
        if (defaultScope == null) {
            defaultScope = new Scope();
        }
        defaultCallback = scoped(callback, defaultScope);
    }

    void cancelDefaultHandler() {
        if (defaultScope != null) {
            defaultScope.revoked = true;
            defaultScope = null;
        }
        defaultCallback = null;
    }

    void registerCallback(String name, TimeEventCallback callback) {
        if (namedScope == null) {
            namedScope = new Scope();
        }
        callbacks.put(name, scoped(callback, namedScope));
    }

    boolean hasAnyCallback(String name) {
        return callbacks.containsKey(name) || defaultCallback != null;
    }

    /** The named callback, or else the default handler. */
    @Nullable TimeEventCallback callback(String name) {
        TimeEventCallback callback = callbacks.get(name);
        return callback != null ? callback : defaultCallback;
    }

    /**
     * Pairs the event with its callback.
     *
     * @throws IllegalStateException if there is neither a named callback nor a default handler
     */
    TimeEventHandler handler(TimeEvent event) {
        TimeEventCallback callback = callback(event.name());
        if (callback == null) {
            throw new IllegalStateException(
                    "Event '" + event.name() + "' should have associated handler");
        }
        return new TimeEventHandler(event, callback);
    }

    /** Revokes and removes the named callbacks; the default handler stays. */
    void clear() {
        if (namedScope != null) {
            namedScope.revoked = true;
            namedScope = null;
        }
        callbacks.clear();
    }
}
