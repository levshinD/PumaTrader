// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import io.pumatrader.core.Decimal;
import java.math.BigDecimal;

/**
 * The {@code %} of two decimals for the Python boundary, where upstream uses
 * {@code rust_decimal::checked_rem}. The engine itself never takes a remainder.
 */
public final class DecimalRemainder {

    private DecimalRemainder() {}

    /**
     * {@code left % right}, with the sign of {@code left}. {@code right} must not be zero. The
     * scale is upstream's: none for a zero or equal {@code left}, the scale of {@code left} if it
     * is the smaller one, and otherwise the larger scale of the two.
     */
    public static Decimal of(Decimal left, Decimal right) {
        int order = left.abs().compareTo(right.abs());
        if (left.isZero() || order == 0) {
            return Decimal.ZERO;
        }
        if (order < 0) {
            return left;
        }
        return Decimal.parse(new BigDecimal(left.toString())
                .remainder(new BigDecimal(right.toString()))
                .setScale(Math.max(left.scale(), right.scale())).toPlainString());
    }
}
