// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import java.util.Optional;
import java.util.function.ToIntFunction;
import org.jspecify.annotations.Nullable;

/** Shared parsing for the model enums, as upstream's {@code strum} and serde helpers do. */
final class EnumStrings {

    private EnumStrings() {
    }

    /**
     * The constant whose name equals {@code value}, ignoring ASCII case only ({@code strum}'s
     * {@code ascii_case_insensitive}). {@link String#equalsIgnoreCase} is not used: it also folds
     * non-ASCII letters, such as U+017F, which {@code strum} does not.
     */
    static <E extends Enum<E>> E parse(E[] constants, String value) {
        for (E constant : constants) {
            if (equalsIgnoreAsciiCase(constant.name(), value)) {
                return constant;
            }
        }
        throw new IllegalArgumentException("Matching variant not found");
    }

    /** As {@link #parse}, but {@code noneToken} (any ASCII case) gives null. */
    static <E extends Enum<E>> @Nullable E parseOptional(
            E[] constants, String value, String noneToken) {
        return equalsIgnoreAsciiCase(noneToken, value) ? null : parse(constants, value);
    }

    static <E extends Enum<E>> Optional<E> fromValue(
            E[] constants, int value, ToIntFunction<E> valueOf) {
        for (E constant : constants) {
            if (valueOf.applyAsInt(constant) == value) {
                return Optional.of(constant);
            }
        }
        return Optional.empty();
    }

    static boolean equalsIgnoreAsciiCase(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        for (int i = 0; i < a.length(); i++) {
            if (toAsciiUpper(a.charAt(i)) != toAsciiUpper(b.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char toAsciiUpper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - 32) : c;
    }
}
