package dev.powertodiumx.world;

import dev.powertodiumx.utilities.Preconditions;

public record WorldSettings(long seed, Dimension dimension, boolean structures) {
    public WorldSettings {
        Preconditions.requireNonNull(dimension, "dimension");
    }
}
