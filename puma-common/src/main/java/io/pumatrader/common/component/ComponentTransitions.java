// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/component.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

import static io.pumatrader.common.component.ComponentState.DEGRADED;
import static io.pumatrader.common.component.ComponentState.DEGRADING;
import static io.pumatrader.common.component.ComponentState.DISPOSED;
import static io.pumatrader.common.component.ComponentState.DISPOSING;
import static io.pumatrader.common.component.ComponentState.FAULTED;
import static io.pumatrader.common.component.ComponentState.FAULTING;
import static io.pumatrader.common.component.ComponentState.PRE_INITIALIZED;
import static io.pumatrader.common.component.ComponentState.READY;
import static io.pumatrader.common.component.ComponentState.RESETTING;
import static io.pumatrader.common.component.ComponentState.RESUMING;
import static io.pumatrader.common.component.ComponentState.RUNNING;
import static io.pumatrader.common.component.ComponentState.STARTING;
import static io.pumatrader.common.component.ComponentState.STOPPED;
import static io.pumatrader.common.component.ComponentState.STOPPING;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** The lifecycle state machine: upstream's {@code ComponentState::transition} table as data. */
final class ComponentTransitions {

    private ComponentTransitions() {}

    private static final Map<ComponentState, Map<ComponentTrigger, ComponentState>> TABLE =
            build();

    private static Map<ComponentState, Map<ComponentTrigger, ComponentState>> build() {
        Map<ComponentState, Map<ComponentTrigger, ComponentState>> t =
                new EnumMap<>(ComponentState.class);
        // In upstream order.
        rule(t, PRE_INITIALIZED, ComponentTrigger.INITIALIZE, READY);
        rule(t, READY, ComponentTrigger.RESET, RESETTING);
        rule(t, READY, ComponentTrigger.START, STARTING);
        rule(t, READY, ComponentTrigger.DISPOSE, DISPOSING);
        rule(t, RESETTING, ComponentTrigger.RESET_COMPLETED, READY);
        rule(t, STARTING, ComponentTrigger.START_COMPLETED, RUNNING);
        rule(t, STARTING, ComponentTrigger.STOP, STOPPING);
        rule(t, STARTING, ComponentTrigger.FAULT, FAULTING);
        rule(t, RUNNING, ComponentTrigger.STOP, STOPPING);
        rule(t, RUNNING, ComponentTrigger.DEGRADE, DEGRADING);
        rule(t, RUNNING, ComponentTrigger.FAULT, FAULTING);
        rule(t, RESUMING, ComponentTrigger.STOP, STOPPING);
        rule(t, RESUMING, ComponentTrigger.RESUME_COMPLETED, RUNNING);
        rule(t, RESUMING, ComponentTrigger.FAULT, FAULTING);
        rule(t, STOPPING, ComponentTrigger.STOP_COMPLETED, STOPPED);
        rule(t, STOPPING, ComponentTrigger.DISPOSE, DISPOSING);
        rule(t, STOPPING, ComponentTrigger.FAULT, FAULTING);
        rule(t, STOPPED, ComponentTrigger.RESET, RESETTING);
        rule(t, STOPPED, ComponentTrigger.RESUME, RESUMING);
        rule(t, STOPPED, ComponentTrigger.DISPOSE, DISPOSING);
        rule(t, STOPPED, ComponentTrigger.FAULT, FAULTING);
        rule(t, DEGRADING, ComponentTrigger.DEGRADE_COMPLETED, DEGRADED);
        rule(t, DEGRADED, ComponentTrigger.RESUME, RESUMING);
        rule(t, DEGRADED, ComponentTrigger.STOP, STOPPING);
        rule(t, DEGRADED, ComponentTrigger.FAULT, FAULTING);
        rule(t, DISPOSING, ComponentTrigger.DISPOSE_COMPLETED, DISPOSED);
        rule(t, DISPOSING, ComponentTrigger.FAULT, FAULTING);
        rule(t, FAULTING, ComponentTrigger.DISPOSE, DISPOSING);
        rule(t, FAULTING, ComponentTrigger.FAULT_COMPLETED, FAULTED);
        t.replaceAll((state, rules) -> Collections.unmodifiableMap(rules));
        return Collections.unmodifiableMap(t);
    }

    private static void rule(Map<ComponentState, Map<ComponentTrigger, ComponentState>> t,
            ComponentState from, ComponentTrigger trigger, ComponentState to) {
        Map<ComponentTrigger, ComponentState> rules =
                t.computeIfAbsent(from, s -> new EnumMap<>(ComponentTrigger.class));
        ComponentState previous = rules.put(trigger, to);
        if (previous != null) {
            throw new IllegalStateException("Duplicate rule " + from + " -> " + trigger);
        }
    }

    static ComponentState next(ComponentState state, ComponentTrigger trigger) {
        Map<ComponentTrigger, ComponentState> rules = TABLE.get(state);
        ComponentState next = rules == null ? null : rules.get(trigger);
        if (next == null) {
            throw new IllegalStateException("Invalid state trigger " + state + " -> " + trigger);
        }
        return next;
    }

    /** The number of rules, for the tests. */
    static int size() {
        int size = 0;
        for (Map<ComponentTrigger, ComponentState> rules : TABLE.values()) {
            size += rules.size();
        }
        return size;
    }
}
