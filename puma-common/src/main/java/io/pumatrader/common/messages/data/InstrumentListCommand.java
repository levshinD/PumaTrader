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

import io.pumatrader.model.identifiers.InstrumentId;
import java.util.List;

/**
 * A subscribe or unsubscribe command over a list of instruments.
 *
 * @param <C> the command type
 */
public interface InstrumentListCommand<C extends InstrumentListCommand<C>> {

    /** The instruments, deduplicated in first-occurrence order; non-empty. */
    List<InstrumentId> instrumentIds();

    /**
     * Returns this command for other instruments, with every other field kept ({@code
     * with_instrument_ids}).
     *
     * @throws IllegalArgumentException if the list is empty
     */
    C withInstrumentIds(List<InstrumentId> instrumentIds);

    /** Returns this command for one instrument. */
    default C withInstrumentIds(InstrumentId instrumentId) {
        return withInstrumentIds(List.of(instrumentId));
    }

    /**
     * The one instrument ({@code single_instrument_id}).
     *
     * @throws IdentifierCountException if the list holds more than one
     */
    default InstrumentId singleInstrumentId() {
        return IdentifierLists.single(instrumentIds(), "subscription", "instrument ID");
    }
}
