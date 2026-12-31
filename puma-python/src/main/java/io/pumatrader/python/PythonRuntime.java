// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Where the embedded Python is. See {@code docs/specs/python-host.md}.
 *
 * @param home the Python installation: the directory that holds {@code lib/python3.x}
 * @param sitePackages the directory with the installed packages, Jep among them
 * @param jepLibrary Jep's native library
 */
public record PythonRuntime(Path home, Path sitePackages, Path jepLibrary) {

    /** The system property that names the Python environment for {@link #fromSystemProperty()}. */
    public static final String ENVIRONMENT_PROPERTY = "pumatrader.python.environment";

    /**
     * The runtime of a virtual environment with Jep installed, as
     * {@code ./gradlew :puma-python:pythonEnvironment} creates.
     *
     * @throws IllegalArgumentException if the directory is not such an environment
     */
    public static PythonRuntime ofEnvironment(Path environment) {
        Path config = environment.resolve("pyvenv.cfg");
        if (!Files.isRegularFile(config)) {
            throw new IllegalArgumentException("Not a Python virtual environment: " + environment
                    + " (create one with ./gradlew :puma-python:pythonEnvironment)");
        }
        // "home" is the directory of the interpreter that the environment was made from.
        Path home = homeIn(config).getParent();
        if (home == null) {
            throw new IllegalArgumentException("Invalid `home` in " + config);
        }
        Path sitePackages = only(environment.resolve("lib"), "python3*").resolve("site-packages");
        return new PythonRuntime(home, sitePackages,
                only(sitePackages.resolve("jep"), "libjep.*"));
    }

    /**
     * The runtime of the environment that {@link #ENVIRONMENT_PROPERTY} names.
     *
     * @throws IllegalStateException if the property is not set
     */
    public static PythonRuntime fromSystemProperty() {
        String environment = System.getProperty(ENVIRONMENT_PROPERTY);
        if (environment == null) {
            throw new IllegalStateException("The Python environment is not configured: set -D"
                    + ENVIRONMENT_PROPERTY);
        }
        return ofEnvironment(Path.of(environment));
    }

    private static Path homeIn(Path config) {
        try {
            for (String line : Files.readAllLines(config)) {
                int equals = line.indexOf('=');
                if (equals > 0 && line.substring(0, equals).strip().equals("home")) {
                    return Path.of(line.substring(equals + 1).strip());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new IllegalArgumentException("No `home` in " + config);
    }

    private static Path only(Path directory, String glob) {
        List<Path> found = new ArrayList<>();
        if (Files.isDirectory(directory)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, glob)) {
                entries.forEach(found::add);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (found.size() != 1) {
            throw new IllegalArgumentException(
                    "Expected one " + glob + " in " + directory + ", found " + found.size());
        }
        return found.getFirst();
    }

    /** The jar or directory that holds the {@code pumatrader} package, for Python's path. */
    static Path packageRoot() {
        String init = "pumatrader/__init__.py";
        var url = PythonRuntime.class.getClassLoader().getResource(init);
        if (url == null) {
            throw new IllegalStateException("The pumatrader Python package is not on the class path");
        }
        try {
            if (url.getProtocol().equals("jar")) {
                String jar = url.getPath().substring(0, url.getPath().indexOf("!/"));
                return Path.of(new java.net.URI(jar));
            }
            return Path.of(url.toURI()).resolve("../..").normalize();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Cannot locate the pumatrader package at " + url, e);
        }
    }
}
