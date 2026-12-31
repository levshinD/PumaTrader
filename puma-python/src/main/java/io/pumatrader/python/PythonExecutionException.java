// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

/** Python code failed. The message holds the Python error and its traceback. */
public final class PythonExecutionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    PythonExecutionException(String message) {
        super(message);
    }
}
