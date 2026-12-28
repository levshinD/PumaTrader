// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.util.SplittableRandom;

/**
 * A source of UUIDs for the IDs a component mints: commands, requests and events. Upstream draws
 * each one at random ({@code UUID4::new}); here one seeded source, owned by the kernel, drives
 * them, so the same seed and the same calls give the same IDs.
 */
public interface UuidSource {

    /** The next UUID. */
    UUID4 next();

    /** A source drawing from a generator seeded with {@code seed}. Drawing is synchronized. */
    static UuidSource seeded(long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        return () -> {
            synchronized (random) {
                return UUID4.random(random);
            }
        };
    }
}
