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

import io.pumatrader.model.data.BarType;
import io.pumatrader.model.identifiers.ClientId;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.Venue;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Normalizing and routing checks for identifier lists ({@code identifiers.rs}). */
public final class IdentifierLists {

    private IdentifierLists() {}

    /**
     * Returns the instrument IDs deduplicated in first-occurrence order ({@code
     * into_instrument_ids}).
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public static List<InstrumentId> instrumentIds(List<InstrumentId> instrumentIds) {
        return normalize(instrumentIds, "instrument IDs cannot be empty");
    }

    /**
     * Returns the bar types deduplicated in first-occurrence order ({@code into_bar_types}).
     *
     * @throws IllegalArgumentException if the list is empty
     */
    public static List<BarType> barTypes(List<BarType> barTypes) {
        return normalize(barTypes, "bar types cannot be empty");
    }

    /**
     * Checks a list can be routed ({@code ensure_routable_instrument_ids}): non-empty, unique,
     * and on one venue unless a client is given.
     *
     * @throws IllegalArgumentException if it cannot
     */
    public static void ensureRoutableInstrumentIds(List<InstrumentId> instrumentIds,
            boolean hasClientId) {
        if (instrumentIds.isEmpty()) {
            throw new IllegalArgumentException("instrument IDs cannot be empty");
        }
        if (!unique(instrumentIds)) {
            throw new IllegalArgumentException("instrument IDs must be unique");
        }
        Venue first = instrumentIds.getFirst().venue();
        if (!hasClientId && !instrumentIds.stream().allMatch(id -> id.venue().equals(first))) {
            throw new IllegalArgumentException(
                    "multiple instrument venues require an explicit client ID");
        }
    }

    /**
     * Checks a list can be routed ({@code ensure_routable_bar_types}): non-empty, unique, and on
     * one venue unless a client is given.
     *
     * @throws IllegalArgumentException if it cannot
     */
    public static void ensureRoutableBarTypes(List<BarType> barTypes, boolean hasClientId) {
        if (barTypes.isEmpty()) {
            throw new IllegalArgumentException("bar types cannot be empty");
        }
        if (!unique(barTypes)) {
            throw new IllegalArgumentException("bar types must be unique");
        }
        Venue first = barTypes.getFirst().instrumentId().venue();
        if (!hasClientId
                && !barTypes.stream().allMatch(b -> b.instrumentId().venue().equals(first))) {
            throw new IllegalArgumentException(
                    "multiple bar type venues require an explicit client ID");
        }
    }

    /**
     * Checks a command has a route ({@code check_client_id_or_venue}).
     *
     * @throws IllegalArgumentException if both are {@code null}
     */
    public static void checkClientIdOrVenue(@Nullable ClientId clientId, @Nullable Venue venue) {
        if (clientId == null && venue == null) {
            throw new IllegalArgumentException("Both `client_id` and `venue` were None");
        }
    }

    static <T> T single(List<T> members, String context, String kind) {
        if (members.size() != 1) {
            throw new IdentifierCountException(context, kind, members.size());
        }
        return members.getFirst();
    }

    private static <T> List<T> normalize(List<T> values, String emptyMessage) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException(emptyMessage);
        }
        if (values.size() == 1) {
            return List.copyOf(values);
        }
        return List.copyOf(new LinkedHashSet<>(values));
    }

    // Membership only: the set's iteration order is never read.
    private static <T> boolean unique(List<T> values) {
        var seen = new HashSet<T>();
        for (T value : values) {
            if (!seen.add(value)) {
                return false;
            }
        }
        return true;
    }
}
