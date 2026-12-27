// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_endpoints.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The endpoints of one channel ({@code EndpointMap}), in registration order.
 *
 * @param <T> the channel's message type
 */
final class EndpointMap<T> {

    private final LinkedHashMap<Endpoint, Handler<? super T>> handlers = new LinkedHashMap<>();

    /** Registers the handler, replacing any handler already at the endpoint. */
    void register(Endpoint endpoint, Handler<? super T> handler) {
        handlers.put(endpoint, handler);
    }

    void deregister(Endpoint endpoint) {
        handlers.remove(endpoint);
    }

    @Nullable Handler<? super T> get(Endpoint endpoint) {
        return handlers.get(endpoint);
    }

    /** Sends to the endpoint's handler; with none, the message is dropped. */
    void send(Endpoint endpoint, T message) {
        trySend(endpoint, message);
    }

    /** Sends to the endpoint's handler, and returns whether there was one. */
    boolean trySend(Endpoint endpoint, T message) {
        Handler<? super T> handler = handlers.get(endpoint);
        if (handler == null) {
            return false;
        }
        handler.handle(message);
        return true;
    }

    int size() {
        return handlers.size();
    }

    boolean isRegistered(Endpoint endpoint) {
        return handlers.containsKey(endpoint);
    }

    /** The endpoint names, in registration order. */
    List<String> endpoints() {
        List<String> names = new ArrayList<>();
        handlers.keySet().forEach(endpoint -> names.add(endpoint.value()));
        return names;
    }

    boolean isEmpty() {
        return handlers.isEmpty();
    }

    void clear() {
        handlers.clear();
    }
}
