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

/**
 * Bounded, read-only view of decoded packet fields for protocol plugins.
 * It never exposes mutable codec objects or invokes setters. Unknown object
 * graphs are represented by their class name instead of being traversed.
 */
public final class BedrockPacketSnapshot {
    private static final int MAX_DEPTH = 4;
    private static final int MAX_ITEMS = 128;
    private BedrockPacketSnapshot() {}

    public static Map<String, Object> capture(BedrockPacket packet) {
        if (packet == null) throw new IllegalArgumentException("packet");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("class", packet.getClass().getName());
        result.put("fields", value(packet, 0, new IdentityHashMap<>()));
        return Map.copyOf(result);
    }

    private static Object value(Object source, int depth, IdentityHashMap<Object, Boolean> seen) {
        if (source == null || source instanceof String || source instanceof Number || source instanceof Boolean)
            return source;
        if (source instanceof Character c) return c.toString();
        if (source instanceof Enum<?> e) return e.name();
        if (depth >= MAX_DEPTH) return "<max-depth>";
        if (seen.put(source, Boolean.TRUE) != null) return "<cycle>";
        try {
            if (source instanceof Collection<?> collection) {
                List<Object> values = new ArrayList<>();
                int count = 0;
                for (Object item : collection) {
                    if (count++ >= MAX_ITEMS) { values.add("<truncated>"); break; }
                    values.add(value(item, depth + 1, seen));
                }
                return java.util.Collections.unmodifiableList(values);
            }
            if (source instanceof Map<?, ?> map) {
                Map<String, Object> values = new LinkedHashMap<>();
                int count = 0;
                for (var entry : map.entrySet()) {
                    if (count++ >= MAX_ITEMS) { values.put("_truncated", true); break; }
                    values.put(String.valueOf(entry.getKey()), value(entry.getValue(), depth + 1, seen));
                }
                return java.util.Collections.unmodifiableMap(values);
            }
            if (source.getClass().isArray()) {
                int length = Math.min(Array.getLength(source), MAX_ITEMS);
                List<Object> values = new ArrayList<>(length);
                for (int i = 0; i < length; i++) values.add(value(Array.get(source, i), depth + 1, seen));
                if (Array.getLength(source) > MAX_ITEMS) values.add("<truncated>");
                return List.copyOf(values);
            }
            if (isScalarValueObject(source)) {
                Map<String, Object> fields = new LinkedHashMap<>();
                List<Method> getters = java.util.Arrays.stream(source.getClass().getMethods())
                        .filter(m -> Modifier.isPublic(m.getModifiers()) && m.getParameterCount() == 0
                                && m.getName().startsWith("get") && m.getName().length() > 3
                                && m.getDeclaringClass() != Object.class)
                        .sorted(Comparator.comparing(Method::getName)).toList();
                for (Method getter : getters) {
                    if (fields.size() >= MAX_ITEMS) { fields.put("_truncated", true); break; }
                    try {
                        Object field = getter.invoke(source);
                        if (isSafe(field, depth)) fields.put(decapitalize(getter.getName().substring(3)),
                                value(field, depth + 1, seen));
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        // One inaccessible/broken optional getter must not hide the rest of the packet.
                    }
                }
                return java.util.Collections.unmodifiableMap(fields);
            }
            return source.getClass().getName();
        } finally {
            seen.remove(source);
        }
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
