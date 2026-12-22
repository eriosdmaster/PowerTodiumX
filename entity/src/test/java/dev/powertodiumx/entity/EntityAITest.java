package dev.powertodiumx.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntityAITest {
    @Test
    void movesTowardsTargetWithoutOvershooting() {
        Entity entity = new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
        MoveTowardsTargetAI ai = new MoveTowardsTargetAI(new Vector3(2, 0, 0), 1);

        ai.tick(entity);
        assertEquals(new Vector3(1, 0, 0), entity.getPosition());
        ai.tick(entity);
        assertEquals(new Vector3(2, 0, 0), entity.getPosition());
        ai.tick(entity);
        assertEquals(new Vector3(2, 0, 0), entity.getPosition());
    }

    @Test
    void rejectsInvalidSpeed() {
        assertThrows(IllegalArgumentException.class, () -> new MoveTowardsTargetAI(Vector3.ZERO, 0));
    }
}
