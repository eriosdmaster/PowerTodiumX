package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class EntityRegistry {
    private final Map<UUID, Entity> entities = new ConcurrentHashMap<>();

    public void register(Entity entity) {
        Preconditions.requireNonNull(entity, "entity");
        Entity existing = entities.putIfAbsent(entity.getId(), entity);
        if (existing != null) {
            throw new IllegalArgumentException("Entity already registered: " + entity.getId());
        }
    }

    public Optional<Entity> get(UUID id) {
        Preconditions.requireNonNull(id, "id");
        return Optional.ofNullable(entities.get(id));
    }

    public Entity require(UUID id) {
        Preconditions.requireNonNull(id, "id");
        Entity entity = entities.get(id);
        if (entity == null) {
            throw new IllegalArgumentException("Unknown entity: " + id);
        }
        return entity;
    }

    public boolean unregister(UUID id) {
        Preconditions.requireNonNull(id, "id");
        Entity removed = entities.remove(id);
        if (removed == null) {
            return false;
        }
        removed.remove();
        return true;
    }

    public Set<UUID> ids() {
        return entities.keySet().stream()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    public int size() {
        return entities.size();
    }
}
