package dev.powertodiumx.entity;

import dev.powertodiumx.utilities.Preconditions;

public record Vector3(double x, double y, double z) {
    public static final Vector3 ZERO = new Vector3(0, 0, 0);

    public Vector3 add(Vector3 other) {
        Preconditions.requireNonNull(other, "other");
        return new Vector3(x + other.x, y + other.y, z + other.z);
    }
}
