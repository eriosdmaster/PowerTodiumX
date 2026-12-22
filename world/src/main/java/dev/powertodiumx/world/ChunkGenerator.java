package dev.powertodiumx.world;

@FunctionalInterface
public interface ChunkGenerator {
    Chunk generate(ChunkPos pos, WorldSettings settings);
}
