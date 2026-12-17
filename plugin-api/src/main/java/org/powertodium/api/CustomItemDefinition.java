package org.powertodium.api;

import java.util.Map;
import java.util.Objects;

/** Immutable definition for a plugin-provided Bedrock item. */
public record CustomItemDefinition(String identifier, String displayName, int maxStackSize,
                                   int maxDamage, Map<String, String> components) {
    public CustomItemDefinition {
        requireNamespaced(identifier);
        if (displayName == null || displayName.isBlank()) throw new IllegalArgumentException("displayName is required");
        if (maxStackSize < 1 || maxStackSize > 64) throw new IllegalArgumentException("maxStackSize must be 1..64");
        if (maxDamage < 0) throw new IllegalArgumentException("maxDamage cannot be negative");
        components = Map.copyOf(Objects.requireNonNullElse(components, Map.of()));
    }
    static void requireNamespaced(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Identifier must be namespaced (namespace:name): " + id);
    }
}