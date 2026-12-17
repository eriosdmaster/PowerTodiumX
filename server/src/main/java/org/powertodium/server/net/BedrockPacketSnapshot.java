package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded immutable snapshot of the decoded values exposed by a Bedrock packet. */
public final class BedrockPacketSnapshot {
    private static final int MAX_DEPTH = 4;
    private static final int MAX_ITEMS = 128;

    private BedrockPacketSnapshot() {}

    public static Map<String, Object> capture(BedrockPacket packet) {
        if (packet == null) throw new IllegalArgumentException("packet");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("class", packet.getClass().getName());
        result.put("fields", beanFields(packet, 0, new IdentityHashMap<>()));
        return java.util.Collections.unmodifiableMap(result);
    }

    private static Map<String, Object> beanFields(Object source, int depth,
                                                   IdentityHashMap<Object, Boolean> seen) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (seen.put(source, Boolean.TRUE) != null) return Map.of("_value", "<cycle>");
        try {
            List<Method> getters = java.util.Arrays.stream(source.getClass().getMethods())
                    .filter(m -> Modifier.isPublic(m.getModifiers()) && m.getParameterCount() == 0
                            && m.getDeclaringClass() != Object.class
                            && ((m.getName().startsWith("get") && m.getName().length() > 3)
                            || (m.getName().startsWith("is") && m.getName().length() > 2)))
                    .sorted(Comparator.comparing(Method::getName)).toList();
            for (Method getter : getters) {
                if (fields.size() >= MAX_ITEMS) {
                    fields.put("_truncated", true);
                    break;
                }
                try {
                    Object field = getter.invoke(source);
                    if (isSafe(field, depth)) {
                        String property = getter.getName().startsWith("get")
                                ? getter.getName().substring(3) : getter.getName().substring(2);
                        fields.put(decapitalize(property), value(field, depth + 1, seen));
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // A single optional getter must not prevent other packet fields from being captured.
                }
            }
        } finally {
            seen.remove(source);
        }
        return java.util.Collections.unmodifiableMap(fields);
    }

    private static Object value(Object source, int depth, IdentityHashMap<Object, Boolean> seen) {
        if (source == null || source instanceof String || source instanceof Number || source instanceof Boolean)
            return source;
        if (source instanceof Character c) return c.toString();
        if (source instanceof Enum<?> e) return e.name();
        if (depth >= MAX_DEPTH) return "<max-depth>";
        if (seen.containsKey(source)) return "<cycle>";
        if (source instanceof Collection<?> collection) {
            seen.put(source, Boolean.TRUE);
            try {
                List<Object> values = new ArrayList<>();
                int count = 0;
                for (Object item : collection) {
                    if (count++ >= MAX_ITEMS) { values.add("<truncated>"); break; }
                    values.add(value(item, depth + 1, seen));
                }
                return java.util.Collections.unmodifiableList(values);
            } finally { seen.remove(source); }
        }
        if (source instanceof Map<?, ?> map) {
            seen.put(source, Boolean.TRUE);
            try {
                Map<String, Object> values = new LinkedHashMap<>();
                int count = 0;
                for (var entry : map.entrySet()) {
                    if (count++ >= MAX_ITEMS) { values.put("_truncated", true); break; }
                    values.put(String.valueOf(entry.getKey()), value(entry.getValue(), depth + 1, seen));
                }
                return java.util.Collections.unmodifiableMap(values);
            } finally { seen.remove(source); }
        }
        if (source.getClass().isArray()) {
            int length = Math.min(Array.getLength(source), MAX_ITEMS);
            List<Object> values = new ArrayList<>(length);
            for (int i = 0; i < length; i++) values.add(value(Array.get(source, i), depth + 1, seen));
            if (Array.getLength(source) > MAX_ITEMS) values.add("<truncated>");
            return java.util.Collections.unmodifiableList(values);
        }
        if (isScalarValueObject(source)) return beanFields(source, depth, seen);
        return source.getClass().getName();
    }

    private static boolean isScalarValueObject(Object value) {
        String name = value.getClass().getName();
        return name.startsWith("org.cloudburstmc.protocol.bedrock.data.")
                || name.startsWith("org.cloudburstmc.math.")
                || name.startsWith("org.cloudburstmc.nbt.");
    }

    private static boolean isSafe(Object value, int depth) {
        if (value == null || value instanceof String || value instanceof Number
                || value instanceof Boolean || value instanceof Character || value instanceof Enum<?>) return true;
        if (value instanceof Collection<?> || value instanceof Map<?, ?> || value.getClass().isArray()) return true;
        return depth < MAX_DEPTH && isScalarValueObject(value);
    }

    private static String decapitalize(String name) {
        if (name.isEmpty()) return name;
        return Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }
}
