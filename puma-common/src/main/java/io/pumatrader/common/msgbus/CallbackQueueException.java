// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/dispatch.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

/** Thrown by {@link CallbackQueue#drain} once the queue has failed. */
public final class CallbackQueueException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    private final CallbackFailure failure;

    CallbackQueueException(CallbackFailure failure) {
        super(failure.message());
        this.failure = failure;
    }

    /** The first failure since the queue was last cleared. */
    public CallbackFailure failure() {
        return failure;
    }
}
