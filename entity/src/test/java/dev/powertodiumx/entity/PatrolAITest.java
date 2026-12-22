package dev.powertodiumx.entity;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PatrolAITest {
    @Test
    void patrolsBetweenWaypoints() {
        Entity entity = new Entity(UUID.randomUUID(), new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
        PatrolAI ai = new PatrolAI(List.of(new Vector3(1, 0, 0), new Vector3(2, 0, 0)), 1);

        ai.tick(entity);
        assertEquals(new Vector3(1, 0, 0), entity.getPosition());
        assertEquals(1, ai.getCurrentWaypointIndex());
        ai.tick(entity);
        assertEquals(new Vector3(2, 0, 0), entity.getPosition());
        assertEquals(0, ai.getCurrentWaypointIndex());
        ai.tick(entity);
        assertEquals(new Vector3(1, 0, 0), entity.getPosition());
    }
}
