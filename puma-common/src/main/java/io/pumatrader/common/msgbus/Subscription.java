// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/core.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.Comparator;

/**
 * A handler's subscription to a pattern ({@code Subscription}, {@code TypedSubscription}). Two
 * subscriptions are equal when their pattern and handler ID are; the priority does not count.
 *
 * @param pattern the pattern
 * @param handler the handler
 * @param priority the priority: higher receives messages first
 * @param <T> the message type
 */
public record Subscription<T>(Pattern pattern, Handler<? super T> handler, int priority)
        implements Comparable<Subscription<?>> {

    /**
     * The delivery order: higher priority first, then pattern, then handler ID, both by UTF-8
     * bytes ({@code Subscription::delivery_order}).
     */
    public static final Comparator<Subscription<?>> DELIVERY_ORDER =
            Comparator.<Subscription<?>>comparingInt(s -> -s.priority())
                    .thenComparing(Subscription::pattern)
                    .thenComparing(Subscription::handlerId, Utf8::compare);

    /** Validates the priority: upstream's is a {@code u32}. */
    public Subscription {
        if (priority < 0) {
            throw new IllegalArgumentException("priority must not be negative, was " + priority);
        }
    }

    /** The handler's ID. */
    public String handlerId() {
        return handler.id();
    }

    /** Orders by pattern, then handler ID, as upstream's {@code Ord}. */
    @Override
    public int compareTo(Subscription<?> other) {
        int byPattern = pattern.compareTo(other.pattern);
        return byPattern != 0 ? byPattern : Utf8.compare(handlerId(), other.handlerId());
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Subscription<?> s && s.pattern.equals(pattern)
                && s.handlerId().equals(handlerId());
    }

    @Override
    public int hashCode() {
        return 31 * pattern.hashCode() + handlerId().hashCode();
    }

    @Override
    public String toString() {
        return "Subscription(pattern=" + pattern + ", handler_id=" + handlerId() + ", priority="
                + priority + ")";
    }
}
