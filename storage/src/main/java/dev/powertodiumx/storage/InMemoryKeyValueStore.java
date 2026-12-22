package dev.powertodiumx.storage;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class InMemoryKeyValueStore implements KeyValueStore {
    private final Map<String, String> values = new ConcurrentHashMap<>();

    @Override
    public Optional<String> get(String key) {
        Preconditions.requireNotBlank(key, "key");
        return Optional.ofNullable(values.get(key));
    }

    @Override
    public void put(String key, String value) {
        Preconditions.requireNotBlank(key, "key");
        Preconditions.requireNonNull(value, "value");
        values.put(key, value);
    }

    @Override
    public boolean remove(String key) {
        Preconditions.requireNotBlank(key, "key");
        return values.remove(key) != null;
    }

    @Override
    public boolean contains(String key) {
        Preconditions.requireNotBlank(key, "key");
        return values.containsKey(key);
    }

    @Override
    public Set<String> keys() {
        return Set.copyOf(values.keySet());
    }

    @Override
    public int size() {
        return values.size();
    }
}
