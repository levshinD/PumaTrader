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

import io.pumatrader.model.identifiers.ComponentId;
import org.jspecify.annotations.Nullable;

/**
 * Upstream's test component: hooks that fail on demand, a hook that "panics" (throws an
 * {@link Error}), a count of released subscriptions, and an optional action run inside
 * {@code onStart} for reentrancy tests. It starts {@code READY}, as upstream's does.
 */
class TestComponent extends ComponentBase {

    boolean hooksFail;
    boolean panic;
    int releases;
    @Nullable Runnable onStartAction;

    TestComponent(String name) {
        this(name, true);
    }

    TestComponent(String name, boolean initialized) {
        super(new ComponentId(name));
        if (initialized) {
            initialize();
        }
    }

    private void maybeFail(String hook) {
        if (hooksFail) {
            throw new IllegalStateException(hook + " failed");
        }
    }

    @Override
    protected void onStart() {
        if (panic) {
            throw new AssertionError("Intentional panic for testing");
        }
        Runnable action = onStartAction;
        if (action != null) {
            action.run();
        }
        maybeFail("on_start");
    }

    @Override
    protected void onStop() {
        maybeFail("on_stop");
    }

    @Override
    protected void onResume() {
        maybeFail("on_resume");
    }

    @Override
    protected void onReset() {
        maybeFail("on_reset");
    }

    @Override
    protected void onDispose() {
        maybeFail("on_dispose");
    }

    @Override
    protected void onFault() {
        maybeFail("on_fault");
    }

    @Override
    protected void onDegrade() {
        maybeFail("on_degrade");
    }

    @Override
    public void releaseSubscriptions() {
        releases++;
    }
}
