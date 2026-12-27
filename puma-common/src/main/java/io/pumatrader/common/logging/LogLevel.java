// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.logging;

/**
 * A log level, named as upstream prints the Rust {@code log} crate's {@code Level} in a line
 * ({@code [WARN]}), most verbose first.
 */
public enum LogLevel {
    /** Finest detail. */
    TRACE,
    /** Debugging detail. */
    DEBUG,
    /** Normal operation. */
    INFO,
    /** Something unexpected that the component handled. */
    WARN,
    /** A failure. */
    ERROR
}
