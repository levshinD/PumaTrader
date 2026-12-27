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

/** A trigger of a component's lifecycle ({@code ComponentTrigger}). */
public enum ComponentTrigger {
    /** Initializes the component. */
    INITIALIZE,
    /** Begins starting. */
    START,
    /** Completes starting. */
    START_COMPLETED,
    /** Begins stopping. */
    STOP,
    /** Completes stopping. */
    STOP_COMPLETED,
    /** Begins resuming. */
    RESUME,
    /** Completes resuming. */
    RESUME_COMPLETED,
    /** Begins resetting. */
    RESET,
    /** Completes resetting. */
    RESET_COMPLETED,
    /** Begins disposing. */
    DISPOSE,
    /** Completes disposing. */
    DISPOSE_COMPLETED,
    /** Begins degrading. */
    DEGRADE,
    /** Completes degrading. */
    DEGRADE_COMPLETED,
    /** Begins faulting. */
    FAULT,
    /** Completes faulting. */
    FAULT_COMPLETED
}
