package dev.powertodiumx.player;

import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.inventory.Inventory;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerRegistryTest {
    @Test
    void registersAndRetrievesPlayers() {
        PlayerRegistry registry = new PlayerRegistry();
        Player player = player();

        registry.register(player);

        assertEquals(Optional.of(player), registry.get(player.id()));
        assertEquals(player, registry.require(player.id()));
        assertEquals(Set.of(player.id()), registry.ids());
        assertEquals(1, registry.size());
        assertThrows(IllegalArgumentException.class, () -> registry.register(player));
    }

    @Test
    void unregistersPlayer() {
        PlayerRegistry registry = new PlayerRegistry();
        Player player = player();
        registry.register(player);

        assertTrue(registry.unregister(player.id()));
        assertTrue(registry.get(player.id()).isEmpty());
        assertEquals(0, registry.size());
    }

    @Test
    void requireRejectsUnknownPlayer() {
        PlayerRegistry registry = new PlayerRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.require(UUID.randomUUID()));
    }

    private static Player player() {
        return new Player(UUID.randomUUID(), "Alex", GameMode.SURVIVAL, Vector3.ZERO, new Inventory(36));
    }
}
