// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/live/clock.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

/**
 * Takes live timer events to the engine thread ({@code TimeEventSender}), which runs each
 * handler. Phase 5 publishes them into the inbound Disruptor. A sender is called from the
 * scheduler's threads, so it must be thread-safe.
 */
@FunctionalInterface
public interface TimeEventSender {

    /** Hands the event and its callback to the engine thread. */
    void send(TimeEventHandler handler);
}
