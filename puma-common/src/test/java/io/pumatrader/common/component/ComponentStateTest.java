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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The transition table: upstream's {@code test_transition_*} cases, written out here. */
class ComponentStateTest {

    /** Upstream's 29 rules, independent of the table under test. */
    private static final Object[][] RULES = {
        {PRE_INITIALIZED, ComponentTrigger.INITIALIZE, READY},
        {READY, ComponentTrigger.RESET, RESETTING},
        {READY, ComponentTrigger.START, STARTING},
        {READY, ComponentTrigger.DISPOSE, DISPOSING},
        {RESETTING, ComponentTrigger.RESET_COMPLETED, READY},
        {STARTING, ComponentTrigger.START_COMPLETED, RUNNING},
        {STARTING, ComponentTrigger.STOP, STOPPING},
        {STARTING, ComponentTrigger.FAULT, FAULTING},
        {RUNNING, ComponentTrigger.STOP, STOPPING},
        {RUNNING, ComponentTrigger.DEGRADE, DEGRADING},
        {RUNNING, ComponentTrigger.FAULT, FAULTING},
        {RESUMING, ComponentTrigger.STOP, STOPPING},
        {RESUMING, ComponentTrigger.RESUME_COMPLETED, RUNNING},
        {RESUMING, ComponentTrigger.FAULT, FAULTING},
        {STOPPING, ComponentTrigger.STOP_COMPLETED, STOPPED},
        {STOPPING, ComponentTrigger.DISPOSE, DISPOSING},
        {STOPPING, ComponentTrigger.FAULT, FAULTING},
        {STOPPED, ComponentTrigger.RESET, RESETTING},
        {STOPPED, ComponentTrigger.RESUME, RESUMING},
        {STOPPED, ComponentTrigger.DISPOSE, DISPOSING},
        {STOPPED, ComponentTrigger.FAULT, FAULTING},
        {DEGRADING, ComponentTrigger.DEGRADE_COMPLETED, DEGRADED},
        {DEGRADED, ComponentTrigger.RESUME, RESUMING},
        {DEGRADED, ComponentTrigger.STOP, STOPPING},
        {DEGRADED, ComponentTrigger.FAULT, FAULTING},
        {DISPOSING, ComponentTrigger.DISPOSE_COMPLETED, DISPOSED},
        {DISPOSING, ComponentTrigger.FAULT, FAULTING},
        {FAULTING, ComponentTrigger.DISPOSE, DISPOSING},
        {FAULTING, ComponentTrigger.FAULT_COMPLETED, FAULTED},
    };

    static Stream<Arguments> validTransitions() {
        return Stream.of(RULES).map(Arguments::of);
    }

    /** Every pair not in {@link #RULES}: upstream lists some; all are checked here. */
    static Stream<Arguments> invalidTransitions() {
        List<Arguments> invalid = new ArrayList<>();
        for (ComponentState state : ComponentState.values()) {
            for (ComponentTrigger trigger : ComponentTrigger.values()) {
                boolean listed = Stream.of(RULES)
                        .anyMatch(rule -> rule[0] == state && rule[1] == trigger);
                if (!listed) {
                    invalid.add(Arguments.of(state, trigger));
                }
            }
        }
        return invalid.stream();
    }

    @ParameterizedTest
    @MethodSource("validTransitions")
    void transitionAcceptsValidTrigger(ComponentState state, ComponentTrigger trigger,
            ComponentState expected) {
        assertThat(state.transition(trigger)).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("invalidTransitions")
    void transitionRejectsInvalidTrigger(ComponentState state, ComponentTrigger trigger) {
        assertThatThrownBy(() -> state.transition(trigger))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Invalid state trigger " + state + " -> " + trigger);
    }

    @Test
    void tableHasUpstreamsTwentyNineRules() {
        assertThat(ComponentTransitions.size()).isEqualTo(29);
        assertThat(invalidTransitions().count()).isEqualTo(14 * 15 - 29);
    }

    @Test
    void namesMatchUpstreamsDisplay() {
        assertThat(PRE_INITIALIZED).hasToString("PRE_INITIALIZED");
        assertThat(ComponentTrigger.START_COMPLETED).hasToString("START_COMPLETED");
        assertThat(ComponentState.values()).hasSize(14);
        assertThat(ComponentTrigger.values()).hasSize(15);
    }
}
