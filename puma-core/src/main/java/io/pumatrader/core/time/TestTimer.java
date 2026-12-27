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
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A timer on simulated time ({@code VirtualTimer}): it emits an event every interval from its
 * start, or at the start first when {@code fireImmediately}, up to an inclusive stop time.
 * It expires after the stop time, when cancelled, or when the next event would be past the
 * timestamp range.
 */
public final class TestTimer {

    private final String name;
    private final long intervalNs;
    private final long startTimeNs;
    private final boolean hasStop;
    private final long stopTimeNs;
    private final boolean fireImmediately;
    private final EventIds ids;
    private long nextTimeNs;
    private boolean expired;

    /**
     * A timer.
     *
     * @param intervalNs the interval, at least 1 (upstream's {@code NonZeroU64})
     * @param stopTimeNs the inclusive stop time, or {@code null} for none
     * @throws IllegalArgumentException if the name is invalid, the interval is not positive, or
     *     the first event is past the timestamp range
     */
    public TestTimer(String name, long intervalNs, long startTimeNs, @Nullable Long stopTimeNs,
            boolean fireImmediately, EventIds ids) {
        Check.validStringUtf8(name, "name");
        Check.positive(intervalNs, "interval_ns");
        this.name = name;
        this.intervalNs = intervalNs;
        this.startTimeNs = startTimeNs;
        this.hasStop = stopTimeNs != null;
        this.stopTimeNs = stopTimeNs == null ? 0 : stopTimeNs;
        this.fireImmediately = fireImmediately;
        this.ids = ids;
        this.nextTimeNs = fireImmediately ? startTimeNs
                : Timers.nextTimeAfter(startTimeNs, startTimeNs, intervalNs);
        Check.predicateFalse(nextTimeNs == Timers.NONE,
                "first timer event should be within the UnixNanos range");
    }

    public String name() {
        return name;
    }

    public long intervalNs() {
        return intervalNs;
    }

    public long startTimeNs() {
        return startTimeNs;
    }

    public @Nullable Long stopTimeNs() {
        return hasStop ? stopTimeNs : null;
    }

    public boolean fireImmediately() {
        return fireImmediately;
    }

    /** The time of the next event; after the last event, the time of that event. */
    public long nextTimeNs() {
        return nextTimeNs;
    }

    public boolean isExpired() {
        return expired;
    }

    /** Expires the timer: it emits nothing more. */
    public void cancel() {
        expired = true;
    }

    /** The events due up to and including {@code toTimeNs}, in time order. */
    public List<TimeEvent> advance(long toTimeNs) {
        List<TimeEvent> events = new ArrayList<>();
        while (nextTimeNs <= toTimeNs) {
            TimeEvent event = next();
            if (event == null) {
                break;
            }
            events.add(event);
        }
        return events;
    }

    /** The next event, whatever the time, or {@code null} if the timer has expired. */
    @Nullable TimeEvent next() {
        if (expired) {
            return null;
        }
        if (hasStop && nextTimeNs > stopTimeNs) {
            expired = true;
            return null;
        }
        long eventTimeNs = nextTimeNs;
        TimeEvent event = new TimeEvent(name, ids.next(), eventTimeNs, eventTimeNs);
        long followingNs = Timers.nextTimeAfter(startTimeNs, eventTimeNs, intervalNs);
        if (followingNs == Timers.NONE) {
            expired = true;
        } else {
            nextTimeNs = followingNs;
        }
        if (hasStop && stopTimeNs == eventTimeNs) {
            expired = true;
        }
        return event;
    }
}
