// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.logging;

import java.util.ArrayList;
import java.util.List;

/** A sink that keeps every line, for the tests. */
public final class RecordingLogSink implements LogSink {

    private final List<LogLine> lines = new ArrayList<>();

    @Override
    public void write(LogLine line) {
        lines.add(line);
    }

    /** The lines written so far, oldest first. */
    public List<LogLine> lines() {
        return List.copyOf(lines);
    }

    /** The lines at {@code level}. */
    public List<LogLine> at(LogLevel level) {
        return lines.stream().filter(line -> line.level() == level).toList();
    }

    /** Forgets the lines written so far. */
    public void clear() {
        lines.clear();
    }
}
