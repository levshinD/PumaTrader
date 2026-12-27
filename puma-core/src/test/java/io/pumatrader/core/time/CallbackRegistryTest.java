// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/clock/tests.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core.time;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.UUID4;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Upstream's callback revocation tests in {@code clock/tests.rs}. */
class CallbackRegistryTest {

    private static final EventIds IDS = new EventIds(3);

    private static TimeEvent event(String name) {
        return new TimeEvent(name, IDS.next(), 10, 11);
    }

    /** {@code test_callback_revocation_preserves_other_scope_and_new_registration}. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void revocationPreservesOtherScopeAndNewRegistration(boolean named) {
        AtomicInteger defaultCalls = new AtomicInteger();
        AtomicInteger namedCalls = new AtomicInteger();
        CallbackRegistry registry = new CallbackRegistry();
        registry.registerDefaultHandler(e -> defaultCalls.incrementAndGet());
        registry.registerCallback("named", e -> namedCalls.incrementAndGet());
        TimeEventHandler oldDefault = registry.handler(event("default"));
        TimeEventHandler oldNamed = registry.handler(event("named"));

        if (named) {
            registry.clear();
        } else {
            registry.cancelDefaultHandler();
        }
        oldDefault.run();
        oldNamed.run();

        assertThat(defaultCalls).hasValue(named ? 1 : 0);
        assertThat(namedCalls).hasValue(named ? 0 : 1);
        if (named) {
            registry.registerCallback("named", e -> namedCalls.incrementAndGet());
        } else {
            registry.registerDefaultHandler(e -> defaultCalls.incrementAndGet());
        }
        registry.handler(event("named")).run();
        registry.handler(event("default")).run();
        assertThat(defaultCalls).hasValue(1 + (named ? 1 : 0));
        assertThat(namedCalls).hasValue(1 + (named ? 0 : 1));
    }

    /** {@code test_replaced_callbacks_remain_queued_until_scope_revocation}. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replacedCallbacksRemainQueuedUntilScopeRevocation(boolean named) {
        AtomicInteger calls = new AtomicInteger();
        CallbackRegistry registry = new CallbackRegistry();
        List<TimeEventHandler> handlers = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            TimeEventCallback callback = e -> calls.incrementAndGet();
            if (named) {
                registry.registerCallback("replaced", callback);
            } else {
                registry.registerDefaultHandler(callback);
            }
            handlers.add(registry.handler(new TimeEvent("replaced", UUID4.random(
                    new java.util.SplittableRandom(i)), 20, 21)));
        }
        handlers.forEach(TimeEventHandler::run);
        assertThat(calls).hasValue(2);

        if (named) {
            registry.clear();
        } else {
            registry.cancelDefaultHandler();
        }
        handlers.forEach(TimeEventHandler::run);

        assertThat(calls).hasValue(2);
    }
}
