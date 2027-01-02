// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------


package io.pumatrader.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RustDebugTest {

    @Test
    void strQuotesAndEscapesAsRust() {
        // What Rust prints for format!("{:?}", s) with the same characters
        assertThat(RustDebug.str("a\"b\\c\n\r\t\0\u0001\u007f'é"))
                .isEqualTo("\"a\\\"b\\\\c\\n\\r\\t\\0\\u{1}\\u{7f}'é\"");
        assertThat(RustDebug.str("")).isEqualTo("\"\"");
    }

    @Test
    void ustrWrapsInTheMacroForm() {
        assertThat(RustDebug.ustr("EXTERNAL")).isEqualTo("u!(\"EXTERNAL\")");
    }

    @Test
    void optionId() {
        assertThat(RustDebug.optionId(null)).isEqualTo("None");
        assertThat(RustDebug.optionId("V-001")).isEqualTo("Some(\"V-001\")");
    }

    @Test
    void optionUstrList() {
        assertThat(RustDebug.optionUstrList(null)).isEqualTo("None");
        assertThat(RustDebug.optionUstrList(List.of())).isEqualTo("Some([])");
        assertThat(RustDebug.optionUstrList(List.of("a", "b")))
                .isEqualTo("Some([u!(\"a\"), u!(\"b\")])");
    }
}
