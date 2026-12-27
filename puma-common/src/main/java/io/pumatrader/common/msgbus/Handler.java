// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_handler.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.function.Consumer;

/**
 * A message handler with an ID. Two handlers are the same subscriber when their IDs are equal,
 * and the ID breaks ties in delivery order, so every handler has an explicit ID (upstream
 * generates one for an anonymous closure from its address and a random UUID, which this port
 * does not do: see {@code docs/specs/msgbus.md}).
 *
 * @param <T> the message type
 */
public interface Handler<T> {

    /** The handler's ID. */
    String id();

    /** Handles one message. */
    void handle(T message);

    /** A handler that calls {@code callback}. It is equal to any handler with the same ID. */
    static <T> Handler<T> of(String id, Consumer<? super T> callback) {
        return new CallbackHandler<>(id, callback);
    }

    /** The handler made by {@link Handler#of}. */
    final class CallbackHandler<T> implements Handler<T> {

        private final String id;
        private final Consumer<? super T> callback;

        CallbackHandler(String id, Consumer<? super T> callback) {
            this.id = id;
            this.callback = callback;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public void handle(T message) {
            callback.accept(message);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Handler<?> handler && handler.id().equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return "Handler(id=" + id + ")";
        }
    }
}
