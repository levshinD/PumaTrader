// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/messages/data/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------
package io.pumatrader.common.messages.data;

import io.pumatrader.core.UUID4;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * An adapter request failure ({@code DataRequestFailed}).
 *
 * @param requestId the failed request
 * @param reason why it failed
 * @param response the data collected before the failure, if any
 */
public record DataRequestFailed(UUID4 requestId, String reason, @Nullable DataResponse response) {

    /** Checks the required fields. */
    public DataRequestFailed {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(reason, "reason");
    }
}
