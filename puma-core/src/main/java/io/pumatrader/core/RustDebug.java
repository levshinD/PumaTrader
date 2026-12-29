// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Rust's {@code Debug} forms for values that appear in upstream's string forms. */
public final class RustDebug {

    private RustDebug() {}

    /**
     * Rust's {@code Debug} of a {@code str}: quoted, with quotes, backslashes and control
     * characters escaped. Rust also escapes some non-control characters it deems unprintable;
     * those pass through here unescaped.
     */
    public static String str(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2).append('"');
        value.codePoints().forEach(c -> {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case 0 -> sb.append("\\0");
                default -> {
                    if (Character.isISOControl(c)) {
                        sb.append("\\u{").append(Integer.toHexString(c)).append('}');
                    } else {
                        sb.appendCodePoint(c);
                    }
                }
            }
        });
        return sb.append('"').toString();
    }

    /** Rust's {@code Debug} of a {@code Ustr} from the {@code ustr} crate: {@code u!("...")}. */
    public static String ustr(String value) {
        return "u!(" + str(value) + ")";
    }

    /**
     * Rust's {@code Debug} of an optional identifier: {@code None}, or {@code Some("...")}.
     * Upstream's identifiers print between quotes with nothing escaped.
     */
    public static String optionId(@Nullable String value) {
        return value == null ? "None" : "Some(\"" + value + "\")";
    }

    /**
     * Rust's {@code Debug} of an {@code Option<Vec<Ustr>>}: {@code None}, or {@code Some([...])}.
     */
    public static String optionUstrList(@Nullable List<String> values) {
        return values == null
                ? "None"
                : values.stream().map(RustDebug::ustr)
                        .collect(Collectors.joining(", ", "Some([", "])"));
    }
}
