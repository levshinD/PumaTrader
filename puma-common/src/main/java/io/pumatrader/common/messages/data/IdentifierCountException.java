// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/identifiers.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
package io.pumatrader.common.messages.data;

/** A list held other than the one member a path needs ({@code IdentifierCountError}). */
public final class IdentifierCountException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The number of members received. */
    private final int count;

    /**
     * Creates the exception.
     *
     * @param context the operation, such as {@code subscription}
     * @param kind the member kind, such as {@code instrument ID}
     * @param count the number of members received
     */
    public IdentifierCountException(String context, String kind, int count) {
        super(context + " requires one " + kind + " on this adapter path, received " + count);
        this.count = count;
    }

    /** The number of members received. */
    public int count() {
        return count;
    }
}
