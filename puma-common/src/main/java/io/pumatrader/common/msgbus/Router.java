// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_router.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;

/**
 * The subscriptions of one channel ({@code TopicRouter}), with a cache of the matching
 * subscriptions per topic. A cached entry is an array in delivery order that is never changed:
 * a subscribe or unsubscribe clears the cache, so a dispatch already looping over an array is
 * not disturbed, and the next publish sees the change.
 *
 * @param <T> the channel's message type
 */
final class Router<T> {

    private static final Subscription<?>[] NONE = new Subscription<?>[0];

    private record Key(Pattern pattern, String handlerId) implements Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int byPattern = pattern.compareTo(other.pattern);
            return byPattern != 0 ? byPattern : Utf8.compare(handlerId, other.handlerId);
        }
    }

    /** By pattern, then handler ID: iterated only to match and to list, never by hash. */
    private final TreeMap<Key, Subscription<T>> subscriptions = new TreeMap<>();
    /** Looked up by topic, never iterated. */
    private final HashMap<Topic, Subscription<?>[]> cache = new HashMap<>();

    /** Subscribes; a no-op if the pattern and handler ID are already subscribed. */
    boolean subscribe(Pattern pattern, Handler<? super T> handler, int priority) {
        Key key = new Key(pattern, handler.id());
        if (subscriptions.containsKey(key)) {
            return false;
        }
        subscriptions.put(key, new Subscription<>(pattern, handler, priority));
        cache.clear();
        return true;
    }

    /** Removes the handler's subscription to this pattern only. */
    boolean unsubscribe(Pattern pattern, String handlerId) {
        if (subscriptions.remove(new Key(pattern, handlerId)) == null) {
            return false;
        }
        cache.clear();
        return true;
    }

    boolean isSubscribed(Pattern pattern, String handlerId) {
        return subscriptions.containsKey(new Key(pattern, handlerId));
    }

    /** The subscriptions matching {@code topic}, in delivery order. Do not modify. */
    Subscription<?>[] matching(Topic topic) {
        Subscription<?>[] cached = cache.get(topic);
        if (cached == null) {
            cached = findMatches(topic);
            cache.put(topic, cached);
        }
        return cached;
    }

    private Subscription<?>[] findMatches(Topic topic) {
        List<Subscription<?>> matches = new ArrayList<>();
        for (Subscription<T> s : subscriptions.values()) {
            if (s.pattern().matches(topic)) {
                matches.add(s);
            }
        }
        if (matches.isEmpty()) {
            return NONE;
        }
        matches.sort(Subscription.DELIVERY_ORDER);
        return matches.toArray(NONE);
    }

    /** Publishes to the matching subscriptions in delivery order. */
    @SuppressWarnings("unchecked")
    void publish(Topic topic, T message) {
        for (Subscription<?> s : matching(topic)) {
            ((Handler<? super T>) s.handler()).handle(message);
        }
    }

    /** The matching handlers, in delivery order, as a list the caller owns. */
    @SuppressWarnings("unchecked")
    List<Handler<? super T>> matchingHandlers(Topic topic) {
        List<Handler<? super T>> handlers = new ArrayList<>();
        for (Subscription<?> s : matching(topic)) {
            handlers.add((Handler<? super T>) s.handler());
        }
        return handlers;
    }

    /** The matching subscriptions, in delivery order, as a list the caller owns. */
    List<Subscription<?>> matchingSubscriptions(Topic topic) {
        return List.of(matching(topic));
    }

    boolean hasSubscribers(Topic topic) {
        return matching(topic).length > 0;
    }

    int subscriberCount(Topic topic) {
        return matching(topic).length;
    }

    /** The subscriptions whose pattern is exactly the topic, wildcards excluded. */
    int exactSubscriberCount(Topic topic) {
        int count = 0;
        for (Key key : subscriptions.keySet()) {
            if (key.pattern().value().equals(topic.value())) {
                count++;
            }
        }
        return count;
    }

    /** All subscriptions, in delivery order. */
    List<Subscription<T>> subscriptions() {
        List<Subscription<T>> ordered = new ArrayList<>(subscriptions.values());
        ordered.sort(Subscription.DELIVERY_ORDER);
        return ordered;
    }

    /** All patterns, one per subscription, in delivery order. */
    List<String> patterns() {
        return subscriptions().stream().map(s -> s.pattern().value()).toList();
    }

    /** All handler IDs, one per subscription, in delivery order. */
    List<String> handlerIds() {
        return subscriptions().stream().map(Subscription::handlerId).toList();
    }

    int size() {
        return subscriptions.size();
    }

    boolean isEmpty() {
        return subscriptions.isEmpty();
    }

    void clear() {
        subscriptions.clear();
        cache.clear();
    }
}
