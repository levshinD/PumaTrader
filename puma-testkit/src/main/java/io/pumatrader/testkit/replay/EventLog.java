// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.logging.LogSink;
import io.pumatrader.common.msgbus.BusTap;
import io.pumatrader.common.msgbus.Endpoint;
import io.pumatrader.common.msgbus.Topic;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.time.Clock;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Everything that crosses the bus, and every log line, as numbered lines of text in the order they
 * happened. Two runs are the same if their {@link #bytes()} are.
 *
 * <p>A line is {@code number time kind destination message}, with the message in
 * {@link CanonicalText}.
 */
public final class EventLog implements BusTap, LogSink {

    private final Clock clock;
    private final List<String> lines = new ArrayList<>();

    /** An empty log that takes its times from {@code clock}. */
    public EventLog(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void onPublish(Topic topic, Object message) {
        add("PUBLISH", topic.toString(), message);
    }

    @Override
    public void onSend(Endpoint endpoint, Object message) {
        add("SEND", endpoint.toString(), message);
    }

    @Override
    public void onResponse(UUID4 correlationId, Object message) {
        add("RESPONSE", correlationId.toString(), message);
    }

    @Override
    public void write(LogLine line) {
        add("LOG", line.component(), line);
    }

    private void add(String kind, String destination, @Nullable Object message) {
        lines.add(lines.size() + " " + clock.timestampNs() + " " + kind + " " + destination + " "
                + CanonicalText.of(message));
    }

    /** The lines so far; unmodifiable. */
    public List<String> lines() {
        return Collections.unmodifiableList(lines);
    }

    /** The log as UTF-8, each line ended by a newline. */
    public byte[] bytes() {
        var text = new StringBuilder();
        lines.forEach(line -> text.append(line).append('\n'));
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
