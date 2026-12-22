package dev.powertodiumx.player;

import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.utilities.Preconditions;

import java.util.UUID;

public record Player(UUID id, String name, GameMode gameMode, Vector3 position, Inventory inventory) {
    public Player {
        Preconditions.requireNonNull(id, "id");
        Preconditions.requireNotBlank(name, "name");
        Preconditions.requireNonNull(gameMode, "gameMode");
        Preconditions.requireNonNull(position, "position");
        Preconditions.requireNonNull(inventory, "inventory");
    }

    public Player withGameMode(GameMode newGameMode) {
        return new Player(id, name, newGameMode, position, inventory);
    }

    public Player withPosition(Vector3 newPosition) {
        return new Player(id, name, gameMode, newPosition, inventory);
    }
}
