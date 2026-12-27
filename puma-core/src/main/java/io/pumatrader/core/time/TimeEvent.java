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

import io.pumatrader.core.Check;
import io.pumatrader.core.UUID4;
import java.util.Comparator;

/**
 * An event from a named time alert or timer.
 *
 * @param name the alert or timer name
 * @param eventId the event ID
 * @param tsEvent UNIX timestamp (nanoseconds) the event was scheduled for
 * @param tsInit UNIX timestamp (nanoseconds) the event was created; equal to {@code tsEvent} in
 *     a backtest, the fire time on a live clock
 */
public record TimeEvent(String name, UUID4 eventId, long tsEvent, long tsInit) {

    /**
     * Upstream's {@code cmp_time_events}: event time, then name, then init time, then event ID
     * string. {@link TimeEventHandler} orders by it.
     */
    public static final Comparator<TimeEvent> ORDER = Comparator
            .comparingLong(TimeEvent::tsEvent)
            .thenComparing(TimeEvent::name)
            .thenComparingLong(TimeEvent::tsInit)
            .thenComparing(e -> e.eventId().toString());

    /** Checks the name, as upstream's {@code check_valid_string_utf8}. */
    public TimeEvent {
        Check.validStringUtf8(name, "name");
    }

    /** Upstream's {@code Display}. */
    @Override
    public String toString() {
        return "TimeEvent(name=" + name + ", event_id=" + eventId + ", ts_event=" + tsEvent
                + ", ts_init=" + tsInit + ")";
    }
}
