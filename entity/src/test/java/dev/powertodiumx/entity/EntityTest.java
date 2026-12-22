package dev.powertodiumx.entity;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityTest {
    @Test
    void damageAndHealRespectLifecycle() {
        Entity entity = entity();

        entity.damage(5);
        assertEquals(15.0, entity.getHealth(), 0.0001);
        entity.heal(30);
        assertEquals(20.0, entity.getHealth(), 0.0001);
        entity.damage(50);
        assertEquals(0.0, entity.getHealth(), 0.0001);
        assertEquals(EntityState.DEAD, entity.getState());
        entity.heal(10);
        assertEquals(0.0, entity.getHealth(), 0.0001);
    }

    @Test
    void movementMetadataAndAttributesAreAvailable() {
        Entity entity = entity();

        entity.move(new Vector3(1, 2, 3));
        entity.setMetadata("custom", "value");
        entity.setAttribute("speed", 2.0);

        assertEquals(new Vector3(1, 2, 3), entity.getPosition());
        assertEquals(Optional.of("value"), entity.getMetadata("custom"));
        assertEquals(2.0, entity.getAttribute("speed").orElseThrow(), 0.0001);
        entity.teleport(Vector3.ZERO);
        assertEquals(Vector3.ZERO, entity.getPosition());
    }

    @Test
    void snapshotRoundTripPreservesState() {
        Entity original = entity();
        original.setMetadata("custom", "value");
        original.setAttribute("speed", 2.0);
        original.damage(5);

        EntitySnapshot snapshot = original.toSnapshot();
        Entity restored = new Entity(snapshot);

        assertEquals(snapshot, restored.toSnapshot());
        assertEquals(original.getId(), restored.getId());
        assertEquals(original.getHealth(), restored.getHealth(), 0.0001);
    }

    private static Entity entity() {
        return new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
    }
}
