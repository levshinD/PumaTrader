// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/common/src/msgbus/typed_endpoints.rs @ 3bc9d273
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
 * Upstream's {@code typed_endpoints.rs} tests. Java sends by reference, so the owned-message
 * ({@code IntoEndpointMap}) tests read as plain sends; the missing-endpoint log line waits for
 * logging (step 6), and here the send is simply dropped.
 */
class EndpointMapTest {

    private static Endpoint e(String value) {
        return Endpoint.of(value);
    }

    @Test
    void sendToMissingEndpointIsDropped() {
        EndpointMap<Integer> endpoints = new EndpointMap<>();
        List<Integer> received = new ArrayList<>();
        endpoints.register(e("Registered.endpoint"), Handler.of("h", received::add));

        endpoints.send(e("Registered.endpoint"), 17);
        endpoints.send(e("Missing.borrowed"), 41);

        assertThat(received).containsExactly(17);
    }

    @Test
    void registerAndSend() {
        EndpointMap<String> endpoints = new EndpointMap<>();
        List<String> received = new ArrayList<>();
        endpoints.register(e("DataEngine.execute"), Handler.of("h", received::add));

        endpoints.send(e("DataEngine.execute"), "command1");
        endpoints.send(e("DataEngine.execute"), "command2");

        assertThat(received).containsExactly("command1", "command2");
    }

    @Test
    void deregister() {
        EndpointMap<Integer> endpoints = new EndpointMap<>();
        List<Integer> received = new ArrayList<>();
        endpoints.register(e("Test.endpoint"), Handler.of("h", received::add));
        assertThat(endpoints.isRegistered(e("Test.endpoint"))).isTrue();

        endpoints.deregister(e("Test.endpoint"));
        endpoints.send(e("Test.endpoint"), 42);

        assertThat(endpoints.isRegistered(e("Test.endpoint"))).isFalse();
        assertThat(received).isEmpty();
    }

    @Test
    void trySend() {
        EndpointMap<String> endpoints = new EndpointMap<>();
        List<String> received = new ArrayList<>();
        endpoints.register(e("Registered.endpoint"), Handler.of("h", received::add));

        assertThat(endpoints.trySend(e("Registered.endpoint"), "test")).isTrue();
        assertThat(endpoints.trySend(e("Unregistered.endpoint"), "recovered")).isFalse();
        assertThat(received).containsExactly("test");
    }

    @Test
    void registerReplacesHandler() {
        EndpointMap<Integer> endpoints = new EndpointMap<>();
        List<String> received = new ArrayList<>();
        endpoints.register(e("Test.endpoint"), Handler.of("first", m -> received.add("first")));
        endpoints.register(e("Test.endpoint"), Handler.of("second", m -> received.add("second")));

        endpoints.send(e("Test.endpoint"), 1);

        assertThat(received).containsExactly("second");
        assertThat(endpoints.size()).isEqualTo(1);
    }

    @Test
    void tracksRegisteredEndpoints() {
        EndpointMap<Integer> endpoints = new EndpointMap<>();
        assertThat(endpoints.size()).isZero();
        assertThat(endpoints.isEmpty()).isTrue();
        assertThat(endpoints.endpoints()).isEmpty();
        assertThat(endpoints.get(e("First.endpoint"))).isNull();

        endpoints.register(e("First.endpoint"), Handler.of("first", m -> { }));
        endpoints.register(e("Second.endpoint"), Handler.of("second", m -> { }));

        assertThat(endpoints.size()).isEqualTo(2);
        assertThat(endpoints.isEmpty()).isFalse();
        assertThat(endpoints.endpoints()).containsExactly("First.endpoint", "Second.endpoint");
        assertThat(endpoints.get(e("First.endpoint")).id()).isEqualTo("first");
        endpoints.deregister(e("First.endpoint"));
        assertThat(endpoints.endpoints()).containsExactly("Second.endpoint");
        endpoints.clear();
        assertThat(endpoints.size()).isZero();
        assertThat(endpoints.get(e("Second.endpoint"))).isNull();
    }

    /** Re-registering moves nothing: the endpoint keeps its first registration's position. */
    @Test
    void replacementKeepsRegistrationOrder() {
        EndpointMap<Integer> endpoints = new EndpointMap<>();
        endpoints.register(e("A.endpoint"), Handler.of("a", m -> { }));
        endpoints.register(e("B.endpoint"), Handler.of("b", m -> { }));
        endpoints.register(e("A.endpoint"), Handler.of("a2", m -> { }));

        assertThat(endpoints.endpoints()).containsExactly("A.endpoint", "B.endpoint");
    }
}
