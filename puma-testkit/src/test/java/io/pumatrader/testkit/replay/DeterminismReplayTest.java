// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The phase 2 check: the same input gives a byte-identical event log. */
class DeterminismReplayTest {

    private static final long SEED = 42;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hundredRunsGiveTheSameLog(boolean queued) {
        byte[] first = Replays.run(SEED, queued).bytes();
        for (int run = 2; run <= 100; run++) {
            assertSameLog(Replays.run(SEED, queued).bytes(), first, "run " + run);
        }
    }

    /**
     * One JVM keeps its enum hash codes and the order of its immutable sets for as long as it
     * lives, so it cannot show that the log depends on them. Each JVM here makes identity hashes
     * in a different way: random, all equal, and counting up.
     */
    @ParameterizedTest
    @CsvSource({"0, false", "2, false", "3, false", "0, true", "2, true", "3, true"})
    void anotherJvmGivesTheSameLog(int hashMode, boolean queued, @TempDir Path dir)
            throws Exception {
        Path file = dir.resolve("events.log");
        Path output = dir.resolve("output.txt");
        Process jvm = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=" + hashMode,
                "-cp", System.getProperty("java.class.path"),
                Replays.class.getName(), Long.toString(SEED), Boolean.toString(queued),
                file.toString())
                .redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertThat(jvm.waitFor(2, TimeUnit.MINUTES)).as("finished in time").isTrue();
        } finally {
            jvm.destroyForcibly();
        }
        assertThat(jvm.exitValue()).as(Files.readString(output)).isZero();
        assertSameLog(Files.readAllBytes(file), Replays.run(SEED, queued).bytes(),
                "hash mode " + hashMode);
    }

    @Test
    void anotherSeedGivesAnotherLog() {
        assertThat(Replays.run(SEED + 1, true).bytes())
                .isNotEqualTo(Replays.run(SEED, true).bytes());
    }

    /** Keeps the session from shrinking until the other tests prove nothing. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sessionCoversTheKernel(boolean queued) {
        String log = new String(Replays.run(SEED, queued).bytes(), StandardCharsets.UTF_8);
        assertThat(log).contains(List.of(
                "CryptoPerpetual(", "QuoteTick(", "TimeEvent(", "SubscribeQuotes(", "LogLine(",
                " SubmitOrder(", " SubmitOrderList(", " ModifyOrder(", " CancelOrder(",
                " BatchCancelOrders(", " CancelAllOrders(",
                " OrderInitialized(", " OrderSubmitted(", " OrderRejected(", " OrderAccepted(",
                " OrderPendingUpdate(", " OrderUpdated(", " OrderModifyRejected(",
                " OrderPendingCancel(", " OrderCanceled(", " OrderTriggered(", " OrderFilled(",
                " PositionOpened(", " PositionChanged(", " PositionClosed(",
                "GTD-EXPIRY:", "MARKET_EXIT_CHECK:"));
        assertThat(log).doesNotContain("level=ERROR");
    }

    /** Reports the first line that differs, where a byte comparison would print both logs. */
    private static void assertSameLog(byte[] actual, byte[] expected, String run) {
        if (Arrays.equals(actual, expected)) {
            return;
        }
        List<String> a = new String(actual, StandardCharsets.UTF_8).lines().toList();
        List<String> e = new String(expected, StandardCharsets.UTF_8).lines().toList();
        for (int i = 0; i < Math.min(a.size(), e.size()); i++) {
            assertThat(a.get(i)).as("%s, line %d", run, i).isEqualTo(e.get(i));
        }
        assertThat(a).as("%s, number of lines", run).hasSameSizeAs(e);
    }
}
