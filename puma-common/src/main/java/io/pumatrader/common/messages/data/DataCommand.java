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

import io.pumatrader.core.Params;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.Venue;
import org.jspecify.annotations.Nullable;

/**
 * A command to the data engine ({@code DataCommand}): a subscription, a release of one, or a
 * request for historical data.
 */
public sealed interface DataCommand permits SubscribeCommand, UnsubscribeCommand, RequestCommand {

    /** The params key that marks a parent subscription ({@code PARAMS_IS_PARENT}). */
    String PARAMS_IS_PARENT = "is_parent";

    /** The data client, or {@code null} to route by venue. */
    @Nullable ClientId clientId();

    /** The venue to route to, or {@code null}. */
    @Nullable Venue venue();

    /** UNIX timestamp (nanoseconds) when the command was created. */
    long tsInit();

    /** Adapter parameters, if any. */
    @Nullable Params params();

    /** Whether {@code params} mark a parent subscription ({@code is_parent_subscription}). */
    static boolean isParentSubscription(@Nullable Params params) {
        return params != null && params.getBoolean(PARAMS_IS_PARENT).orElse(false);
    }
}
