// -------------------------------------------------------------------------------------------------
//  PumaTrader. Derived from NautilusTrader, Copyright (C) 2015-2026 Nautech Systems Pty Ltd.
//  Modifications Copyright (C) 2026 PumaTrader contributors.
//  Ported from: nautilus_trader/crates/core/src/params.rs @ 3bc9d273
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.core;

import java.util.List;
import java.util.Objects;

/**
 * A parameter value: the JSON kinds of upstream's {@code serde_json::Value}.
 *
 * <p>A {@link Real} is an edge value (configuration, the Python boundary), never used in engine
 * arithmetic.
 */
public sealed interface ParamValue {

    /** The JSON {@code null}. */
    Null NULL = new Null();

    /** Returns a boolean value. */
    static ParamValue of(boolean value) {
        return new Bool(value);
    }

    /** Returns an integer value. */
    static ParamValue of(long value) {
        return new Int(value);
    }

    /** Returns a floating-point value. */
    static ParamValue of(double value) {
        return new Real(value);
    }

    /** Returns a string value. */
    static ParamValue of(String value) {
        return new Text(value);
    }

    /** Returns an array of values. */
    static ParamValue of(ParamValue... values) {
        return new Array(List.of(values));
    }

    /** Returns a nested object. */
    static ParamValue of(Params value) {
        return new Obj(value);
    }

    /** The JSON {@code null}. */
    record Null() implements ParamValue {
        @Override
        public String toString() {
            return "null";
        }
    }

    /**
     * A boolean.
     *
     * @param value the value
     */
    record Bool(boolean value) implements ParamValue {
        @Override
        public String toString() {
            return Boolean.toString(value);
        }
    }

    /**
     * An integer.
     *
     * @param value the value
     */
    record Int(long value) implements ParamValue {
        @Override
        public String toString() {
            return Long.toString(value);
        }
    }

    /**
     * A floating-point number.
     *
     * @param value the value
     */
    record Real(double value) implements ParamValue {
        @Override
        public String toString() {
            return Double.toString(value);
        }
    }

    /**
     * A string.
     *
     * @param value the value
     */
    record Text(String value) implements ParamValue {
        /** Checks the value is present. */
        public Text {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public String toString() {
            return '"' + value + '"';
        }
    }

    /**
     * An array.
     *
     * @param values the elements, copied
     */
    record Array(List<ParamValue> values) implements ParamValue {
        /** Copies the elements. */
        public Array {
            values = List.copyOf(values);
        }

        @Override
        public String toString() {
            return values.toString();
        }
    }

    /**
     * A nested object.
     *
     * @param value the entries
     */
    record Obj(Params value) implements ParamValue {
        /** Checks the value is present. */
        public Obj {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public String toString() {
            return value.entriesString();
        }
    }
}
