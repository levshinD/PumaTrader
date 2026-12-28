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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.SequencedMap;
import java.util.SequencedSet;
import org.jspecify.annotations.Nullable;

/**
 * Immutable named parameters ({@code Params}): an insertion-ordered map from names to {@link
 * ParamValue}s.
 *
 * <p>Iteration follows insertion order. Equality ignores order, as upstream's.
 */
public final class Params {

    private static final Params EMPTY = new Params(new LinkedHashMap<>());

    private final SequencedMap<String, ParamValue> values;

    private Params(SequencedMap<String, ParamValue> values) {
        this.values = Collections.unmodifiableSequencedMap(values);
    }

    /** Returns empty parameters. */
    public static Params empty() {
        return EMPTY;
    }

    /** Returns a builder. */
    public static Builder builder() {
        return new Builder();
    }

    /** Returns parameters with one entry. */
    public static Params of(String key, ParamValue value) {
        return builder().put(key, value).build();
    }

    /**
     * Returns parameters holding a copy of the map, in its iteration order.
     *
     * @param values the entries
     */
    public static Params copyOf(Map<String, ParamValue> values) {
        var builder = builder();
        values.forEach(builder::put);
        return builder.build();
    }

    /**
     * Returns these parameters with {@code key} set to {@code value}: a replaced key keeps its
     * position, a new one goes last. These parameters are unchanged.
     */
    public Params with(String key, ParamValue value) {
        var copy = new LinkedHashMap<>(values);
        copy.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
        return new Params(copy);
    }

    /** The entries, in insertion order; unmodifiable. */
    public SequencedMap<String, ParamValue> asMap() {
        return values;
    }

    /** The names, in insertion order. */
    public SequencedSet<String> keys() {
        return values.sequencedKeySet();
    }

    /** The number of entries. */
    public int size() {
        return values.size();
    }

    /** Whether there are no entries. */
    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** Whether {@code key} is present. */
    public boolean containsKey(String key) {
        return values.containsKey(key);
    }

    /** The value for {@code key}, or {@code null} if absent. */
    public @Nullable ParamValue get(String key) {
        return values.get(key);
    }

    /** The integer for {@code key}; empty if absent or not an integer ({@code get_i64}). */
    public OptionalLong getLong(String key) {
        return get(key) instanceof ParamValue.Int(long v)
                ? OptionalLong.of(v)
                : OptionalLong.empty();
    }

    /**
     * The non-negative integer for {@code key}; empty if absent, negative or not an integer
     * ({@code get_u64}).
     */
    public OptionalLong getUnsignedLong(String key) {
        return get(key) instanceof ParamValue.Int(long v) && v >= 0
                ? OptionalLong.of(v)
                : OptionalLong.empty();
    }

    /** The string for {@code key}; empty if absent or not a string ({@code get_str}). */
    public Optional<String> getString(String key) {
        return get(key) instanceof ParamValue.Text(String v) ? Optional.of(v) : Optional.empty();
    }

    /** The boolean for {@code key}; empty if absent or not a boolean ({@code get_bool}). */
    public Optional<Boolean> getBoolean(String key) {
        return get(key) instanceof ParamValue.Bool(boolean v) ? Optional.of(v) : Optional.empty();
    }

    /**
     * The number for {@code key} as a {@code double}; empty if absent or not a number ({@code
     * get_f64}, which also converts integers).
     */
    public OptionalDouble getDouble(String key) {
        return switch (get(key)) {
            case ParamValue.Real(double v) -> OptionalDouble.of(v);
            case ParamValue.Int(long v) -> OptionalDouble.of((double) v);
            case null, default -> OptionalDouble.empty();
        };
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Params other && values.equals(other.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "Params(" + entriesString() + ")";
    }

    String entriesString() {
        var sb = new StringBuilder("{");
        var first = true;
        for (var e : values.entrySet()) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\": ").append(e.getValue());
        }
        return sb.append('}').toString();
    }

    /** Builds {@link Params}; a repeated key replaces the value and keeps its first position. */
    public static final class Builder {

        private final LinkedHashMap<String, ParamValue> values = new LinkedHashMap<>();

        private Builder() {}

        /** Sets {@code key} to {@code value}. */
        public Builder put(String key, ParamValue value) {
            values.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /** Sets {@code key} to a string. */
        public Builder put(String key, String value) {
            return put(key, ParamValue.of(value));
        }

        /** Sets {@code key} to an integer. */
        public Builder put(String key, long value) {
            return put(key, ParamValue.of(value));
        }

        /** Sets {@code key} to a boolean. */
        public Builder put(String key, boolean value) {
            return put(key, ParamValue.of(value));
        }

        /** Returns the parameters. */
        public Params build() {
            return values.isEmpty() ? EMPTY : new Params(new LinkedHashMap<>(values));
        }
    }
}
