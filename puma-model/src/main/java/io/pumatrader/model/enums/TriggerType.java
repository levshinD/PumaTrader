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
 * The trigger type for the stop/trigger price of an order. Python retains {@code NO_TRIGGER} as a
 * compatibility alias for {@code None}. The alias is not an enum variant and may be removed in a
 * future version.
 *
 * <p>Constants are in upstream order with upstream's numeric values; {@link #toString} is
 * upstream's string form, and {@link #parse} ignores ASCII case, as upstream.
 */
public enum TriggerType {
    /** The default trigger type set by the trading venue. */
    DEFAULT(1),
    /** Based on the last traded price for the instrument. */
    LAST_PRICE(2),
    /** Based on the mark price for the instrument. */
    MARK_PRICE(3),
    /** Based on the index price for the instrument. */
    INDEX_PRICE(4),
    /** Based on the top-of-book quoted prices for the instrument. */
    BID_ASK(5),
    /** Based on a 'double match' of the last traded price for the instrument */
    DOUBLE_LAST(6),
    /** Based on a 'double match' of the bid/ask price for the instrument */
    DOUBLE_BID_ASK(7),
    /** Based on both the {@link #LAST_PRICE} and {@link #BID_ASK}. */
    LAST_OR_BID_ASK(8),
    /** Based on the mid-point of the {@link #BID_ASK}. */
    MID_POINT(9);

    private final int value;

    TriggerType(int value) {
        this.value = value;
    }

    /** Upstream's numeric value. */
    public int value() {
        return value;
    }

    /** The constant with upstream's numeric {@code value}, or empty. */
    public static Optional<TriggerType> fromValue(int value) {
        return EnumStrings.fromValue(values(), value, TriggerType::value);
    }

    /**
     * Parses upstream's string form, ignoring ASCII case.
     *
     * @throws IllegalArgumentException if no constant matches
     */
    public static TriggerType parse(String value) {
        return EnumStrings.parse(values(), value);
    }

    /** Upstream's string for no trigger ({@code None}) in reports and serialized events. */
    public static final String NONE_TOKEN = "NO_TRIGGER";

    /** Upstream's string for an optional trigger type: the constant, or {@link #NONE_TOKEN}. */
    public static String format(@Nullable TriggerType value) {
        return value == null ? NONE_TOKEN : value.toString();
    }

    /**
     * Parses an optional trigger type: {@link #NONE_TOKEN} (any ASCII case) gives null.
     *
     * @throws IllegalArgumentException if the value is neither a constant nor the none token
     */
    public static @Nullable TriggerType parseOptional(String value) {
        return EnumStrings.parseOptional(values(), value, NONE_TOKEN);
    }
}
