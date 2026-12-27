// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import io.pumatrader.core.UUID4;

/**
 * Observes the bus traffic ({@code BusTap}), for the event journal and the determinism log. The
 * bus calls the tap before each publish, send and response reaches a handler, so nothing reacts
 * to a message before the tap has it. The tap runs on the engine thread, must be cheap, and must
 * not publish or send.
 */
public interface BusTap {

    /** Before a publish reaches the subscribers of {@code topic}. */
    void onPublish(Topic topic, Object message);

    /** Before a send reaches the handler at {@code endpoint}, registered or not. */
    void onSend(Endpoint endpoint, Object message);

    /** Before a response reaches the handler for {@code correlationId}. */
    default void onResponse(UUID4 correlationId, Object message) { }
}
