package dev.powertodiumx.entity;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityRegistryTest {
    @Test
    void registersAndRetrievesEntities() {
        EntityRegistry registry = new EntityRegistry();
        Entity entity = entity();

        registry.register(entity);

        assertEquals(Optional.of(entity), registry.get(entity.getId()));
        assertEquals(entity, registry.require(entity.getId()));
        assertEquals(Set.of(entity.getId()), registry.ids());
        assertEquals(1, registry.size());
        assertThrows(IllegalArgumentException.class, () -> registry.register(entity));
    }

    @Test
    void unregisterMarksEntityRemoved() {
        EntityRegistry registry = new EntityRegistry();
        Entity entity = entity();
        registry.register(entity);

        assertTrue(registry.unregister(entity.getId()));
        assertEquals(EntityState.REMOVED, entity.getState());
        assertTrue(registry.get(entity.getId()).isEmpty());
        assertEquals(0, registry.size());
    }

    @Test
    void requireRejectsUnknownEntity() {
        EntityRegistry registry = new EntityRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.require(UUID.randomUUID()));
    }

    private static Entity entity() {
        return new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
    }
}
