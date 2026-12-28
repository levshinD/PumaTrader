// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/uuid.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UUID4Test {

    @Test
    void parsesAndFormatsCanonicalForm() {
        String value = "2d89666b-1a1e-4a75-b193-4eb3b454c757";
        assertThat(UUID4.parse(value).toString()).isEqualTo(value);
        assertThat(UUID4.parse("2D89666B1A1E4A75B1934EB3B454C757").toString()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "6ba7b810-9dad-11d1-80b4-00c04fd430c8", // version 1
        "2d89666b-1a1e-4a75-7193-4eb3b454c757", // NCS variant
        "not-a-uuid", "", "2d89666b-1a1e-4a75-b193-4eb3b454c75g",
    })
    void rejectsInvalid(String value) {
        assertThatThrownBy(() -> UUID4.parse(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void randomIsVersion4AndDeterministicForASeed() {
        UUID4 a = UUID4.random(new SplittableRandom(42));
        UUID4 b = UUID4.random(new SplittableRandom(42));
        assertThat(a).isEqualTo(b);
        assertThat(a.toString().charAt(14)).isEqualTo('4');
        assertThat(a.toString().charAt(19)).isIn('8', '9', 'a', 'b');
        assertThat(UUID4.parse(a.toString())).isEqualTo(a);
    }

    // -- UuidSource (step 6c) ------------------------------------------------------------------

    @Test
    void uuidSourceWithTheSameSeedGivesTheSameIds() {
        UuidSource first = UuidSource.seeded(42);
        UuidSource second = UuidSource.seeded(42);
        UuidSource other = UuidSource.seeded(43);

        var a = java.util.stream.Stream.generate(first::next).limit(5).toList();
        var b = java.util.stream.Stream.generate(second::next).limit(5).toList();
        var c = java.util.stream.Stream.generate(other::next).limit(5).toList();

        assertThat(a).isEqualTo(b).doesNotHaveDuplicates();
        assertThat(c).doesNotContainAnyElementsOf(a);
        assertThat(a).allSatisfy(id -> assertThat(id.toString().charAt(14)).isEqualTo('4'));
    }
}
