// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/account_id.rs @ 3bc9d273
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

class AccountIdTest {

    @Test
    void invalid() {
        assertThatThrownBy(() -> new AccountId("")).hasMessage("invalid string for 'value', was empty");
        assertThatThrownBy(() -> new AccountId("123456789"))
                .hasMessage("invalid string for 'value' did not contain '-', was '123456789'");
        assertThatThrownBy(() -> new AccountId("BROKER"))
                .hasMessage("invalid string for 'value' did not contain '-', was 'BROKER'");
    }

    @Test
    void parts() {
        AccountId accountId = new AccountId("IB-1234567890");
        assertThat(accountId).hasToString("IB-1234567890");
        assertThat(accountId.issuer()).isEqualTo(new Venue("IB"));
        assertThat(accountId.issuersId()).isEqualTo("1234567890");
        assertThat(new AccountId("IB-U123456789")).hasToString("IB-U123456789");
    }

    @Test
    void splitsOnTheFirstDash() {
        AccountId accountId = new AccountId("DERIBIT-sub-account-1");
        assertThat(accountId.issuer()).isEqualTo(new Venue("DERIBIT"));
        assertThat(accountId.issuersId()).isEqualTo("sub-account-1");
    }

    @ParameterizedTest
    @CsvSource({"-123456, `value` issuer part (before '-') cannot be empty",
        "IB-, `value` account part (after '-') cannot be empty"})
    void emptyComponents(String value, String message) {
        assertThatThrownBy(() -> new AccountId(value)).hasMessage(message);
    }
}
