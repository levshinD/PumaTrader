// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import jep.python.PyCallable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Runs the {@code test_*} functions of {@code src/test/python/unit/test_package.py}. */
class PythonPackageTest {

    private static final String RUNNER = """
            import runpy as _runpy, traceback as _traceback
            _tests = {}
            def _collect(path):
                _tests.update((name, value) for name, value in _runpy.run_path(path, run_name="unit").items()
                              if name.startswith("test_"))
                return ",".join(_tests)
            def _run(name):
                try:
                    _tests[name]()
                except BaseException:
                    return _traceback.format_exc()
            """;

    private static PythonHost host;

    @BeforeAll
    static void open() {
        host = PythonHost.open(PythonRuntime.fromSystemProperty());
        host.python().exec(RUNNER);
    }

    @AfterAll
    static void close() {
        host.close();
    }

    @TestFactory
    Stream<DynamicTest> functions() throws URISyntaxException {
        Path file = Path.of(getClass().getResource("/unit/test_package.py").toURI());
        String names = (String) host.python().getValue("_collect", PyCallable.class)
                .call(file.toString());
        PyCallable run = host.python().getValue("_run", PyCallable.class);
        assertThat(names).contains("test_");
        return List.of(names.split(",")).stream()
                .map(name -> DynamicTest.dynamicTest(name,
                        () -> assertThat(run.call(name)).isNull()));
    }
}
