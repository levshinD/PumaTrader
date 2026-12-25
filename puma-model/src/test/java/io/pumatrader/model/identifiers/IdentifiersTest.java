// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/mod.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.function.Function;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.StringLength;
import org.junit.jupiter.api.Test;

/** The plain ASCII identifiers, and ordering shared by all. */
class IdentifiersTest {

    private static final List<Function<String, ?>> ASCII_IDS = List.of(ClientId::new,
            VenueOrderId::new, OrderListId::new, ComponentId::new, ExecAlgorithmId::new,
            ClientOrderId::new, Venue::new);

    @Test
    void asciiIdentifiersValidateAsUpstream() {
        for (Function<String, ?> create : ASCII_IDS) {
            assertThat(create.apply("O-20240101-001")).hasToString("O-20240101-001");
            assertThatThrownBy(() -> create.apply("")).hasMessage("invalid string for 'value', was empty");
            assertThatThrownBy(() -> create.apply("  ")).hasMessage(
                    "invalid string for 'value', was all whitespace");
            assertThatThrownBy(() -> create.apply("ID-é")).hasMessage(
                    "invalid string for 'value' contained a non-ASCII char, was 'ID-é'");
        }
    }

    @Test
    void clientOrderIdExternal() {
        assertThat(ClientOrderId.external()).hasToString("EXTERNAL");
        assertThat(ClientOrderId.external().isExternal()).isTrue();
        assertThat(new ClientOrderId("O-1").isExternal()).isFalse();
    }

    @Test
    void equalityUsesTheValue() {
        assertThat(new ClientOrderId("O-1")).isEqualTo(new ClientOrderId("O-1"));
        assertThat(new ClientOrderId("O-1").hashCode()).isEqualTo(new ClientOrderId("O-1").hashCode());
        assertThat(new ClientOrderId("O-1")).isNotEqualTo(new ClientOrderId("O-2"));
    }

    @Test
    void orderingIsByCodePointsAsRust() {
        // U+FF5E is above U+D83D (a surrogate) in code points but below it in UTF-16 units.
        assertThat(Identifiers.compare("\uFF5E", "\uD83D\uDE00")).isNegative();
        assertThat("\uFF5E".compareTo("\uD83D\uDE00")).isPositive();
        assertThat(Identifiers.compare("A", "AB")).isNegative();
        assertThat(Identifiers.compare("AB", "A")).isPositive();
        assertThat(Identifiers.compare("AB", "AB")).isZero();
        assertThat(new Symbol("ETH")).isGreaterThan(new Symbol("BTC"));
    }

    @Property
    void compareAgreesWithUtf8Bytes(@ForAll @StringLength(max = 8) String a,
            @ForAll @StringLength(max = 8) String b) {
        if (!isWellFormed(a) || !isWellFormed(b)) {
            return;
        }
        int expected = java.util.Arrays.compareUnsigned(
                a.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                b.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(Integer.signum(Identifiers.compare(a, b))).isEqualTo(Integer.signum(expected));
    }

    private static boolean isWellFormed(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1))) {
                    return false;
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }
}
