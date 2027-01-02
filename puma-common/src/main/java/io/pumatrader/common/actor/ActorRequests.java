// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/actor/requests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.actor;

import io.pumatrader.common.messages.data.DataResponseEnvelope;
import io.pumatrader.core.UUID4;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * An actor's historical requests and completion groups ({@code RequestLifecycle}).
 *
 * <p>A request is pending until a completing response arrives, then complete, with an optional
 * failure reason. A group waits for its children and becomes ready when the last one completes.
 * Ready groups are handed out only while no response is being delivered ({@link #begin} opens a
 * {@link Scope} and {@link #leave} closes it), so a group made ready inside a response hook
 * notifies after that hook returns.
 *
 * <p>{@link #clear} starts a new generation. A scope from an earlier generation completes
 * nothing, so a response whose hook reset the actor does not complete a request of the new
 * generation. Upstream compares {@code Rc} pointers; this class compares a counter.
 *
 * <p>Iteration is in registration order (LinkedHashMap), so nothing depends on hash order.
 */
final class ActorRequests {

    /** A request's state: {@code complete} with an optional failure reason, or pending. */
    private record State(boolean complete, @Nullable String failureReason) {
        static final State PENDING = new State(false, null);
    }

    /** A group's children, in the order given, and how many are still pending. */
    private static final class Group {
        final List<UUID4> children;
        int remaining;

        Group(List<UUID4> children, int remaining) {
            this.children = children;
            this.remaining = remaining;
        }
    }

    /** An open response delivery ({@code ResponseScope}). */
    static final class Scope {
        private final long generation;
        private boolean left;

        private Scope(long generation) {
            this.generation = generation;
        }
    }

    private final Map<UUID4, State> requests = new LinkedHashMap<>();
    private final Map<UUID4, Group> groups = new LinkedHashMap<>();
    private final Map<UUID4, List<UUID4>> parents = new LinkedHashMap<>();
    private final Map<UUID4, Consumer<UUID4>> completions = new LinkedHashMap<>();
    private final ArrayDeque<UUID4> ready = new ArrayDeque<>();
    private long generation;
    private int depth;

    /** Registers {@code requestId} as pending. */
    void register(UUID4 requestId) {
        requests.put(requestId, State.PENDING);
    }

    /**
     * Registers a group of {@code requestIds} and returns its ID: {@code requestId}, or one from
     * {@code newId}, drawn only after the children are checked. A group whose children are all
     * complete is ready at once.
     *
     * @throws IllegalArgumentException if the list is empty, holds a duplicate or unknown ID, or
     *     the group ID is already registered; nothing is registered then
     */
    UUID4 registerGroup(List<UUID4> requestIds, @Nullable UUID4 requestId,
            Supplier<UUID4> newId) {
        if (requestIds.isEmpty()) {
            throw new IllegalArgumentException("Request group must not be empty");
        }
        Set<UUID4> seen = new HashSet<>();
        for (UUID4 id : requestIds) {
            if (!seen.add(id)) {
                throw new IllegalArgumentException("Duplicate request ID in group: " + id);
            }
            if (!requests.containsKey(id)) {
                throw new IllegalArgumentException("Unknown request ID: " + id);
            }
        }
        UUID4 groupId = requestId != null ? requestId : newId.get();
        if (requests.containsKey(groupId)) {
            throw new IllegalArgumentException("Request ID already registered: " + groupId);
        }
        int remaining = 0;
        for (UUID4 id : requestIds) {
            if (isPending(id)) {
                parents.computeIfAbsent(id, k -> new ArrayList<>()).add(groupId);
                remaining++;
            }
        }
        groups.put(groupId, new Group(List.copyOf(requestIds), remaining));
        register(groupId);
        if (remaining == 0) {
            ready.addLast(groupId);
        }
        return groupId;
    }

    /** Sets what runs once {@code requestId}, a request or a group, has completed. */
    void onCompletion(UUID4 requestId, Consumer<UUID4> completion) {
        completions.put(requestId, completion);
    }

    /**
     * Takes what runs after the completion hook for {@code envelope}, or null if there is nothing,
     * the request is not complete, or the hook started a new generation.
     */
    @Nullable Consumer<UUID4> takeCompletion(DataResponseEnvelope envelope, Scope scope) {
        if (scope.generation != generation || !envelope.completed()) {
            return null;
        }
        return completions.remove(envelope.correlationId());
    }

    /** Whether {@code requestId} is registered and not yet complete. */
    boolean isPending(UUID4 requestId) {
        State state = requests.get(requestId);
        return state != null && !state.complete();
    }

    /** The pending requests and groups, in registration order. */
    List<UUID4> pending() {
        var ids = new ArrayList<UUID4>();
        requests.forEach((id, state) -> {
            if (!state.complete()) {
                ids.add(id);
            }
        });
        return List.copyOf(ids);
    }

    /** Opens a delivery for {@code requestId}, or returns null if it is not pending. */
    @Nullable Scope begin(UUID4 requestId) {
        if (!isPending(requestId)) {
            return null;
        }
        depth++;
        return new Scope(generation);
    }

    /** Closes {@code scope}; a second call does nothing. */
    void leave(Scope scope) {
        if (!scope.left) {
            scope.left = true;
            depth--;
        }
    }

    /**
     * Applies {@code envelope} within {@code scope}. Returns whether the actor's completion hook
     * should run: false for a scope of an earlier generation or a request no longer pending. A
     * completing envelope completes the request and counts it off each group waiting on it.
     */
    boolean complete(DataResponseEnvelope envelope, Scope scope) {
        UUID4 id = envelope.correlationId();
        if (scope.generation != generation || !isPending(id)) {
            return false;
        }
        if (!envelope.completed()) {
            return true;
        }
        requests.put(id, new State(true, envelope.failureReason()));
        List<UUID4> waiting = parents.remove(id);
        if (waiting != null) {
            for (UUID4 parent : waiting) {
                Group group = groups.get(parent);
                if (group == null) {
                    throw new IllegalStateException("registered request group " + parent);
                }
                group.remaining--;
                if (group.remaining == 0) {
                    ready.addLast(parent);
                }
            }
        }
        return true;
    }

    /**
     * The terminal envelope of the next ready group, or null if none is ready or a delivery is
     * open. It fails with the first failed child in the group's order.
     */
    @Nullable DataResponseEnvelope nextGroupResponse() {
        if (depth != 0) {
            return null;
        }
        UUID4 id = ready.pollFirst();
        if (id == null) {
            return null;
        }
        Group group = groups.remove(id);
        if (group == null) {
            throw new IllegalStateException("ready request group " + id);
        }
        String failure = null;
        for (UUID4 child : group.children) {
            State state = requests.get(child);
            if (state == null || !state.complete()) {
                throw new IllegalStateException("ready group has a pending child " + child);
            }
            if (state.failureReason() != null) {
                failure = "Request " + child + ": " + state.failureReason();
                break;
            }
        }
        return DataResponseEnvelope.terminal(id, failure);
    }

    /**
     * Forgets every request and group, starts a new generation, and returns the pending requests
     * that are not groups, in registration order: their bus handlers are the caller's to remove.
     */
    List<UUID4> clear() {
        var pending = new ArrayList<UUID4>();
        requests.forEach((id, state) -> {
            if (!state.complete() && !groups.containsKey(id)) {
                pending.add(id);
            }
        });
        requests.clear();
        groups.clear();
        parents.clear();
        completions.clear();
        ready.clear();
        generation++;
        return List.copyOf(pending);
    }

    /** Requests and groups registered, for tests. */
    int size() {
        return requests.size();
    }

    /** Whether no group, parent link, ready group or completion is held, for tests. */
    boolean hasNoGroups() {
        return groups.isEmpty() && parents.isEmpty() && ready.isEmpty() && completions.isEmpty();
    }
}
