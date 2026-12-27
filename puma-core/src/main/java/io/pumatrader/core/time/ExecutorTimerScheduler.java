// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * A {@link TimerScheduler} on one daemon platform thread. Tasks only send events, so one thread
 * serves every live timer.
 */
public final class ExecutorTimerScheduler implements TimerScheduler, AutoCloseable {

    private final ScheduledExecutorService executor;

    /** A scheduler whose thread is named {@code threadName}. */
    public ExecutorTimerScheduler(String threadName) {
        this.executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, threadName);
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public Scheduled schedule(long delayNs, Runnable task) {
        ScheduledFuture<?> future = executor.schedule(task, delayNs, TimeUnit.NANOSECONDS);
        return () -> future.cancel(false);
    }

    /** Stops the thread; pending tasks do not run. */
    @Override
    public void close() {
        executor.shutdownNow();
    }
}
