// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.events.order;

import io.pumatrader.core.RustDebug;
import io.pumatrader.model.types.Money;
import io.pumatrader.model.types.Price;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Upstream's string forms for optional event fields, and the defensive copies events keep. */
final class EventStrings {

    private EventStrings() {}

    private static final String NONE = "None";

    /** The value's string form, or {@code None}, as upstream's {@code map_or("None", ...)}. */
    static String option(@Nullable Object value) {
        return value == null ? NONE : value.toString();
    }

    /** The price with thousands separators, or {@code None}. */
    static String formatted(@Nullable Price value) {
        return value == null ? NONE : value.toFormattedString();
    }

    /** {@code Some(Money(...))} or {@code None}, as Rust's {@code Debug} of an {@code Option}. */
    static String debugOption(@Nullable Money value) {
        return value == null ? NONE : "Some(" + value.toDebugString() + ")";
    }

    /** The items joined by {@code ", "}, or {@code None}. */
    static String joined(@Nullable List<?> values) {
        return values == null
                ? NONE
                : values.stream().map(Object::toString).collect(Collectors.joining(", "));
    }

    /**
     * Rust's {@code Debug} of an {@code IndexMap<Ustr, Ustr>}, such as {@code {u!("k"): u!("v")}},
     * or {@code None}.
     */
    static String debugMap(@Nullable Map<String, String> values) {
        if (values == null) {
            return NONE;
        }
        return values.entrySet().stream()
                .map(e -> RustDebug.ustr(e.getKey()) + ": " + RustDebug.ustr(e.getValue()))
                .collect(Collectors.joining(", ", "{", "}"));
    }

    /** An unmodifiable copy, or null. */
    static <T> @Nullable List<T> copy(@Nullable List<T> values) {
        return values == null ? null : List.copyOf(values);
    }

    /** An unmodifiable copy that keeps insertion order, as upstream's {@code IndexMap}, or null. */
    static @Nullable Map<String, String> copy(@Nullable Map<String, String> values) {
        return values == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
}
