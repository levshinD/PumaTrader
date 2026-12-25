// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/position_id.rs @ 3bc9d273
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PositionIdTest {

    @Test
    void stringForm() {
        assertThat(new PositionId("P-123456789")).hasToString("P-123456789");
        assertThat(new PositionId("P-\u9f99\u867e-1").value()).isEqualTo("P-\u9f99\u867e-1");
        assertThatThrownBy(() -> new PositionId(""))
                .hasMessage("invalid string for 'value', was empty");
    }

    @ParameterizedTest
    @CsvSource({"P-123456789, true", "P-, true", "VENUE-P-123456789, false", "P123456789, false"})
    void isVirtual(String value, boolean expected) {
        assertThat(new PositionId(value).isVirtual()).isEqualTo(expected);
    }
}
