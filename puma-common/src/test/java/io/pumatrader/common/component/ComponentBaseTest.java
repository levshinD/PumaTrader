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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.pumatrader.common.cache.Cache;
import io.pumatrader.common.logging.LogLevel;
import io.pumatrader.common.logging.LogLine;
import io.pumatrader.common.logging.RecordingLogSink;
import io.pumatrader.common.msgbus.MessageBus;
import io.pumatrader.core.UUID4;
import io.pumatrader.core.UuidSource;
import io.pumatrader.core.time.TestClock;
import io.pumatrader.model.identifiers.ComponentId;
import io.pumatrader.model.identifiers.TraderId;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ComponentBaseTest {

    private static final TraderId TRADER = new TraderId("TRADER-001");

    private final TestClock clock = new TestClock(1);
    private final RecordingLogSink sink = new RecordingLogSink();

    private void register(ComponentBase component) {
        component.register(TRADER, clock, new Cache(),
                new MessageBus(TRADER, UUID4.parse("00000000-0000-4000-8000-000000000001")),
                UuidSource.seeded(1), sink);
    }

    // -- Predicates ------------------------------------------------------------------------------

    @Test
    void statePredicatesMatchTheCurrentState() {
        TestComponent component = new TestComponent("predicates");
        assertThat(component.isReady()).isTrue();
        assertThat(component.notRunning()).isTrue();

        component.start();
        assertThat(component.isRunning()).isTrue();
        assertThat(component.notRunning()).isFalse();
        assertThat(component.isReady()).isFalse();

        component.stop();
        assertThat(component.isStopped()).isTrue();
        assertThat(component.isRunning()).isFalse();

        component.resume();
        component.degrade();
        assertThat(component.isDegraded()).isTrue();
        assertThat(component.isStopped()).isFalse();

        component.fault();
        assertThat(component.isFaulted()).isTrue();
        assertThat(component.isDegraded()).isFalse();
        assertThat(component.isDisposed()).isFalse();
    }

    @Test
    void isDisposedOnlyAfterDisposal() {
        TestComponent component = new TestComponent("disposable");
        assertThat(component.isDisposed()).isFalse();

        component.dispose();

        assertThat(component.isDisposed()).isTrue();
        assertThat(component.isReady()).isFalse();
        assertThat(component.isFaulted()).isFalse();
    }

    @Test
    void initializeAdvancesFromPreInitialized() {
        TestComponent component = new TestComponent("initializing", false);
        assertThat(component.state()).isEqualTo(ComponentState.PRE_INITIALIZED);

        component.initialize();

        assertThat(component.state()).isEqualTo(ComponentState.READY);
    }

    @Test
    void anInvalidLifecycleCallChangesNothing() {
        TestComponent component = new TestComponent("invalid");

        assertThatThrownBy(component::stop).isInstanceOf(IllegalStateException.class)
                .hasMessage("Invalid state trigger READY -> STOP");
        assertThat(component.state()).isEqualTo(ComponentState.READY);
        assertThat(component.releases).isZero();
    }

    /** Added: a base class can put off a stop, and finish it later. */
    @Test
    void aDeferredStopChangesNothing() {
        var asked = new AtomicInteger();
        var component = new ComponentBase(new ComponentId("deferring")) {
            @Override
            protected boolean defersStop() {
                return asked.incrementAndGet() == 1;
            }
        };
        component.initialize();
        component.start();

        component.stop();
        assertThat(component.state()).isEqualTo(ComponentState.RUNNING);

        component.stop();
        assertThat(component.state()).isEqualTo(ComponentState.STOPPED);
    }

    // -- Hooks that fail -------------------------------------------------------------------------

    @Test
    void degradeHaltsTransitionWhenOnDegradeFails() {
        TestComponent component = new TestComponent("failing-degrade");
        component.start();
        component.hooksFail = true;

        assertThatThrownBy(component::degrade).hasMessage("on_degrade failed");
        assertThat(component.state()).isEqualTo(ComponentState.DEGRADING);
    }

    @Test
    void startHaltsTransitionWhenOnStartFails() {
        TestComponent component = new TestComponent("failing-start");
        component.hooksFail = true;

        assertThatThrownBy(component::start).hasMessage("on_start failed");
        assertThat(component.state()).isEqualTo(ComponentState.STARTING);
    }

    @Test
    void stopHaltsTransitionWhenOnStopFails() {
        TestComponent component = new TestComponent("failing-stop");
        component.start();
        component.hooksFail = true;

        assertThatThrownBy(component::stop).hasMessage("on_stop failed");
        assertThat(component.state()).isEqualTo(ComponentState.STOPPING);
    }

    @Test
    void resumeHaltsTransitionWhenOnResumeFails() {
        TestComponent component = new TestComponent("failing-resume");
        component.start();
        component.stop();
        component.hooksFail = true;

        assertThatThrownBy(component::resume).hasMessage("on_resume failed");
        assertThat(component.state()).isEqualTo(ComponentState.RESUMING);
    }

    @Test
    void resetRetainsSubscriptionsWhenOnResetFails() {
        TestComponent component = new TestComponent("failing-reset");
        component.hooksFail = true;

        assertThatThrownBy(component::reset).hasMessage("on_reset failed");
        assertThat(component.state()).isEqualTo(ComponentState.RESETTING);
        assertThat(component.releases).isZero();
    }

    @Test
    void resetReleasesSubscriptionsOnSuccess() {
        TestComponent component = new TestComponent("resetting");

        component.reset();

        assertThat(component.state()).isEqualTo(ComponentState.READY);
        assertThat(component.releases).isEqualTo(1);
    }

    @Test
    void disposeFaultsAndRetainsSubscriptionsWhenOnDisposeFails() {
        TestComponent component = new TestComponent("failing-dispose");
        component.hooksFail = true;

        assertThatThrownBy(component::dispose).hasMessage("on_dispose failed");
        assertThat(component.state()).isEqualTo(ComponentState.FAULTED);
        assertThat(component.releases).isZero();
    }

    @Test
    void disposeReleasesSubscriptionsOnSuccess() {
        TestComponent component = new TestComponent("disposing");

        component.dispose();

        assertThat(component.state()).isEqualTo(ComponentState.DISPOSED);
        assertThat(component.releases).isEqualTo(1);
    }

    @Test
    void faultReleasesSubscriptionsEvenWhenOnFaultFails() {
        TestComponent component = new TestComponent("failing-fault");
        component.start();
        component.hooksFail = true;

        assertThatThrownBy(component::fault).hasMessage("on_fault failed");
        assertThat(component.state()).isEqualTo(ComponentState.FAULTING);
        assertThat(component.releases).isEqualTo(1);
    }

    @Test
    void faultReleasesSubscriptionsOnSuccess() {
        TestComponent component = new TestComponent("faulting");
        component.start();

        component.fault();

        assertThat(component.state()).isEqualTo(ComponentState.FAULTED);
        assertThat(component.releases).isEqualTo(1);
    }

    /**
     * Upstream's {@code test_lifecycle_error_returns_without_logging}: the hook's error comes back,
     * the state and release count follow the rules, and the lifecycle logs nothing at error level
     * (upstream also checks that no shutdown-on-error trigger fired, which Java does not have).
     */
    @ParameterizedTest
    @CsvSource({
        "start, READY, STARTING, 0",
        "stop, RUNNING, STOPPING, 0",
        "resume, STOPPED, RESUMING, 0",
        "degrade, RUNNING, DEGRADING, 0",
        "fault, RUNNING, FAULTING, 1",
        "reset, READY, RESETTING, 0",
        "dispose, READY, FAULTED, 0",
    })
    void lifecycleErrorReturnsWithoutLogging(String method, ComponentState initial,
            ComponentState expected, int releases) {
        TestComponent component = new TestComponent("failing-hook");
        register(component);
        if (initial == ComponentState.RUNNING || initial == ComponentState.STOPPED) {
            component.start();
        }
        if (initial == ComponentState.STOPPED) {
            component.stop();
        }
        component.hooksFail = true;
        sink.clear();

        Runnable call = switch (method) {
            case "start" -> component::start;
            case "stop" -> component::stop;
            case "resume" -> component::resume;
            case "degrade" -> component::degrade;
            case "fault" -> component::fault;
            case "reset" -> component::reset;
            case "dispose" -> component::dispose;
            default -> throw new IllegalArgumentException(method);
        };

        assertThatThrownBy(call::run).hasMessage("on_" + method + " failed");
        assertThat(component.state()).isEqualTo(expected);
        assertThat(component.releases).isEqualTo(releases);
        assertThat(sink.at(LogLevel.ERROR)).isEmpty();
    }

    /** A Rust panic in a hook unwinds without a transition; a Java {@link Error} does the same. */
    @Test
    void anErrorInAHookLeavesTheInBetweenState() {
        TestComponent component = new TestComponent("panicking");
        component.panic = true;

        assertThatThrownBy(component::start).isInstanceOf(AssertionError.class)
                .hasMessage("Intentional panic for testing");
        assertThat(component.state()).isEqualTo(ComponentState.STARTING);
    }

    @Test
    void anErrorInTheDisposeHookDoesNotFault() {
        ComponentBase component = new ComponentBase(new io.pumatrader.model.identifiers.ComponentId(
                "panicking-dispose")) {
            @Override
            protected void onDispose() {
                throw new AssertionError("panic");
            }
        };
        component.initialize();

        assertThatThrownBy(component::dispose).isInstanceOf(AssertionError.class);
        assertThat(component.state()).isEqualTo(ComponentState.DISPOSING);
    }

    // -- Registration and logging ----------------------------------------------------------------

    @Test
    void registerProvidesTheTraderClockAndLogger() {
        TestComponent component = new TestComponent("registered");
        assertThat(component.isRegistered()).isFalse();
        clock.setTime(1_650_000_000_000_000_000L);

        register(component);

        assertThat(component.isRegistered()).isTrue();
        assertThat(component.traderId()).isEqualTo(TRADER);
        assertThat(component.clock()).isSameAs(clock);
        assertThat(sink.lines()).containsExactly(new LogLine(1_650_000_000_000_000_000L,
                LogLevel.DEBUG, TRADER, "registered", "Registered registered with trader "
                        + "TRADER-001"));
    }

    @Test
    void registerRefusesASecondRegistration() {
        TestComponent component = new TestComponent("twice");
        register(component);

        assertThatThrownBy(() -> register(component)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Component twice already registered with trader TRADER-001");
    }

    @Test
    void anUnregisteredComponentHasNoResources() {
        TestComponent component = new TestComponent("unregistered");

        assertThatThrownBy(component::clock).isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot access the clock: component unregistered is not registered");
        assertThatThrownBy(component::cache)
                .hasMessage("Cannot access the cache: component unregistered is not registered");
        assertThatThrownBy(component::msgbus).hasMessage(
                "Cannot access the message bus: component unregistered is not registered");
        assertThatThrownBy(component::log)
                .hasMessage("Cannot access the logger: component unregistered is not registered");
    }

    @Test
    void defaultHooksWarnThatTheyWereNotOverriddenWithTheClocksTime() {
        ComponentBase component = new ComponentBase(
                new io.pumatrader.model.identifiers.ComponentId("plain")) {};
        component.initialize();
        register(component);
        sink.clear();
        clock.setTime(5_000);

        component.start();
        component.stop();
        component.resume();
        component.stop();
        component.reset();
        component.dispose();

        assertThat(sink.lines()).extracting(LogLine::message).containsExactly(
                "The `on_start` handler was called when not overridden, it's expected that any "
                        + "actions required when stopping the component occur here, such as "
                        + "unsubscribing from data",
                "The `on_stop` handler was called when not overridden, it's expected that any "
                        + "actions required when stopping the component occur here, such as "
                        + "unsubscribing from data",
                "The `on_resume` handler was called when not overridden, it's expected that any "
                        + "actions required when resuming the component following a stop occur "
                        + "here",
                "The `on_stop` handler was called when not overridden, it's expected that any "
                        + "actions required when stopping the component occur here, such as "
                        + "unsubscribing from data",
                "The `on_reset` handler was called when not overridden, it's expected that any "
                        + "actions required when resetting the component occur here, such as "
                        + "resetting indicators and other state");
        assertThat(sink.lines()).allSatisfy(line -> {
            assertThat(line.level()).isEqualTo(LogLevel.WARN);
            assertThat(line.timestampNs()).isEqualTo(5_000);
        });
        assertThat(component.isDisposed()).isTrue();
    }
}
