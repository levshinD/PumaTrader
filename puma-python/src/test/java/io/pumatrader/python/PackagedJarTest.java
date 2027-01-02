// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Python imports the package straight from the module's jar, as an installed engine does. */
class PackagedJarTest {

    @Test
    void importsThePackageFromTheJar() throws IOException, InterruptedException {
        String jar = System.getProperty("pumatrader.python.jar");
        String classPath = Stream.concat(Stream.of(jar), Stream.of(
                        System.getProperty("java.class.path").split(java.io.File.pathSeparator))
                .filter(entry -> !entry.contains("puma-python/build/")
                        || entry.contains("/classes/java/test")))
                .collect(Collectors.joining(java.io.File.pathSeparator));
        assertThat(Files.isRegularFile(Path.of(jar))).isTrue();

        Process process = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED",
                "-D" + PythonRuntime.ENVIRONMENT_PROPERTY + "="
                        + System.getProperty(PythonRuntime.ENVIRONMENT_PROPERTY),
                "-cp", classPath, Main.class.getName()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);

        assertThat(process.waitFor()).as(output).isZero();
        assertThat(output.strip()).endsWith(".jar/pumatrader/__init__.py");
    }

    /** Prints where the package was imported from. */
    static final class Main {

        private Main() {}

        public static void main(String[] args) {
            try (PythonHost host = PythonHost.open(PythonRuntime.fromSystemProperty())) {
                System.out.println(host.python().getValue("pumatrader.__file__"));
            }
        }
    }
}
