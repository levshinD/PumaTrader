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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.identifiers.TraderId;
import org.junit.jupiter.api.Test;

class LoggingTest {

    private static final TraderId TRADER = new TraderId("TRADER-001");

    /** Upstream's {@code test_log_line_display}. */
    @Test
    void logLineDisplay() {
        LogLine line = new LogLine(0, LogLevel.ERROR, TRADER, "Component", "Error occurred");

        assertThat(line).hasToString("[ERROR] Component: Error occurred");
    }

    /**
     * Upstream's {@code test_log_line_wrapper_plain_string}, which checks the parts; the whole
     * line is checked here, in {@code get_string}'s format.
     */
    @Test
    void logLinePlainString() {
        LogLine line = new LogLine(1_650_000_000_000_000_000L, LogLevel.INFO, TRADER,
                "TestComponent", "Test message");

        assertThat(line.plainText()).isEqualTo(
                "2022-04-15T05:20:00.000000000Z [INFO] TRADER-001.TestComponent: Test message\n");
        assertThat(line.plainText()).doesNotContain("\u001b[");
    }

    @Test
    void levelsPrintAsUpstreamDoes() {
        assertThat(LogLevel.values()).extracting(Enum::name)
                .containsExactly("TRACE", "DEBUG", "INFO", "WARN", "ERROR");
    }

    @Test
    void logLineRejectsANegativeTimestamp() {
        assertThatThrownBy(() -> new LogLine(-1, LogLevel.INFO, TRADER, "C", "m"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void componentLoggerStampsEachLineWithTheClock() {
        TestClock clock = new TestClock(1);
        RecordingLogSink sink = new RecordingLogSink();
        ComponentLogger log = new ComponentLogger(TRADER, "RiskEngine", clock, sink);

        clock.setTime(1_000);
        log.info("first");
        clock.setTime(2_000);
        log.trace("t");
        log.debug("d");
        log.warn("w");
        log.error("e");

        assertThat(sink.lines()).containsExactly(
                new LogLine(1_000, LogLevel.INFO, TRADER, "RiskEngine", "first"),
                new LogLine(2_000, LogLevel.TRACE, TRADER, "RiskEngine", "t"),
                new LogLine(2_000, LogLevel.DEBUG, TRADER, "RiskEngine", "d"),
                new LogLine(2_000, LogLevel.WARN, TRADER, "RiskEngine", "w"),
                new LogLine(2_000, LogLevel.ERROR, TRADER, "RiskEngine", "e"));
    }

    /** Without an SLF4J binding on the test class path, the lines are discarded quietly. */
    @Test
    void slf4jSinkWritesWithoutABinding() {
        ComponentLogger log = new ComponentLogger(TRADER, "Slf4j", new TestClock(1),
                Slf4jLogSink.INSTANCE);

        assertThatCode(() -> {
            for (LogLevel level : LogLevel.values()) {
                log.log(level, "message {} with a brace");
            }
        }).doesNotThrowAnyException();
    }
}
