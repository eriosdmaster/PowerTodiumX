package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

public record Enchantment(String id, int maxLevel) {
    public Enchantment {
        Preconditions.requireNotBlank(id, "id");
        if (maxLevel < 1) {
            throw new IllegalArgumentException("maxLevel must be positive");
        }
    }
}
