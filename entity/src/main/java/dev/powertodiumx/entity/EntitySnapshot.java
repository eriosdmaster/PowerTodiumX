package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public record EntitySnapshot(UUID id, EntityType type, Vector3 position, double health, double maxHealth,
                             Map<String, String> metadata, Map<String, Double> attributes, EntityState state) {
    public EntitySnapshot {
        Preconditions.requireNonNull(id, "id");
        Preconditions.requireNonNull(type, "type");
        Preconditions.requireNonNull(position, "position");
        Preconditions.requireNonNull(state, "state");
        if (maxHealth <= 0) {
            throw new IllegalArgumentException("maxHealth must be positive");
        }
        if (health < 0 || health > maxHealth) {
            throw new IllegalArgumentException("health must be between 0 and maxHealth");
        }
        metadata = metadataCopy(metadata);
        attributes = attributesCopy(attributes);
    }

    private static Map<String, String> metadataCopy(Map<String, String> source) {
        Preconditions.requireNonNull(source, "metadata");
        Map<String, String> copy = new HashMap<>();
        source.forEach((key, value) -> copy.put(
                Preconditions.requireNotBlank(key, "metadata key"),
                Preconditions.requireNonNull(value, "metadata value")));
        return Map.copyOf(copy);
    }

    private static Map<String, Double> attributesCopy(Map<String, Double> source) {
        Preconditions.requireNonNull(source, "attributes");
        Map<String, Double> copy = new HashMap<>();
        source.forEach((key, value) -> copy.put(
                Preconditions.requireNotBlank(key, "attribute key"),
                Preconditions.requireNonNull(value, "attribute value")));
        return Map.copyOf(copy);
    }
}
