// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/dispatch.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * The callbacks waiting to run in actors and strategies ({@code Dispatcher}). The kernel owns one
 * and gives it to its {@link MessageBus}. It is off by default, and then every handler runs
 * inside the publish, as before. A runtime turns it on for a run and drains it at its boundary
 * points, when the operation that published has finished.
 *
 * <p>Callbacks run in the order of their publications, then of arrival. One that arrives after a
 * nested publication still runs with its own, earlier one, so everyone sees a cause before its
 * effect. One callback finishes before the next starts.
 *
 * <p>Going over a limit does not throw where it happens. The queue fails: it takes and runs
 * nothing more, and {@link #drain} throws until {@link #clear()}.
 *
 * <p>Differences from upstream: there is no accounting of bytes, no reserved or busy slots
 * (which serve Rust's ownership and borrows), and a {@link RuntimeException} that escapes a
 * publication does not fail the queue, since its publisher may handle it; an {@link Error} does,
 * as a Rust panic. Owned by the engine thread, with no locks.
 */
public final class CallbackQueue {

    /** The most callbacks that can be pending, counting the one that is running. */
    public static final int MAX_PENDING = 65_536;

    /** The most deliveries that one original event can cause. */
    public static final int MAX_CHAIN = 1_048_576;

    private static final long NO_PUBLICATION = 0;
    private static final int INITIAL_CAPACITY = 64;

    /** The deliveries caused by one original event, counted over every nested publication. */
    private static final class Chain {
        int delivered;
    }

    private record Entry(long publication, Chain chain, Runnable callback) {}

    /** A ring whose length is a power of two; pending entries start at {@code head}. */
    private @Nullable Entry[] ring = new @Nullable Entry[INITIAL_CAPACITY];
    private int head;
    private int size;

    private boolean queued;
    private boolean draining;
    /** The last publication number given out. */
    private long sequence;
    /** The publication being delivered, or {@link #NO_PUBLICATION}. */
    private long publication = NO_PUBLICATION;
    private int depth;
    private @Nullable Chain current;
    private @Nullable CallbackFailure failure;

    /** Whether callbacks are queued rather than run at once ({@code callbacks_queued}). */
    public boolean isQueued() {
        return queued;
    }

    /**
     * Turns queueing on or off ({@code QueuedCallbackScope}).
     *
     * @throws IllegalStateException if callbacks are pending or running, or a publication is
     *     open, because a direct delivery would then overtake queued ones
     */
    public void setQueued(boolean queued) {
        if (size != 0) {
            throw new IllegalStateException(
                    "Cannot change callback delivery with callbacks pending: " + size);
        }
        checkInactive();
        this.queued = queued;
    }

    /** The callbacks pending, counting the one that is running. */
    public int pendingCount() {
        return size;
    }

    /** The first failure since the last {@link #clear()}, or null ({@code callback_failure}). */
    public @Nullable CallbackFailure failure() {
        return failure;
    }

    /**
     * Adds {@code callback} to the publication being delivered, or to one of its own if there is
     * none. Does nothing once the queue has failed. The callback must handle the exceptions of
     * the code it calls: one that escapes fails the queue.
     *
     * @throws IllegalStateException if queueing is off
     */
    public void add(Runnable callback) {
        if (!queued) {
            throw new IllegalStateException("Callbacks are not queued");
        }
        if (failure != null) {
            return;
        }
        if (size >= MAX_PENDING) {
            fail(CallbackFailure.OVERFLOW);
            return;
        }
        Chain chain = current;
        if (chain == null) {
            chain = new Chain();
            if (depth != 0) {
                current = chain;
            }
        }
        insert(new Entry(publication != NO_PUBLICATION ? publication : ++sequence, chain,
                callback));
    }

    /**
     * Runs up to {@code budget} pending callbacks ({@code drain_callbacks}), including those
     * they add. Returns whether any are left.
     *
     * @throws CallbackQueueException if the queue has failed, before or during this call
     * @throws IllegalStateException if called inside a publication or another drain; the queue
     *     does not fail
     */
    public boolean drain(int budget) {
        if (budget < 0) {
            throw new IllegalArgumentException("budget must not be negative: " + budget);
        }
        checkFailure();
        checkInactive();
        if (size == 0) {
            return false;
        }
        draining = true;
        try {
            for (int i = 0; i < budget && size != 0; i++) {
                runFirst();
                checkFailure();
            }
        } finally {
            draining = false;
            current = null;
        }
        return size != 0;
    }

    /**
     * Drops every pending callback and forgets the failure ({@code clear_callbacks}).
     *
     * @throws IllegalStateException if called inside a publication or a drain
     */
    public void clear() {
        checkInactive();
        Arrays.fill(ring, null);
        head = 0;
        size = 0;
        failure = null;
    }

    /**
     * Opens a publication ({@code PublicationScope}) and returns the enclosing one, which the
     * caller must give back to {@link #exitPublication}.
     */
    long enterPublication() {
        long enclosing = publication;
        publication = ++sequence;
        depth++;
        return enclosing;
    }

    /** Closes the publication and restores the enclosing one. */
    void exitPublication(long enclosing) {
        publication = enclosing;
        depth--;
        if (depth == 0 && !draining) {
            current = null;
        }
    }

    /** Fails the queue, unless it already has. */
    void fail(CallbackFailure reason) {
        if (failure == null) {
            failure = reason;
        }
    }

    /** Runs the first entry, which stays pending until it has finished. */
    private void runFirst() {
        Entry entry = ring[head];
        if (entry == null) {
            throw new IllegalStateException("no pending callback");
        }
        if (entry.chain.delivered >= MAX_CHAIN) {
            fail(CallbackFailure.RUNAWAY);
            return;
        }
        current = entry.chain;
        boolean finished = false;
        try {
            entry.callback.run();
            finished = true;
        } finally {
            if (!finished) {
                fail(CallbackFailure.DELIVERY_UNWOUND);
            }
            // Later callbacks belong to later publications, so the head has not moved
            ring[head] = null;
            head = (head + 1) & (ring.length - 1);
            size--;
        }
        entry.chain.delivered++;
    }

    /** Inserts after every entry of the same or an earlier publication. */
    private void insert(Entry entry) {
        if (size == ring.length) {
            grow();
        }
        int mask = ring.length - 1;
        int offset = size;
        while (offset > 0) {
            Entry previous = ring[(head + offset - 1) & mask];
            if (previous == null || previous.publication <= entry.publication) {
                break;
            }
            ring[(head + offset) & mask] = previous;
            offset--;
        }
        ring[(head + offset) & mask] = entry;
        size++;
    }

    private void grow() {
        @Nullable Entry[] larger = new @Nullable Entry[ring.length * 2];
        int first = ring.length - head;
        System.arraycopy(ring, head, larger, 0, first);
        System.arraycopy(ring, 0, larger, first, head);
        ring = larger;
        head = 0;
    }

    private void checkFailure() {
        if (failure != null) {
            throw new CallbackQueueException(failure);
        }
    }

    private void checkInactive() {
        if (draining || depth != 0) {
            throw new IllegalStateException("Callback work or access is still active");
        }
    }
}
