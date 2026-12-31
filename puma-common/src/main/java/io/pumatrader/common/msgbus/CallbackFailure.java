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

/** Why a {@link CallbackQueue} stopped delivering ({@code DispatchError}). */
public enum CallbackFailure {

    /** More callbacks were pending than {@link CallbackQueue#MAX_PENDING}. */
    OVERFLOW("Callback storage limit exceeded"),
    /** One original event caused more deliveries than {@link CallbackQueue#MAX_CHAIN}. */
    RUNAWAY("Callback chain delivery limit exceeded"),
    /** An {@link Error} escaped a publication. */
    PUBLICATION_UNWOUND("Callback publication unwound"),
    /** An exception or an {@link Error} escaped a callback. */
    DELIVERY_UNWOUND("Callback delivery unwound");

    private final String message;

    CallbackFailure(String message) {
        this.message = message;
    }

    /** Upstream's message for the failure. */
    public String message() {
        return message;
    }
}
