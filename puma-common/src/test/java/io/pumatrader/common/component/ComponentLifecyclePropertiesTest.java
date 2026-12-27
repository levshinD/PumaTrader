// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.component;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.statistics.Statistics;

/**
 * Random lifecycle calls, with hooks that fail at random, against a model of upstream's rules:
 * an invalid call changes nothing, a failing hook stops in the in-between state (or, for
 * dispose, in {@code FAULTED}), and subscriptions are released exactly when the rules say. A
 * component that reaches a terminal state is replaced by a fresh one, so runs keep exercising
 * the table.
 */
class ComponentLifecyclePropertiesTest {

    enum Op { INITIALIZE, START, STOP, RESUME, DEGRADE, FAULT, RESET, DISPOSE }

    record Step(Op op, boolean fail) {}

    @Provide
    Arbitrary<List<Step>> steps() {
        Arbitrary<Boolean> fail = Arbitraries.frequency(Tuple.of(1, true), Tuple.of(4, false));
        Arbitrary<Op> op = Arbitraries.frequency(Tuple.of(1, Op.INITIALIZE), Tuple.of(3, Op.START),
                Tuple.of(3, Op.STOP), Tuple.of(3, Op.RESUME), Tuple.of(2, Op.DEGRADE),
                Tuple.of(1, Op.FAULT), Tuple.of(2, Op.RESET), Tuple.of(1, Op.DISPOSE));
        return Combinators.combine(op, fail).as(Step::new)
                .list().ofMinSize(1).ofMaxSize(30);
    }

    @Property(tries = 500)
    void lifecycleFollowsTheRules(@ForAll("steps") List<Step> steps) {
        TestComponent component = new TestComponent("property");
        ComponentState state = ComponentState.READY;
        int releases = 0;

        for (Step step : steps) {
            if (state == ComponentState.DISPOSED || state == ComponentState.FAULTED) {
                // Terminal: no rule leaves it, so carry on with a fresh component.
                Statistics.label("terminal").collect(state);
                component = new TestComponent("property");
                state = ComponentState.READY;
                releases = 0;
            }
            component.hooksFail = step.fail();
            Expected expected = expect(state, step);
            boolean threw = false;
            try {
                run(component, step.op());
            } catch (IllegalStateException e) {
                threw = true;
            }
            boolean invalid = expected.throwsError() && expected.state() == state
                    && expected.releases() == 0 && !isValid(state, step.op());
            Statistics.label("call").collect(invalid ? "invalid transition"
                    : expected.throwsError() ? "hook failed" : "completed");
            state = expected.state();
            releases += expected.releases();
            assertThat(threw).as("%s from %s", step, state).isEqualTo(expected.throwsError());
            assertThat(component.state()).as("%s", step).isEqualTo(state);
            assertThat(component.releases).as("%s", step).isEqualTo(releases);
        }
    }

    record Expected(ComponentState state, int releases, boolean throwsError) {}

    private static Expected expect(ComponentState state, Step step) {
        ComponentTrigger begin = trigger(step.op());
        ComponentState between;
        try {
            between = state.transition(begin);
        } catch (IllegalStateException e) {
            return new Expected(state, 0, true);
        }
        boolean fail = step.fail();
        return switch (step.op()) {
            case INITIALIZE -> new Expected(between, 0, false);
            case START -> completed(between, ComponentTrigger.START_COMPLETED, fail);
            case STOP -> completed(between, ComponentTrigger.STOP_COMPLETED, fail);
            case RESUME -> completed(between, ComponentTrigger.RESUME_COMPLETED, fail);
            case DEGRADE -> completed(between, ComponentTrigger.DEGRADE_COMPLETED, fail);
            case FAULT -> fail ? new Expected(between, 1, true)
                    : new Expected(ComponentState.FAULTED, 1, false);
            case RESET -> fail ? new Expected(between, 0, true)
                    : new Expected(ComponentState.READY, 1, false);
            case DISPOSE -> fail ? new Expected(ComponentState.FAULTED, 0, true)
                    : new Expected(ComponentState.DISPOSED, 1, false);
        };
    }

    private static boolean isValid(ComponentState state, Op op) {
        try {
            state.transition(trigger(op));
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static Expected completed(ComponentState between, ComponentTrigger completion,
            boolean fail) {
        return fail ? new Expected(between, 0, true)
                : new Expected(between.transition(completion), 0, false);
    }

    private static ComponentTrigger trigger(Op op) {
        return switch (op) {
            case INITIALIZE -> ComponentTrigger.INITIALIZE;
            case START -> ComponentTrigger.START;
            case STOP -> ComponentTrigger.STOP;
            case RESUME -> ComponentTrigger.RESUME;
            case DEGRADE -> ComponentTrigger.DEGRADE;
            case FAULT -> ComponentTrigger.FAULT;
            case RESET -> ComponentTrigger.RESET;
            case DISPOSE -> ComponentTrigger.DISPOSE;
        };
    }

    private static void run(Component component, Op op) {
        switch (op) {
            case INITIALIZE -> component.initialize();
            case START -> component.start();
            case STOP -> component.stop();
            case RESUME -> component.resume();
            case DEGRADE -> component.degrade();
            case FAULT -> component.fault();
            case RESET -> component.reset();
            case DISPOSE -> component.dispose();
        }
    }
}
