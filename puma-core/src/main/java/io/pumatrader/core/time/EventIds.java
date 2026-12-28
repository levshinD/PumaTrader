// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import java.util.SplittableRandom;

/**
 * The source of a clock's event IDs: UUIDs drawn from a seeded generator, so the same seed and the
 * same calls give the same IDs. Upstream draws them at random ({@code UUID4::new}). Live timers
 * draw from their scheduler thread, so drawing is synchronized.
 */
public final class EventIds implements UuidSource {

    private final SplittableRandom random;

    /** A source seeded with {@code seed}. */
    public EventIds(long seed) {
        this.random = new SplittableRandom(seed);
    }

    /** The next event ID. */
    @Override
    public synchronized UUID4 next() {
        return UUID4.random(random);
    }
}
