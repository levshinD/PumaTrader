// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static io.pumatrader.python.EngineFixture.strategyFile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.logging.LogLevel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Opening, closing and loading: one interpreter, on one thread, that starts clean each time. */
class PythonHostTest {

    private static final PythonRuntime RUNTIME = PythonRuntime.fromSystemProperty();

    private static PythonStrategySpec quiet() {
        return PythonStrategySpec.of(strategyFile("cases.py"), "Quiet");
    }

    @Test
    void opensAgainAfterEveryClose() {
        for (int i = 0; i < 20; i++) {
            try (PythonHost host = PythonHost.open(RUNTIME)) {
                assertThat(host.load(quiet()).strategyId()).hasToString("Quiet-000");
            }
        }
    }

    @Test
    void opensOnAnotherThread() throws InterruptedException {
        AtomicReference<Object> result = new AtomicReference<>();
        Thread engine = new Thread(() -> {
            try (PythonHost host = PythonHost.open(RUNTIME)) {
                result.set(host.load(quiet()).strategyId().toString());
            } catch (RuntimeException e) {
                result.set(e);
            }
        });
        engine.start();
        engine.join();

        assertThat(result).hasValue("Quiet-000");
    }

    @Test
    void refusesASecondHost() {
        try (PythonHost _ = PythonHost.open(RUNTIME)) {
            assertThatIllegalStateException().isThrownBy(() -> PythonHost.open(RUNTIME))
                    .withMessage("A Python host is already open in this process");
        }
    }

    @Test
    void refusesAnotherRuntimeInTheSameProcess() {
        PythonHost.open(RUNTIME).close();
        var other = new PythonRuntime(RUNTIME.home(), Path.of("/elsewhere"), RUNTIME.jepLibrary());

        assertThatIllegalStateException().isThrownBy(() -> PythonHost.open(other))
                .withMessageContaining("cannot switch");
        PythonHost.open(RUNTIME).close();
    }

    @Test
    void refusesEveryOtherThread() throws InterruptedException {
        List<Throwable> errors = new ArrayList<>();
        try (PythonHost host = PythonHost.open(RUNTIME)) {
            Thread other = new Thread(() -> {
                for (Runnable use : List.<Runnable>of(() -> host.load(quiet()), host::close)) {
                    try {
                        use.run();
                    } catch (RuntimeException e) {
                        errors.add(e);
                    }
                }
            }, "other");
            other.start();
            other.join();
            assertThat(host.load(quiet())).isNotNull();
        }

        assertThat(errors).hasSize(2).allSatisfy(error -> assertThat(error)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("The Python host belongs to thread ")
                .hasMessageEndingWith(", not other"));
    }

    @Test
    void closingTwiceDoesNothing() {
        PythonHost host = PythonHost.open(RUNTIME);
        host.close();
        host.close();
    }

    @Test
    void startsEachHostWithFreshModulesAndTheSameSetOrder() {
        List<List<String>> logs = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            try (PythonHost host = PythonHost.open(RUNTIME)) {
                EngineFixture engine = new EngineFixture();
                engine.register(host.load(
                        PythonStrategySpec.of(strategyFile("cases.py"), "Counter"))).start();
                logs.add(engine.logged(LogLevel.INFO));
            }
        }

        assertThat(logs.getFirst()).last().asString().startsWith("helper 1 order ");
        assertThat(logs.getLast()).isEqualTo(logs.getFirst());
    }

    /** With a random hash seed, this order would differ between processes. */
    @Test
    void ordersSetsWithTheFixedHashSeed() {
        try (PythonHost host = PythonHost.open(RUNTIME)) {
            assertThat(host.python().getValue("__import__('sys').flags.hash_randomization"))
                    .hasToString("0");
        }
    }

    @Test
    void loadsAFileAsItIsNow(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("changing.py");
        try (PythonHost host = PythonHost.open(RUNTIME)) {
            for (String name : List.of("First", "Other")) {
                Files.writeString(file, "from pumatrader.trading import Strategy\nclass " + name
                        + "(Strategy):\n    pass\n");
                assertThat(host.load(PythonStrategySpec.of(file, name)).strategyId())
                        .hasToString(name + "-000");
            }
        }
    }

    private static void assertLoadFails(Path file, String strategy, String config,
            String message) {
        try (PythonHost host = PythonHost.open(RUNTIME)) {
            assertThatThrownBy(() -> host.load(
                    new PythonStrategySpec(file, strategy, config, Map.of())))
                    .isInstanceOf(PythonExecutionException.class)
                    .hasMessageStartingWith("Loading " + strategy + " from ")
                    .hasMessageContaining(message);
            assertThat(host.load(quiet())).isNotNull();
        }
    }

    @Test
    void saysWhyAStrategyCannotLoad(@TempDir Path directory) throws IOException {
        Path cases = strategyFile("cases.py");
        Path broken = Files.writeString(directory.resolve("broken.py"), "def x(:\n");
        assertLoadFails(directory.resolve("missing.py"), "Quiet", null, "No such strategy file");
        assertLoadFails(broken, "Quiet", null, "SyntaxError");
        assertLoadFails(cases, "Missing", null, "has no class Missing");
        assertLoadFails(cases, "NotAStrategy", null, "is not a Strategy class");
        assertLoadFails(cases, "BTC", null, "is not a Strategy class");
        assertLoadFails(cases, "FailingInit", null, "SystemExit: 4");
        assertLoadFails(cases, "Quiet", "Missing", "has no class Missing");
    }

    @Test
    void configValuesNeedAConfigClass() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PythonStrategySpec(
                Path.of("x.py"), "X", null, Map.of("a", 1)));
    }

    @Test
    void refusesADirectoryThatIsNoEnvironment(@TempDir Path directory) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> PythonRuntime.ofEnvironment(directory))
                .withMessageStartingWith("Not a Python virtual environment");
    }

    /** Python must not take the interrupt signal from the JVM, whose shutdown would not run. */
    @Test
    void theJvmStillShutsDownOnAnInterrupt() throws Exception {
        String environment = System.getProperty(PythonRuntime.ENVIRONMENT_PROPERTY);
        // A build started in the background ignores this signal, and so would its children.
        String restoreSignal = "import os, signal, sys; "
                + "signal.signal(signal.SIGINT, signal.SIG_DFL); os.execv(sys.argv[1], sys.argv[1:])";
        Process engine = new ProcessBuilder(
                Path.of(environment, "bin", "python").toString(), "-I", "-c", restoreSignal,
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED",
                "-D" + PythonRuntime.ENVIRONMENT_PROPERTY + "=" + environment,
                "-cp", System.getProperty("java.class.path"),
                InterruptedEngine.class.getName()).redirectErrorStream(true).start();
        try (var output = engine.inputReader()) {
            assertThat(output.readLine()).isEqualTo("open");
            new ProcessBuilder("kill", "-INT", Long.toString(engine.pid())).start().waitFor();
            assertThat(engine.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(output.readLine()).isEqualTo("shutdown hook ran");
        } finally {
            engine.destroyForcibly();
        }
        assertThat(engine.exitValue()).isEqualTo(130);
    }

    /** A process that holds an open host until it is interrupted. */
    static final class InterruptedEngine {

        private InterruptedEngine() {}

        public static void main(String[] args) throws InterruptedException {
            Runtime.getRuntime().addShutdownHook(
                    new Thread(() -> System.out.println("shutdown hook ran")));
            try (PythonHost _ = PythonHost.open(PythonRuntime.fromSystemProperty())) {
                System.out.println("open");
                Thread.sleep(60_000);
            }
        }
    }
}
