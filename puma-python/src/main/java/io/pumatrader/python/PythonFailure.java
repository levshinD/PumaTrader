// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import org.jspecify.annotations.Nullable;

/**
 * What the {@code pumatrader} package returns when Python code failed. Public only for Jep.
 *
 * <p>Python hands the failure back as a value, because Jep ends the whole process when a
 * {@code SystemExit} reaches it.
 *
 * @param description the Python error with its traceback
 * @param error the Java {@link Error} that caused it, or null. It passes through Python unchanged
 */
public record PythonFailure(String description, @Nullable Error error) {

    /** Throws the Java error, or a {@link PythonExecutionException} that starts with {@code what}. */
    void raise(String what) {
        if (error != null) {
            throw error;
        }
        throw new PythonExecutionException(what + " failed: " + description);
    }

    /** Throws if {@code result} is a failure. */
    static void check(@Nullable Object result, String what) {
        if (result instanceof PythonFailure failure) {
            failure.raise(what);
        }
    }
}
