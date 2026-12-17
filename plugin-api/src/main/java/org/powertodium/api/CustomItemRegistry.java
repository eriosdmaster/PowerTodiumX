package org.powertodium.api;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe registry shared by plugin bootstrap and server runtime. */
public final class CustomItemRegistry {
    private final Map<String, CustomItemDefinition> definitions = new ConcurrentHashMap<>();
    public void register(CustomItemDefinition definition) {
        if (definitions.putIfAbsent(definition.identifier(), definition) != null)
            throw new IllegalStateException("Custom item already registered: " + definition.identifier());
    }
    public CustomItemDefinition get(String identifier) { return definitions.get(identifier); }
    public boolean contains(String identifier) { return definitions.containsKey(identifier); }
    public Collection<CustomItemDefinition> all() { return java.util.List.copyOf(definitions.values()); }
    public int size() { return definitions.size(); }
}