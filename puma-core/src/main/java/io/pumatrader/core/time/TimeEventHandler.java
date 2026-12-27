// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/timer.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

/**
 * A time event paired with the callback that handles it, ordered by {@link TimeEvent#ORDER}.
 * Equality is the event's, as upstream (which compares handlers through their order).
 *
 * @param event the event
 * @param callback its callback
 */
public record TimeEventHandler(TimeEvent event, TimeEventCallback callback)
        implements Comparable<TimeEventHandler> {

    /** Runs the callback with the event. The message bus tap joins here in step 4. */
    public void run() {
        callback.call(event);
    }

    @Override
    public int compareTo(TimeEventHandler other) {
        return TimeEvent.ORDER.compare(event, other.event);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TimeEventHandler handler && event.equals(handler.event);
    }

    @Override
    public int hashCode() {
        return event.hashCode();
    }
}
