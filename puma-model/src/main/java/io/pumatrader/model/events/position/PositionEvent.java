// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/events/position/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.position;

import io.pumatrader.model.identifiers.AccountId;
import io.pumatrader.model.identifiers.InstrumentId;

/**
 * An event in a position's life. Upstream's {@code PositionAdjusted} is not ported yet.
 *
 * <p>The portfolio and execution engine emit these events; a {@link
 * io.pumatrader.model.position.Position} only supplies their values through each record's
 * {@code create} factory. Events are immutable, so they can cross threads.
 */
public sealed interface PositionEvent permits PositionOpened, PositionChanged, PositionClosed {

    /** The instrument the position is in. */
    InstrumentId instrumentId();

    /** The account the position belongs to. */
    AccountId accountId();
}
