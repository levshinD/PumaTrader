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
import org.jspecify.annotations.Nullable;

/** A subscription ({@code SubscribeCommand}). */
public sealed interface SubscribeCommand extends DataCommand
        permits SubscribeInstrument, SubscribeInstruments, SubscribeQuotes, SubscribeTrades,
                SubscribeBars, SubscribeMarkPrices, SubscribeIndexPrices, SubscribeFundingRates {

    /** The command ID. */
    UUID4 commandId();

    /** The ID of a related message, if any. */
    @Nullable UUID4 correlationId();

    /**
     * Returns the release of this subscription ({@code into_unsubscribe}): the same members,
     * client, venue and params, with the given command ID, time and correlation ID.
     */
    default UnsubscribeCommand toUnsubscribe(UUID4 commandId, long tsInit,
            @Nullable UUID4 correlationId) {
        return switch (this) {
            case SubscribeInstrument c -> new UnsubscribeInstrument(c.instrumentIds(), c.clientId(),
                    c.venue(), commandId, tsInit, correlationId, c.params());
            case SubscribeInstruments c -> new UnsubscribeInstruments(c.clientId(), c.venue(),
                    commandId, tsInit, correlationId, c.params());
            case SubscribeQuotes c -> new UnsubscribeQuotes(c.instrumentIds(), c.clientId(),
                    c.venue(), commandId, tsInit, correlationId, c.params());
            case SubscribeTrades c -> new UnsubscribeTrades(c.instrumentIds(), c.clientId(),
                    c.venue(), commandId, tsInit, correlationId, c.params());
            case SubscribeBars c -> new UnsubscribeBars(c.barTypes(), c.clientId(), c.venue(),
                    commandId, tsInit, correlationId, c.params());
            case SubscribeMarkPrices c -> new UnsubscribeMarkPrices(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, tsInit, correlationId, c.params());
            case SubscribeIndexPrices c -> new UnsubscribeIndexPrices(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, tsInit, correlationId, c.params());
            case SubscribeFundingRates c -> new UnsubscribeFundingRates(c.instrumentIds(),
                    c.clientId(), c.venue(), commandId, tsInit, correlationId, c.params());
        };
    }
}
