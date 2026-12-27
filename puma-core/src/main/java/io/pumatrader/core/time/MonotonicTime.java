// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/time.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Strictly increasing time from a wall-clock source ({@code AtomicTime} in real-time mode): each
 * read returns {@code max(now, last + 1)}, so time never repeats or steps back, from any thread,
 * even when the system clock does.
 */
public final class MonotonicTime {

    private final WallTime wallTime;
    private final AtomicLong last = new AtomicLong();

    public MonotonicTime(WallTime wallTime) {
        this.wallTime = wallTime;
    }

    /**
     * The current time, later than every earlier read.
     *
     * @throws IllegalStateException if time reaches {@code Long.MAX_VALUE}
     */
    public long nowNs() {
        long now = wallTime.nowNs();
        while (true) {
            long previous = last.get();
            if (previous == Long.MAX_VALUE) {
                throw new IllegalStateException("AtomicTime overflow: reached i64::MAX");
            }
            long next = Math.max(now, previous + 1);
            if (last.compareAndSet(previous, next)) {
                return next;
            }
        }
    }
}
