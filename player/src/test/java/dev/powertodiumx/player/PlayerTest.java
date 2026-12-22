package dev.powertodiumx.player;

import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.inventory.Inventory;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlayerTest {
    @Test
    void updatesGameModeAndPosition() {
        Inventory inventory = new Inventory(36);
        Player player = new Player(UUID.randomUUID(), "Alex", GameMode.SURVIVAL, Vector3.ZERO, inventory);

        Player creative = player.withGameMode(GameMode.CREATIVE).withPosition(new Vector3(1, 2, 3));

        assertEquals(GameMode.CREATIVE, creative.gameMode());
        assertEquals(new Vector3(1, 2, 3), creative.position());
        assertSame(inventory, creative.inventory());
        assertEquals(GameMode.SURVIVAL, player.gameMode());
    }
}
