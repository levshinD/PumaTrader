// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/enums.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.enums;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The position side (FLAT, LONG, or SHORT). Python retains {@code NO_POSITION_SIDE} as a
 * compatibility alias for {@code None}. The alias is not an enum variant and may be removed in a
 * future version.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum PositionSide {
    /** A neutral/flat position, where no position is currently held in the market. */
    FLAT(1),
    /** A long position in the market, typically acquired through one or many BUY orders. */
    LONG(2),
    /** A short position in the market, typically acquired through one or many SELL orders. */
    SHORT(3);

    private final int value;

    PositionSide(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<PositionSide> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, PositionSide::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static PositionSide parse(String value) {
        return EnumStrings.parse(values(), value);
    }

    /** Upstream's string for a missing side ({@code None}) in reports and serialized events. */
    public static final String NONE_TOKEN = "NO_POSITION_SIDE";

    /** Upstream's string for an optional side: the constant, or {@link #NONE_TOKEN}. */
    public static String format(@Nullable PositionSide value) {
        return value == null ? NONE_TOKEN : value.toString();
    }

    /**
     * Parses an optional side: {@link #NONE_TOKEN} (any ASCII case) gives null.
     *
     * @throws IllegalArgumentException if the value is neither a constant nor the none token
     */
    public static @Nullable PositionSide parseOptional(String value) {
        return EnumStrings.parseOptional(values(), value, NONE_TOKEN);
    }
}
