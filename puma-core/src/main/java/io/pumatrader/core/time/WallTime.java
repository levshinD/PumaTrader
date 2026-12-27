// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

/**
 * A source of wall-clock time, in UNIX nanoseconds. {@link LiveClock#systemWallTime()} reads
 * the system clock; tests inject their own.
 */
@FunctionalInterface
public interface WallTime {

    /** The current wall-clock time, UNIX nanoseconds. */
    long nowNs();
}
