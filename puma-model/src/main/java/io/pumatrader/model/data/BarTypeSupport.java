// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/model/src/data/bar.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import io.pumatrader.model.data.BarType.Composite;
import io.pumatrader.model.data.BarType.Standard;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import java.util.ArrayList;
import java.util.List;

/** {@link BarType}'s derived order and its parser ({@code FromStr for BarType}). */
final class BarTypeSupport {

    private BarTypeSupport() { }

    /** Upstream's derived order: variant (standard first), then the fields in order. */
    static int compare(BarType a, BarType b) {
        int c = Integer.compare(variant(a), variant(b));
        if (c == 0) {
            c = a.instrumentId().compareTo(b.instrumentId());
        }
        if (c == 0) {
            c = a.spec().compareTo(b.spec());
        }
        if (c == 0) {
            c = a.aggregationSource().compareTo(b.aggregationSource());
        }
        if (c == 0 && a instanceof Composite x && b instanceof Composite y) {
            c = Long.compareUnsigned(x.compositeStep(), y.compositeStep());
            if (c == 0) {
                c = x.compositeAggregation().compareTo(y.compositeAggregation());
            }
            if (c == 0) {
                c = x.compositeAggregationSource().compareTo(y.compositeAggregationSource());
            }
        }
        return c;
    }

    private static int variant(BarType type) {
        return type instanceof Standard ? 0 : 1;
    }

    static BarType parse(String s) {
        String[] parts = s.split("@", -1);
        if (parts.length > 2) {
            throw error(s, parts[2], 5);
        }
        String[] rev = rsplitn(parts[0], 5);
        if (rev.length < 5) {
            throw error(s, "", 0);
        }
        InstrumentId instrumentId;
        try {
            instrumentId = InstrumentId.parse(rev[0]);
        } catch (IllegalArgumentException e) {
            throw error(s, rev[0], 0);
        }
        long step = parseStep(s, rev[1], 1);
        BarAggregation aggregation = parseAggregation(s, rev[2], 2);
        PriceType priceType;
        try {
            priceType = PriceType.parse(rev[3]);
        } catch (IllegalArgumentException e) {
            throw error(s, rev[3], 3);
        }
        AggregationSource source = parseSource(s, rev[4], 4);
        BarSpecification spec;
        try {
            spec = new BarSpecification(step, aggregation, priceType);
        } catch (IllegalArgumentException e) {
            throw error(s, rev[1], 1);
        }
        if (parts.length == 1) {
            return new Standard(instrumentId, spec, source);
        }
        String[] composite = rsplitn(parts[1], 3);
        if (composite.length < 3) {
            throw error(s, "", 5);
        }
        long compositeStep = parseStep(s, composite[0], 5);
        BarAggregation compositeAggregation = parseAggregation(s, composite[1], 6);
        AggregationSource compositeSource = parseSource(s, composite[2], 7);
        try {
            new BarSpecification(compositeStep, compositeAggregation, priceType);
        } catch (IllegalArgumentException e) {
            throw error(s, composite[0], 5);
        }
        return new Composite(instrumentId, spec, source, compositeStep, compositeAggregation,
                compositeSource);
    }

    /**
     * Rust's {@code rsplitn(n, '-')}, in reverse: the remainder first, then the pieces in
     * string order. Fewer than {@code n} pieces when the string has fewer separators.
     */
    private static String[] rsplitn(String s, int n) {
        List<String> pieces = new ArrayList<>();
        String rest = s;
        while (pieces.size() < n - 1) {
            int index = rest.lastIndexOf('-');
            if (index < 0) {
                break;
            }
            pieces.addFirst(rest.substring(index + 1));
            rest = rest.substring(0, index);
        }
        pieces.addFirst(rest);
        return pieces.toArray(String[]::new);
    }

    /** Rust's {@code usize::from_str}: an optional {@code +}, then ASCII digits. */
    private static long parseStep(String s, String token, int position) {
        int start = token.startsWith("+") ? 1 : 0;
        if (start == token.length()) {
            throw error(s, token, position);
        }
        for (int i = start; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c < '0' || c > '9') {
                throw error(s, token, position);
            }
        }
        try {
            return Long.parseUnsignedLong(token.substring(start));
        } catch (NumberFormatException e) {
            throw error(s, token, position);
        }
    }

    private static BarAggregation parseAggregation(String s, String token, int position) {
        try {
            return BarAggregation.parse(token);
        } catch (IllegalArgumentException e) {
            throw error(s, token, position);
        }
    }

    private static AggregationSource parseSource(String s, String token, int position) {
        try {
            return AggregationSource.parse(token);
        } catch (IllegalArgumentException e) {
            throw error(s, token, position);
        }
    }

    private static IllegalArgumentException error(String input, String token, int position) {
        return new IllegalArgumentException("Error parsing `BarType` from '" + input
                + "', invalid token: '" + token + "' at position " + position);
    }
}
