// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_handler.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Upstream's {@code typed_handler.rs} tests. Generated IDs do not exist here, and the four
 * {@code Rc} delegation tests are Rust-only.
 */
class HandlerTest {

    @Test
    void handlerFromCallback() {
        List<String> received = new ArrayList<>();
        Handler<String> handler = Handler.of("test", received::add);

        handler.handle("hello");
        handler.handle("world");

        assertThat(received).containsExactly("hello", "world");
    }

    @Test
    void handlerWithCustomId() {
        assertThat(Handler.of("custom-id", (String s) -> { }).id()).isEqualTo("custom-id");
    }

    @Test
    void equalityAndHashByIdOnly() {
        Handler<String> first = Handler.of("same-id", s -> { });
        Handler<String> second = Handler.of("same-id", s -> { throw new AssertionError(); });
        Handler<String> other = Handler.of("other-id", s -> { });

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second).isNotEqualTo(other);
    }

    @Test
    void displayNamesTheId() {
        assertThat(Handler.of("debug-test", (String s) -> { }).toString()).contains("debug-test");
    }
}
