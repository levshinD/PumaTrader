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
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Runs the {@code test_*} functions of the files in {@code src/test/python/unit}. */
class PythonPackageTest {

    private static final String RUNNER = """
            import runpy as _runpy, traceback as _traceback
            _tests = {}
            def _collect(path):
                found = {name: value for name, value in _runpy.run_path(path, run_name="unit").items()
                         if name.startswith("test_")}
                _tests[path.rpartition("/")[2]] = found
                return ",".join(found)
            def _run(file, name):
                try:
                    _tests[file][name]()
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
    Stream<DynamicContainer> functions() {
        return Stream.of("test_package.py", "test_factory.py", "test_cache.py",
                        "test_stubs.py", "test_signatures.py")
                .map(file -> DynamicContainer.dynamicContainer(file, testsOf(file)));
    }

    private Stream<DynamicTest> testsOf(String file) {
        PyCallable collect = host.python().getValue("_collect", PyCallable.class);
        String names = (String) collect.call(pathOf(file));
        PyCallable run = host.python().getValue("_run", PyCallable.class);
        assertThat(names).contains("test_");
        return List.of(names.split(",")).stream()
                .map(name -> DynamicTest.dynamicTest(name,
                        () -> assertThat(run.call(file, name)).isNull()));
    }

    private static String pathOf(String file) {
        try {
            return Path.of(PythonPackageTest.class.getResource("/unit/" + file).toURI())
                    .toString();
        } catch (URISyntaxException e) {
            throw new AssertionError(e);
        }
    }
}
