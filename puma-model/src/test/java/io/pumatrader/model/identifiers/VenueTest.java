// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/venue.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class VenueTest {

    @Test
    void stringForm() {
        assertThat(new Venue("BINANCE")).hasToString("BINANCE");
        assertThat(new Venue("DERIBIT").value()).isEqualTo("DERIBIT");
    }

    @Test
    void validation() {
        assertThatThrownBy(() -> new Venue("")).hasMessage("invalid string for 'value', was empty");
        assertThatThrownBy(() -> new Venue("BINANCÉ")).hasMessage(
                "invalid string for 'value' contained a non-ASCII char, was 'BINANCÉ'");
    }

    @Test
    void synthetic() {
        assertThat(Venue.synthetic()).hasToString("SYNTH");
        assertThat(Venue.synthetic().isSynthetic()).isTrue();
        assertThat(new Venue("DERIBIT").isSynthetic()).isFalse();
    }
}
