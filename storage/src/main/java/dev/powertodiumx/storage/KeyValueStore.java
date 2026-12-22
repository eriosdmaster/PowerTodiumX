package dev.powertodiumx.storage;

import java.util.Optional;
import java.util.Set;

public interface KeyValueStore {
    Optional<String> get(String key);

    void put(String key, String value);

    boolean remove(String key);

    boolean contains(String key);

    Set<String> keys();

    int size();
}
