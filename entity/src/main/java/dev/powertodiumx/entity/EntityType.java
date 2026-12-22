package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

public record EntityType(String id) {
    public EntityType {
        Preconditions.requireNotBlank(id, "id");
    }
}
