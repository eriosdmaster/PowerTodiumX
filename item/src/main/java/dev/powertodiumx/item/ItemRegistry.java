package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class ItemRegistry {
    private final Map<String, Item> items = new ConcurrentHashMap<>();

    public void register(Item item) {
        Preconditions.requireNonNull(item, "item");
        Item existing = items.putIfAbsent(item.id(), item);
        if (existing != null) {
            throw new IllegalArgumentException("Item already registered: " + item.id());
        }
    }

    public Optional<Item> get(String id) {
        Preconditions.requireNotBlank(id, "id");
        return Optional.ofNullable(items.get(id));
    }

    public Item require(String id) {
        Preconditions.requireNotBlank(id, "id");
        Item item = items.get(id);
        if (item == null) {
            throw new IllegalArgumentException("Unknown item: " + id);
        }
        return item;
    }

    public boolean unregister(String id) {
        Preconditions.requireNotBlank(id, "id");
        return items.remove(id) != null;
    }

    public Set<String> ids() {
        return items.keySet().stream()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    public int size() {
        return items.size();
    }
}
