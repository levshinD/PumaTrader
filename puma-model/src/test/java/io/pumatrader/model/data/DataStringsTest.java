// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.model.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.pumatrader.core.Decimal;
import io.pumatrader.model.enums.AggregationSource;
import io.pumatrader.model.enums.AggressorSide;
import io.pumatrader.model.enums.BarAggregation;
import io.pumatrader.model.enums.PriceType;
import io.pumatrader.model.identifiers.InstrumentId;
import io.pumatrader.model.identifiers.TradeId;
import io.pumatrader.model.types.Price;
import io.pumatrader.model.types.Quantity;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Builds the values that {@code oracle/data_strings.py} built in NautilusTrader, and checks that
 * the display strings, derived values and error messages are the same. The script's docstring
 * describes the rows. Where the oracle wheel is behind the pinned commit, {@code
 * data-strings-pinned.tsv} holds the pinned result in place of the oracle's.
 */
class DataStringsTest {

    private static final String RESOURCE = "/oracle/data-strings.tsv";
    private static final String PINNED = "/oracle/data-strings-pinned.tsv";

    private static List<String[]> read(String resource) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                DataStringsTest.class.getResourceAsStream(resource), resource);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t", -1)).toList();
        }
    }

    /**
     * The oracle's rows, with the pinned rows in place of the ones where the wheel is behind the
     * pinned commit. A pinned row that the oracle already matches is stale and fails here.
     */
    static Stream<Arguments> rows() throws IOException {
        Map<String, String> pinned = new LinkedHashMap<>();
        for (String[] row : read(PINNED)) {
            pinned.put(row[0] + "\t" + row[1], row[2]);
        }
        List<String[]> rows = new ArrayList<>();
        for (String[] row : read(RESOURCE)) {
            String expected = pinned.remove(row[0] + "\t" + row[1]);
            if (expected != null) {
                assertThat(expected).as("pinned row %s %s now matches the oracle", row[0], row[1])
                        .isNotEqualTo(row[2]);
                rows.add(new String[] {row[0], row[1], expected});
            } else {
                rows.add(row);
            }
        }
        assertThat(pinned).as("pinned rows with no oracle row").isEmpty();
        assertThat(rows).hasSizeGreaterThan(700);
        assertThat(rows.stream().map(row -> row[0]).distinct()).containsExactlyInAnyOrder(
                "bar_spec", "bar_type", "quote", "trade", "bar", "mark", "index", "funding");
        return rows.stream().map(row -> Arguments.of(row[0], row[1], row[2]));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("rows")
    void matchesOracle(String kind, String input, String expected) {
        String[] f = input.split("\\|", -1);
        String actual = result(switch (kind) {
            case "bar_spec" -> () -> barSpec(f);
            case "bar_type" -> () -> barType(input);
            case "quote" -> () -> quote(f);
            case "trade" -> () -> List.of(new TradeTick(id(f[0]), Price.parse(f[1]),
                    Quantity.parse(f[2]), AggressorSide.valueOf(f[3]), new TradeId(f[4]),
                    ns(f[5]), ns(f[6])));
            case "bar" -> () -> List.of(new Bar(BarType.parse(f[0]), Price.parse(f[1]),
                    Price.parse(f[2]), Price.parse(f[3]), Price.parse(f[4]), Quantity.parse(f[5]),
                    ns(f[6]), ns(f[7])));
            case "mark" -> () -> List.of(new MarkPriceUpdate(id(f[0]), Price.parse(f[1]),
                    ns(f[2]), ns(f[3])));
            case "index" -> () -> List.of(new IndexPriceUpdate(id(f[0]), Price.parse(f[1]),
                    ns(f[2]), ns(f[3])));
            case "funding" -> () -> List.of(new FundingRateUpdate(id(f[0]), Decimal.parse(f[1]),
                    f[2].equals("-") ? null : Integer.valueOf(f[2]), optionalNs(f[3]), ns(f[4]),
                    ns(f[5])));
            default -> throw new IllegalArgumentException("unknown kind " + kind);
        });

        assertThat(actual).isEqualTo(expected);
    }

    private static List<Object> barSpec(String[] f) {
        BarSpecification spec = new BarSpecification(Long.parseUnsignedLong(f[0]),
                BarAggregation.valueOf(f[1]), PriceType.valueOf(f[2]));
        return List.of(spec, interval(spec));
    }

    private static List<Object> barType(String input) {
        BarType type = BarType.parse(input);
        return List.of(type, type.standard(), type.composite(), interval(type.spec()));
    }

    private static List<Object> quote(String[] f) {
        QuoteTick quote = new QuoteTick(id(f[0]), Price.parse(f[1]), Price.parse(f[2]),
                Quantity.parse(f[3]), Quantity.parse(f[4]), ns(f[5]), ns(f[6]));
        return List.of(quote, quote.extractPrice(PriceType.MID), quote.extractSize(PriceType.MID));
    }

    /** The bar interval, as {@link BarType#intervalNs()} gives it, or {@code -}. */
    private static String interval(BarSpecification spec) {
        if (!spec.isTimeAggregated()) {
            return "-";
        }
        return Long.toUnsignedString(
                BarType.of(InstrumentId.parse("X.Y"), spec, AggregationSource.EXTERNAL)
                        .intervalNs());
    }

    private static String result(Supplier<List<?>> values) {
        try {
            return "ok:" + String.join("|", values.get().stream().map(String::valueOf).toList());
        } catch (IllegalArgumentException e) {
            return "err:" + e.getMessage();
        }
    }

    private static InstrumentId id(String value) {
        return InstrumentId.parse(value);
    }

    private static long ns(String value) {
        return Long.parseUnsignedLong(value);
    }

    private static @Nullable Long optionalNs(String value) {
        return value.equals("-") ? null : ns(value);
    }
}
