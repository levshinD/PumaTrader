// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/data_actor.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.common.messages.data.SubscribeCommand;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * The bus subscriptions an actor holds, by family, each with the identity it was acquired with:
 * that member's projection of the subscribe command. Upstream keeps a hash map per family and
 * sorts it by topic when releasing; here each family is a {@link TreeMap} keyed by topic, so it
 * iterates in topic order.
 */
final class ActorSubscriptions {

    /** The handler families, in the order upstream releases them. */
    enum Family {
        INSTRUMENTS,
        QUOTES,
        TRADES,
        BARS,
        MARK_PRICES,
        INDEX_PRICES,
        FUNDING_RATES
    }

    /** A held subscription: its topic (or pattern) and its retained identity. */
    record Held(Family family, String topic, SubscribeCommand identity) {}

    private final EnumMap<Family, TreeMap<String, SubscribeCommand>> held =
            new EnumMap<>(Family.class);

    ActorSubscriptions() {
        for (Family family : Family.values()) {
            held.put(family, new TreeMap<>());
        }
    }

    /** Whether the family holds {@code topic}. */
    boolean contains(Family family, String topic) {
        return family(family).containsKey(topic);
    }

    /**
     * Holds {@code topic} with {@code identity}, unless it is already held.
     *
     * @return whether the topic was newly acquired
     */
    boolean add(Family family, String topic, SubscribeCommand identity) {
        return family(family).putIfAbsent(topic, identity) == null;
    }

    /** Stops holding {@code topic}, returning its identity, or null if it was not held. */
    @Nullable SubscribeCommand remove(Family family, String topic) {
        return family(family).remove(topic);
    }

    /** How many topics the family holds. */
    int count(Family family) {
        return family(family).size();
    }

    /** Removes every held subscription, returning them family by family in topic order. */
    List<Held> drain() {
        var drained = new ArrayList<Held>();
        for (Map.Entry<Family, TreeMap<String, SubscribeCommand>> entry : held.entrySet()) {
            for (Map.Entry<String, SubscribeCommand> topic : entry.getValue().entrySet()) {
                drained.add(new Held(entry.getKey(), topic.getKey(), topic.getValue()));
            }
            entry.getValue().clear();
        }
        return drained;
    }

    private SortedMap<String, SubscribeCommand> family(Family family) {
        SortedMap<String, SubscribeCommand> topics = held.get(family);
        if (topics == null) {
            throw new IllegalStateException("no subscriptions map for " + family);
        }
        return topics;
    }
}
