// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.logging;

/**
 * Where log lines go. Called on the engine thread; an implementation that does I/O should hand
 * the line to its own writer, as an SLF4J binding's asynchronous appender does.
 */
@FunctionalInterface
public interface LogSink {

    /** Writes {@code line}. */
    void write(LogLine line);
}
