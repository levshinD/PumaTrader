// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/logging/logger.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.logging;

import io.pumatrader.core.time.Clock;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;

/**
 * A component's logger: each line carries the component's clock time, so a backtest's lines are
 * stamped with simulated time and are the same on every run. Upstream logs through the Rust
 * {@code log} macros with the component as the target; level filtering is left to the sink.
 */
public final class ComponentLogger {

    private final TraderId traderId;
    private final String component;
    private final Clock clock;
    private final LogSink sink;

    /** A logger for {@code component} of {@code traderId}, writing to {@code sink}. */
    public ComponentLogger(TraderId traderId, String component, Clock clock, LogSink sink) {
        this.traderId = Objects.requireNonNull(traderId, "traderId");
        this.component = Objects.requireNonNull(component, "component");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    /** Logs {@code message} at {@code level}. */
    public void log(LogLevel level, String message) {
        sink.write(new LogLine(clock.timestampNs(), level, traderId, component, message));
    }

    /** Logs at trace level. */
    public void trace(String message) {
        log(LogLevel.TRACE, message);
    }

    /** Logs at debug level. */
    public void debug(String message) {
        log(LogLevel.DEBUG, message);
    }

    /** Logs at info level. */
    public void info(String message) {
        log(LogLevel.INFO, message);
    }

    /** Logs at warn level. */
    public void warn(String message) {
        log(LogLevel.WARN, message);
    }

    /** Logs at error level. */
    public void error(String message) {
        log(LogLevel.ERROR, message);
    }
}
