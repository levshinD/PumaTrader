// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.common.msgbus;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Replays the cases {@code oracle/msgbus_cases.py} ran through NautilusTrader's message bus:
 * whether a pattern receives a topic, and which handlers each publish of a subscribe,
 * unsubscribe and publish script reaches, in order. The script's docstring describes the rows.
 */
class MessageBusOracleTest {

    private static final String RESOURCE = "/oracle/msgbus-cases.tsv";

    static Stream<Arguments> rows() throws IOException {
        try (InputStream in = Objects.requireNonNull(
                MessageBusOracleTest.class.getResourceAsStream(RESOURCE), RESOURCE);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().map(line -> line.split("\t", -1))
                    .map(row -> Arguments.of(row[0], row[1], row[2])).toList().stream();
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("rows")
    void matchesTheOracle(String kind, String input, String expected) {
        String actual = switch (kind) {
            case "match" -> match(input);
            case "script" -> script(input);
            default -> throw new IllegalArgumentException(kind);
        };
        assertThat(actual).isEqualTo(expected);
    }

    private static String match(String input) {
        String[] parts = input.split("\\|", -1);
        MessageBus bus = Fixtures.bus();
        List<Object> received = new ArrayList<>();
        bus.subscribe(Pattern.of(parts[1]), Handler.of("h", received::add));
        bus.publish(Topic.of(parts[0]), "m");
        return String.valueOf(!received.isEmpty());
    }

    private static String script(String input) {
        MessageBus bus = Fixtures.bus();
        List<String> received = new ArrayList<>();
        List<String> groups = new ArrayList<>();
        for (String op : input.split(";", -1)) {
            String[] parts = op.split(":", -1);
            switch (parts[0]) {
                case "sub" -> bus.subscribe(Pattern.of(parts[1]), Handler.of(parts[2],
                        m -> received.add(parts[2])), Integer.parseInt(parts[3]));
                case "unsub" -> bus.unsubscribe(Pattern.of(parts[1]),
                        Handler.of(parts[2], m -> { }));
                case "pub" -> {
                    received.clear();
                    bus.publish(Topic.of(parts[1]), "m");
                    groups.add(String.join(",", received));
                }
                default -> throw new IllegalArgumentException(op);
            }
        }
        return String.join(";", groups);
    }
}
