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
 * The trailing offset type for an order type which specifies a trailing stop/trigger or limit
 * price. Python retains {@code NO_TRAILING_OFFSET} as a compatibility alias for {@code None}. The
 * alias is not an enum variant and may be removed in a future version.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum TrailingOffsetType {
    /** The trailing offset is based on a market price. */
    PRICE(1),
    /**
     * The trailing offset is based on a percentage represented in basis points, of a market price.
     */
    BASIS_POINTS(2),
    /** The trailing offset is based on the number of ticks from a market price. */
    TICKS(3),
    /** The trailing offset is based on a price tier set by a specific trading venue. */
    PRICE_TIER(4);

    private final int value;

    TrailingOffsetType(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<TrailingOffsetType> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, TrailingOffsetType::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static TrailingOffsetType parse(String value) {
        return EnumStrings.parse(values(), value);
    }

    /** Upstream's string for no trailing offset ({@code None}) in reports and serialized events. */
    public static final String NONE_TOKEN = "NO_TRAILING_OFFSET";

    /**
     * Upstream's string for an optional trailing offset type: the constant, or {@link
     * #NONE_TOKEN}.
     */
    public static String format(@Nullable TrailingOffsetType value) {
        return value == null ? NONE_TOKEN : value.toString();
    }

    /**
     * Parses an optional trailing offset type: {@link #NONE_TOKEN} (any ASCII case) gives null.
     *
     * @throws IllegalArgumentException if the value is neither a constant nor the none token
     */
    public static @Nullable TrailingOffsetType parseOptional(String value) {
        return EnumStrings.parseOptional(values(), value, NONE_TOKEN);
    }
}
