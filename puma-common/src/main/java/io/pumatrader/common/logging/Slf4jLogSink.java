// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.logging;

import io.pumatrader.core.UnixNanos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

/**
 * Writes log lines through the SLF4J API, to a logger named {@code {traderId}.{component}}, with
 * the component's clock time as the key-value {@code ts} (ISO 8601), so backtest lines carry
 * simulated time. The core modules take only {@code slf4j-api}; the application chooses the
 * binding, and without one SLF4J discards the lines.
 */
public final class Slf4jLogSink implements LogSink {

    /** The sink. It holds no state; SLF4J caches the loggers. */
    public static final Slf4jLogSink INSTANCE = new Slf4jLogSink();

    private Slf4jLogSink() {}

    @Override
    public void write(LogLine line) {
        Logger logger = LoggerFactory.getLogger(line.traderId() + "." + line.component());
        Level level = switch (line.level()) {
            case TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;
            case INFO -> Level.INFO;
            case WARN -> Level.WARN;
            case ERROR -> Level.ERROR;
        };
        if (logger.isEnabledForLevel(level)) {
            logger.atLevel(level)
                    .addKeyValue("ts", UnixNanos.toIso8601(line.timestampNs()))
                    .log(line.message());
        }
    }
}
