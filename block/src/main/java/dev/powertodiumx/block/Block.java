package dev.powertodiumx.block;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public record Block(String id, Map<String, String> states, Map<String, String> properties) {
    public Block {
        id = Preconditions.requireNotBlank(id, "id");
        states = immutableMap(states, "states");
        properties = immutableMap(properties, "properties");
    }

    public Block(String id) {
        this(id, Map.of(), Map.of());
    }

    public Block withState(String key, String value) {
        Map<String, String> updated = new HashMap<>(states);
        updated.put(Preconditions.requireNotBlank(key, "key"), Preconditions.requireNonNull(value, "value"));
        return new Block(id, updated, properties);
    }

    public Block withProperty(String key, String value) {
        Map<String, String> updated = new HashMap<>(properties);
        updated.put(Preconditions.requireNotBlank(key, "key"), Preconditions.requireNonNull(value, "value"));
        return new Block(id, states, updated);
    }

    public Optional<String> getState(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(states.get(key));
    }

    public Optional<String> getProperty(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(properties.get(key));
    }

    private static Map<String, String> immutableMap(Map<String, String> source, String name) {
        Preconditions.requireNonNull(source, name);
        Map<String, String> copy = new HashMap<>();
        source.forEach((key, value) -> copy.put(
                Preconditions.requireNotBlank(key, name + " key"),
                Preconditions.requireNonNull(value, name + " value")));
        return Map.copyOf(copy);
    }
}
