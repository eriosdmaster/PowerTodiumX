package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public record Item(String id, int maxStackSize, int maxDurability, Map<String, String> components) {
    public Item {
        id = Preconditions.requireNotBlank(id, "id");
        if (maxStackSize < 1) {
            throw new IllegalArgumentException("maxStackSize must be positive");
        }
        if (maxDurability < 0) {
            throw new IllegalArgumentException("maxDurability must not be negative");
        }
        components = immutableMap(components);
    }

    public Item(String id) {
        this(id, 64, 0, Map.of());
    }

    public Item withComponent(String key, String value) {
        Map<String, String> updated = new HashMap<>(components);
        updated.put(Preconditions.requireNotBlank(key, "key"), Preconditions.requireNonNull(value, "value"));
        return new Item(id, maxStackSize, maxDurability, updated);
    }

    public Optional<String> getComponent(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(components.get(key));
    }

    private static Map<String, String> immutableMap(Map<String, String> source) {
        Preconditions.requireNonNull(source, "components");
        Map<String, String> copy = new HashMap<>();
        source.forEach((key, value) -> copy.put(
                Preconditions.requireNotBlank(key, "component key"),
                Preconditions.requireNonNull(value, "component value")));
        return Map.copyOf(copy);
    }
}
