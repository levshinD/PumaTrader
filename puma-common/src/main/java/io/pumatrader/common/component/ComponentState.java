// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

/** The state of a component's lifecycle ({@code ComponentState}). */
public enum ComponentState {
    /** Instantiated but not yet ready. */
    PRE_INITIALIZED,
    /** Ready to start. */
    READY,
    /** Running its start hook. */
    STARTING,
    /** Running. */
    RUNNING,
    /** Running its stop hook. */
    STOPPING,
    /** Stopped. */
    STOPPED,
    /** Running its resume hook. */
    RESUMING,
    /** Running its reset hook. */
    RESETTING,
    /** Running its dispose hook. */
    DISPOSING,
    /** Disposed: terminal. */
    DISPOSED,
    /** Running its degrade hook. */
    DEGRADING,
    /** Running with reduced function. */
    DEGRADED,
    /** Running its fault hook. */
    FAULTING,
    /** Faulted. */
    FAULTED;

    /**
     * The state {@code trigger} leads to ({@code ComponentState::transition}).
     *
     * @throws IllegalStateException with upstream's message if the table has no such rule
     */
    public ComponentState transition(ComponentTrigger trigger) {
        return ComponentTransitions.next(this, trigger);
    }
}
