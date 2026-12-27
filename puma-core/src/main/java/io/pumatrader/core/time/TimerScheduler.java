// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

/**
 * Runs live timer tasks after a delay. The production scheduler is {@link
 * ExecutorTimerScheduler}; tests use one they step by hand. A task only sends a {@link
 * TimeEvent} through a {@link TimeEventSender}; it never runs a callback.
 */
public interface TimerScheduler {

    /** A scheduled task that can be cancelled. */
    @FunctionalInterface
    interface Scheduled {

        /** Cancels the task if it has not run; does nothing otherwise. */
        void cancel();
    }

    /** Runs {@code task} once, after {@code delayNs} nanoseconds (0 or more). */
    Scheduled schedule(long delayNs, Runnable task);
}
