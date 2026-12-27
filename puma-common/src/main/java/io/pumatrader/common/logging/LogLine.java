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

import io.pumatrader.core.UnixNanos;
import io.pumatrader.model.identifiers.TraderId;
import java.util.Objects;

/**
 * One log event ({@code LogLine}, with the trader ID that upstream's {@code LogLineWrapper}
 * adds). Upstream's colour and structured fields are left out: no Java caller sets them yet.
 *
 * @param timestampNs the component's clock time, in UNIX nanoseconds
 * @param level the level
 * @param traderId the trader the component belongs to
 * @param component the component's name
 * @param message the message
 */
public record LogLine(long timestampNs, LogLevel level, TraderId traderId, String component,
        String message) {

    /** Validates the fields. */
    public LogLine {
        if (timestampNs < 0) {
            throw new IllegalArgumentException("timestampNs must be non-negative, was "
                    + timestampNs);
        }
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(traderId, "traderId");
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(message, "message");
    }

    /**
     * Upstream's plain text line ({@code LogLineWrapper::get_string}), ending in a newline:
     * {@code 2022-04-15T05:20:00.000000000Z [INFO] TRADER-001.TestComponent: Test message}.
     */
    public String plainText() {
        return UnixNanos.toIso8601(timestampNs) + " [" + level + "] " + traderId + '.' + component
                + ": " + message + '\n';
    }

    /** As upstream's {@code Display}: {@code [ERROR] Component: Error occurred}. */
    @Override
    public String toString() {
        return "[" + level + "] " + component + ": " + message;
    }
}
