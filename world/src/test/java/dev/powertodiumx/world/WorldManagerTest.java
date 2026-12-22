package dev.powertodiumx.world;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldManagerTest {
    @Test
    void createsAndSwitchesWorlds() {
        WorldManager manager = new WorldManager();
        manager.createWorld(world("a"));
        manager.createWorld(world("b"));

        assertEquals("a", manager.getActiveWorld().orElseThrow().getName());
        manager.loadWorld("b");

        assertEquals("b", manager.getActiveWorld().orElseThrow().getName());
        assertEquals(List.of("a", "b"), manager.getWorlds().stream().map(World::getName).toList());
        assertEquals(2, manager.size());
    }

    @Test
    void teleportChangesActiveWorldAndSpawn() {
        WorldManager manager = new WorldManager();
        manager.createWorld(world("a"));
        manager.createWorld(world("b"));

        manager.teleport("b", new BlockPos(5, 6, 7));

        assertEquals("b", manager.getActiveWorld().orElseThrow().getName());
        assertEquals(new BlockPos(5, 6, 7), manager.requireWorld("b").getSpawn());
    }

    @Test
    void deleteActiveWorldSelectsAnother() {
        WorldManager manager = new WorldManager();
        manager.createWorld(world("a"));
        manager.createWorld(world("b"));

        assertTrue(manager.deleteWorld("a"));
        assertEquals("b", manager.getActiveWorld().orElseThrow().getName());
        assertTrue(manager.deleteWorld("b"));
        assertTrue(manager.getActiveWorld().isEmpty());
    }

    @Test
    void rejectsUnknownWorld() {
        WorldManager manager = new WorldManager();

        assertThrows(IllegalArgumentException.class, () -> manager.requireWorld("missing"));
        assertThrows(IllegalArgumentException.class, () -> manager.loadWorld("missing"));
    }

    private static World world(String name) {
        return new World(name, new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
    }
}
