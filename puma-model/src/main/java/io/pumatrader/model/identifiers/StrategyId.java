// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/identifiers/strategy_id.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.identifiers;

import io.pumatrader.core.Check;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A strategy, written {@code <name>-<tag>}, such as {@code EMACross-001}, or {@code EXTERNAL}.
 *
 * @param value the ID; ASCII, with a non-empty name and tag around the last {@code -}, or
 *     {@code EXTERNAL}
 */
public record StrategyId(String value) implements Comparable<StrategyId> {

    private static final String EXTERNAL = "EXTERNAL";
    /** The tag upstream uses for "no order ID tag" ({@code UNASSIGNED_ORDER_ID_TAG}). */
    public static final String UNASSIGNED_ORDER_ID_TAG = "None";

    /**
     * Validates as upstream's {@code new_checked}.
     *
     * @throws IllegalArgumentException if the value is invalid
     */
    public StrategyId {
        if (value.equals(EXTERNAL)) {
            Check.validStringAscii(value, "value");
        } else {
            Identifiers.checkNameAndTag(value);
        }
    }

    /** The strategy for orders that did not come from this system ({@code EXTERNAL}). */
    public static StrategyId external() {
        return new StrategyId(EXTERNAL);
    }

    /** Whether this is {@link #external()}. */
    public boolean isExternal() {
        return value.equals(EXTERNAL);
    }

    /** The part after the last {@code -}, or the whole value if there is none. */
    public String tag() {
        return value.substring(value.lastIndexOf('-') + 1);
    }

    /** An order ID tag, or empty if it is absent, empty or {@code "None"}. */
    public static Optional<String> normalizeOrderIdTag(@Nullable String orderIdTag) {
        if (orderIdTag == null || orderIdTag.isEmpty()
                || orderIdTag.equals(UNASSIGNED_ORDER_ID_TAG)) {
            return Optional.empty();
        }
        return Optional.of(orderIdTag);
    }

    /**
     * Checks an order ID tag survives composition into a strategy ID: it must not contain
     * {@code -}, because {@link #tag()} splits on the last one.
     *
     * @throws IllegalArgumentException if the tag contains {@code -}
     */
    public static void checkOrderIdTag(String orderIdTag) {
        Check.predicateFalse(orderIdTag.indexOf('-') >= 0,
                "`order_id_tag` cannot contain the '-' strategy ID separator, was '"
                        + orderIdTag + "'");
    }

    @Override
    public String toString() {
        return value;
    }

    @Override
    public int compareTo(StrategyId other) {
        return Identifiers.compare(value, other.value);
    }
}
