// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/params.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class ParamsTest {

    private static Params testParams() {
        return Params.builder()
                .put("u64_val", 42)
                .put("i64_val", -100)
                .put("usize_val", 5)
                .put("str_val", "hello")
                .put("bool_val", true)
                .put("f64_val", ParamValue.of(2.5))
                .build();
    }

    @Test
    void paramsGetters() {
        var params = testParams();

        assertThat(params.getUnsignedLong("u64_val")).isEqualTo(OptionalLong.of(42));
        assertThat(params.getLong("i64_val")).isEqualTo(OptionalLong.of(-100));
        assertThat(params.getUnsignedLong("usize_val")).isEqualTo(OptionalLong.of(5));
        assertThat(params.getString("str_val")).isEqualTo(Optional.of("hello"));
        assertThat(params.getBoolean("bool_val")).isEqualTo(Optional.of(true));
        assertThat(params.getDouble("f64_val")).isEqualTo(OptionalDouble.of(2.5));
        assertThat(params.getUnsignedLong("missing")).isEmpty();
        assertThat(params.getLong("missing")).isEmpty();
        assertThat(params.getString("missing")).isEmpty();
        assertThat(params.getBoolean("missing")).isEmpty();
        assertThat(params.getDouble("missing")).isEmpty();
        assertThat(params.getUnsignedLong("str_val")).isEmpty();
        assertThat(params.getString("u64_val")).isEmpty();
        // As serde_json: a negative integer is no u64, and an integer reads as an f64.
        assertThat(params.getUnsignedLong("i64_val")).isEmpty();
        assertThat(params.getDouble("i64_val")).isEqualTo(OptionalDouble.of(-100.0));
        assertThat(params.getLong("f64_val")).isEmpty();
    }

    @Test
    void paramsSharedReadsAndSerialization() {
        var original = testParams();
        var copy = Params.copyOf(original.asMap());

        assertThat(copy).isEqualTo(original).hasSameHashCodeAs(original);
        assertThat(copy).hasToString(original.toString());
        assertThat(copy.size()).isEqualTo(6);
        assertThat(copy.isEmpty()).isFalse();
        assertThat(copy.containsKey("str_val")).isTrue();
        assertThat(copy.containsKey("missing")).isFalse();
        assertThat(copy.getString("str_val")).contains("hello");
        assertThat(copy.keys()).containsExactlyElementsOf(original.keys());
        assertThat(copy.keys().reversed())
                .containsExactly("f64_val", "bool_val", "str_val", "usize_val", "i64_val",
                        "u64_val");
    }

    @Test
    void paramsDerivationPreservesOriginalAndSharedValues() {
        var event = ParamValue.of(Params.builder()
                .put("markets", ParamValue.of(ParamValue.of("first"), ParamValue.of("second")))
                .put("unknown", ParamValue.of(Params.of("count", ParamValue.of(7))))
                .build());
        var original = Params.builder().put("event", event).put("closed", false).build();
        var derived = original.with("closed", ParamValue.of(true));
        var modified = original.with("event", ParamValue.of(Params.of("markets",
                ParamValue.of(ParamValue.of("changed"), ParamValue.of("second")))));

        assertThat(original.getBoolean("closed")).contains(false);
        assertThat(derived.getBoolean("closed")).contains(true);
        assertThat(original.get("event")).isEqualTo(event);
        assertThat(derived.get("event")).isSameAs(event);
        assertThat(firstMarket(modified)).isEqualTo(ParamValue.of("changed"));
        assertThat(firstMarket(original)).isEqualTo(ParamValue.of("first"));
        assertThat(firstMarket(derived)).isEqualTo(ParamValue.of("first"));
        // A replaced key keeps its position.
        assertThat(derived.keys()).containsExactly("event", "closed");
    }

    private static ParamValue firstMarket(Params params) {
        var event = (ParamValue.Obj) params.get("event");
        var markets = (ParamValue.Array) event.value().get("markets");
        return markets.values().getFirst();
    }

    @Test
    void paramsEmptyAndOrderIndependentEquality() {
        var first = Params.builder()
                .put("z", ParamValue.NULL)
                .put("a", ParamValue.of(ParamValue.of(1), ParamValue.of(Params.of("nested",
                        ParamValue.of(true)))))
                .build();
        var reverse = Params.builder().put("a", first.get("a")).put("z", first.get("z")).build();
        var empty = Params.copyOf(java.util.Map.of());

        assertThat(first).isEqualTo(reverse).hasSameHashCodeAs(reverse);
        assertThat(first.keys()).containsExactly("z", "a");
        assertThat(first).hasToString("Params({\"z\": null, \"a\": [1, {\"nested\": true}]})");
        assertThat(empty).isEqualTo(Params.empty());
        assertThat(empty.isEmpty()).isTrue();
        assertThat(empty.size()).isZero();
        assertThat(empty.get("missing")).isNull();
        assertThat(empty.keys()).isEmpty();
        assertThat(empty).hasToString("Params({})");
    }

    @Test
    void arraysAreCopied() {
        var elements = new java.util.ArrayList<ParamValue>(List.of(ParamValue.of(1)));
        var array = new ParamValue.Array(elements);
        elements.add(ParamValue.of(2));
        assertThat(array.values()).containsExactly(ParamValue.of(1));
    }
}
