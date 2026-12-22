package dev.powertodiumx.world;

public record WorldBorder(int minX, int maxX, int minZ, int maxZ) {
    public WorldBorder {
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("World border minimum must not exceed maximum");
        }
    }
}
