// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.python;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import jep.python.PyCallable;
import org.junit.jupiter.api.Test;

/**
 * Compares the value types with NautilusTrader's on the 4,718 expressions that
 * {@code oracle/python_values.py} evaluated in its Python wheel: arithmetic, comparisons,
 * conversions and constructors, with their result types and error types.
 */
class PythonValuesOracleTest {

    private static final String EVALUATE = """
            import pumatrader.model as _model
            from decimal import Decimal as _Decimal
            _names = {**vars(_model), "D": _Decimal}
            def _evaluate(expression):
                try:
                    value = eval(expression, dict(_names))
                    return f"{type(value).__name__}\\t{value!r}"
                except Exception as e:
                    return f"!{type(e).__name__}\\t{e}"
            """;

    /** Errors whose message is part of the ported Python layer; the rest compare by type. */
    private static final List<String> PINNED_MESSAGES = List.of("Unsupported type for ",
            "Division or modulo by zero", "Currency mismatch", "Cannot compare Money",
            "Quantity subtraction would", "Matching variant not found", "value must be a Decimal",
            "Unknown currency");

    @Test
    void valuesBehaveAsUpstream() throws IOException {
        List<String> rows;
        try (var in = getClass().getResourceAsStream("/oracle/python-values.tsv")) {
            rows = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().skip(1).toList();
        }
        assertThat(rows).hasSize(4718);
        List<String> differences = new ArrayList<>();
        try (PythonHost host = PythonHost.open(PythonRuntime.fromSystemProperty())) {
            host.python().exec(EVALUATE);
            PyCallable evaluate = host.python().getValue("_evaluate", PyCallable.class);
            for (String row : rows) {
                String[] columns = row.split("\t", 3);
                String expected = columns[1] + "\t" + columns[2];
                String actual = String.valueOf(evaluate.call(columns[0]));
                boolean typeOnly = columns[1].startsWith("!")
                        && PINNED_MESSAGES.stream().noneMatch(columns[2]::startsWith);
                boolean same = typeOnly ? actual.startsWith(columns[1] + "\t")
                        : columns[1].equals("float") ? sameFloat(actual, columns[2])
                        : actual.equals(expected);
                if (!same) {
                    differences.add(columns[0] + "\n    upstream: " + expected + "\n    ours:     "
                            + actual);
                }
            }
        }
        assertThat(differences).isEmpty();
    }

    /**
     * The wheel makes a float from 16 decimals and the engine from 9, so their last digits can
     * differ. The engine's own conversion is pinned by the model's tests.
     */
    private static boolean sameFloat(String actual, String expected) {
        if (!actual.startsWith("float\t")) {
            return false;
        }
        double ours = Double.parseDouble(actual.substring("float\t".length()));
        double theirs = Double.parseDouble(expected);
        return ours == theirs
                || Math.abs(ours - theirs) <= 1e-9 * Math.max(1, Math.abs(theirs));
    }
}
