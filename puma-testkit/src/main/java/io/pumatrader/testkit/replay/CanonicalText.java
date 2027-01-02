// -------------------------------------------------------------------------------------------------
//  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
//
//  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
//  You may not use this file except in compliance with the License.
//  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
// -------------------------------------------------------------------------------------------------

package io.pumatrader.testkit.replay;

import io.pumatrader.core.Decimal;
import io.pumatrader.core.Params;
import io.pumatrader.core.UUID4;
import io.pumatrader.model.instruments.Instrument;
import io.pumatrader.model.orders.OrderList;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Writes a message as one line of text with every field, where {@code toString} follows upstream
 * and leaves some out.
 *
 * <p>Collections are written in their iteration order, never sorted, so a message that carries an
 * unstable order changes the text. A type with no rule here is refused, because its
 * {@code toString} could hide a field or print an identity hash.
 */
final class CanonicalText {

    /** A named value of a message, read by reflection. */
    private interface Member {
        @Nullable Object of(Object owner) throws IllegalAccessException, InvocationTargetException;
    }

    private record Named(String name, Member member) {}

    private static final ClassValue<List<Named>> MEMBERS = new ClassValue<>() {
        @Override
        protected List<Named> computeValue(Class<?> type) {
            return type.isRecord() ? components(type) : fields(type);
        }
    };

    private CanonicalText() {}

    /**
     * The text of {@code message}.
     *
     * @throws IllegalArgumentException if it holds a type with no rule
     */
    static String of(@Nullable Object message) {
        var out = new StringBuilder();
        write(out, message);
        return out.toString();
    }

    private static void write(StringBuilder out, @Nullable Object value) {
        switch (value) {
            case null -> out.append("null");
            case String text -> quote(out, text);
            case Enum<?> constant -> out.append(constant.name());
            case Boolean _, Byte _, Integer _, Long _, Double _, Decimal _, UUID4 _ ->
                    out.append(value);
            case Params params -> write(out, params.asMap());
            case Map<?, ?> map -> writeMap(out, map);
            case Collection<?> items -> writeItems(out, items);
            case Record record -> writeMembers(out, record);
            case Instrument instrument -> writeMembers(out, instrument);
            case OrderList list -> writeMembers(out, list);
            default -> throw new IllegalArgumentException(
                    "No canonical text for " + value.getClass().getName());
        }
    }

    private static void quote(StringBuilder out, String text) {
        out.append('"').append(text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r")).append('"');
    }

    private static void writeMap(StringBuilder out, Map<?, ?> map) {
        out.append('{');
        String separator = "";
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            out.append(separator);
            write(out, entry.getKey());
            out.append(": ");
            write(out, entry.getValue());
            separator = ", ";
        }
        out.append('}');
    }

    private static void writeItems(StringBuilder out, Collection<?> items) {
        out.append('[');
        String separator = "";
        for (Object item : items) {
            out.append(separator);
            write(out, item);
            separator = ", ";
        }
        out.append(']');
    }

    private static void writeMembers(StringBuilder out, Object owner) {
        out.append(owner.getClass().getSimpleName()).append('(');
        String separator = "";
        for (Named named : MEMBERS.get(owner.getClass())) {
            out.append(separator).append(named.name()).append('=');
            try {
                write(out, named.member().of(owner));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(
                        "Cannot read " + owner.getClass().getName() + "." + named.name(), e);
            }
            separator = ", ";
        }
        out.append(')');
    }

    private static List<Named> components(Class<?> type) {
        List<Named> members = new ArrayList<>();
        for (RecordComponent component : type.getRecordComponents()) {
            Method accessor = accessible(component.getAccessor());
            members.add(new Named(component.getName(), accessor::invoke));
        }
        return members;
    }

    /** The fields of a class and its superclasses, by name: reflection promises no order. */
    private static List<Named> fields(Class<?> type) {
        List<Named> members = new ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            Arrays.stream(c.getDeclaredFields())
                    .filter(field -> !field.isSynthetic()
                            && !Modifier.isStatic(field.getModifiers()))
                    .map(CanonicalText::accessible)
                    .forEach(field -> members.add(new Named(field.getName(), field::get)));
        }
        members.sort(Comparator.comparing(Named::name));
        return members;
    }

    private static <T extends AccessibleObject> T accessible(T member) {
        member.setAccessible(true);
        return member;
    }
}
