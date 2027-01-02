// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import java.util.concurrent.atomic.AtomicReference;
import jep.JepConfig;
import jep.JepException;
import jep.MainInterpreter;
import jep.PyConfig;
import jep.SharedInterpreter;
import jep.python.PyCallable;
import org.jspecify.annotations.Nullable;

/**
 * Runs Python strategies and actors inside the engine, through Jep. See {@code docs/specs/python-host.md}.
 *
 * <p>Python belongs to one thread: the engine thread opens the host, runs the strategies and
 * closes the host. A process has one Python and at most one open host. After a close, another
 * host can be opened, on any thread, with the same {@link PythonRuntime}.
 *
 * <p>For repeatable runs, Python starts with a fixed hash seed and ignores {@code PYTHON*}
 * environment variables and the user's own packages. It installs no signal handlers, so the JVM
 * still shuts down on Ctrl+C. What strategy code does itself, such as reading the system time, is
 * not prevented.
 */
public final class PythonHost implements AutoCloseable {

    private static final AtomicReference<@Nullable PythonHost> OPEN = new AtomicReference<>();
    /** The runtime this process's Python started with. Written only by the open host's thread. */
    private static volatile @Nullable PythonRuntime started;

    private final Thread owner = Thread.currentThread();
    private @Nullable SharedInterpreter interpreter;

    private PythonHost() {}

    /**
     * Opens the host on the calling thread, which becomes the only one that may use it.
     *
     * @throws IllegalStateException if a host is already open, Python cannot start, or this
     *     process's Python started with another runtime
     */
    public static PythonHost open(PythonRuntime runtime) {
        PythonHost host = new PythonHost();
        if (!OPEN.compareAndSet(null, host)) {
            throw new IllegalStateException("A Python host is already open in this process");
        }
        try {
            configure(runtime);
            SharedInterpreter opened = new SharedInterpreter();
            host.interpreter = opened;
            opened.exec("import pumatrader._host");
        } catch (JepException | UnsatisfiedLinkError e) {
            host.release();
            throw new IllegalStateException("Python could not start with " + runtime + ": "
                    + e.getMessage(), e);
        } catch (RuntimeException | Error e) {
            host.release();
            throw e;
        }
        return host;
    }

    private static void configure(PythonRuntime runtime) {
        PythonRuntime previous = started;
        if (previous != null) {
            if (!previous.equals(runtime)) {
                throw new IllegalStateException("This process's Python started with " + previous
                        + " and cannot switch to " + runtime);
            }
            return;
        }
        MainInterpreter.setJepLibraryPath(runtime.jepLibrary().toString());
        MainInterpreter.setInitParams(PyConfig.isolated()
                .setHome(runtime.home().toString())
                .setSiteImport(false)
                .setUseHashSeed(true)
                .setHashSeed(0)
                .setWriteBytecode(false));
        SharedInterpreter.setConfig(new JepConfig()
                .addIncludePaths(PythonRuntime.packageRoot().toString(),
                        runtime.sitePackages().toString())
                .redirectStdout(System.out)
                .redirectStdErr(System.err));
        started = runtime;
    }

    /**
     * Loads a strategy: runs its file, and builds its config and the strategy. The file and the
     * modules it imports from its own directory are loaded afresh for each host, so no state
     * carries over.
     *
     * @throws PythonExecutionException if the Python code fails or does not hold the strategy
     * @throws IllegalStateException if the host is closed or the calling thread does not own it
     */
    public PythonStrategy load(PythonSpec spec) {
        return (PythonStrategy) load(spec, "load_strategy");
    }

    /** Loads an actor, as {@link #load} does a strategy. */
    public PythonActor loadActor(PythonSpec spec) {
        return (PythonActor) load(spec, "load_actor");
    }

    private Object load(PythonSpec spec, String function) {
        SharedInterpreter python = python();
        Object loaded;
        try (PyCallable load = python.getValue("pumatrader._host." + function, PyCallable.class)) {
            loaded = load.call(spec.file().toAbsolutePath().toString(), spec.className(),
                    spec.configClass(), spec.config());
        }
        PythonFailure.check(loaded, "Loading " + spec.className() + " from " + spec.file());
        return loaded;
    }

    /** The interpreter, for tests and benchmarks of the {@code pumatrader} package. */
    SharedInterpreter python() {
        checkOwner();
        SharedInterpreter opened = interpreter;
        if (opened == null) {
            throw new IllegalStateException("The Python host is closed");
        }
        return opened;
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("The Python host belongs to thread " + owner.getName()
                    + ", not " + Thread.currentThread().getName());
        }
    }

    /**
     * Closes the interpreter. Its strategies must not be used after this. Does nothing if the host
     * is already closed.
     *
     * @throws IllegalStateException if the calling thread does not own the host
     */
    @Override
    public void close() {
        checkOwner();
        SharedInterpreter opened = interpreter;
        if (opened == null) {
            return;
        }
        try {
            opened.exec("pumatrader._host.unload()");
        } finally {
            release();
        }
    }

    private void release() {
        SharedInterpreter opened = interpreter;
        interpreter = null;
        try {
            if (opened != null) {
                opened.close();
            }
        } finally {
            OPEN.set(null);
        }
    }
}
