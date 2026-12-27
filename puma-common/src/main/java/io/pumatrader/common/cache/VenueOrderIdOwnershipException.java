// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/cache/error.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.cache;

import io.pumatrader.model.identifiers.ClientOrderId;
import io.pumatrader.model.identifiers.VenueOrderId;

/**
 * A venue order ID that one client order owns was claimed by another
 * ({@code VenueOrderIdOwnershipError}). The cache changes nothing when it throws this.
 */
public final class VenueOrderIdOwnershipException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    // Identifiers are not serializable; the message carries them.
    private final transient VenueOrderId venueOrderId;
    private final transient ClientOrderId existingClientOrderId;
    private final transient ClientOrderId claimantClientOrderId;

    VenueOrderIdOwnershipException(VenueOrderId venueOrderId,
            ClientOrderId existingClientOrderId, ClientOrderId claimantClientOrderId) {
        super("Venue order ID " + venueOrderId + " is already owned by client order "
                + existingClientOrderId + " and cannot be claimed by " + claimantClientOrderId);
        this.venueOrderId = venueOrderId;
        this.existingClientOrderId = existingClientOrderId;
        this.claimantClientOrderId = claimantClientOrderId;
    }

    /** The venue order ID whose ownership conflicts. */
    public VenueOrderId venueOrderId() {
        return venueOrderId;
    }

    /** The client order that owns the venue order ID. */
    public ClientOrderId existingClientOrderId() {
        return existingClientOrderId;
    }

    /** The client order that tried to claim it. */
    public ClientOrderId claimantClientOrderId() {
        return claimantClientOrderId;
    }
}
