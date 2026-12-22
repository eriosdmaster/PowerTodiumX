package dev.powertodiumx.world;

import dev.powertodiumx.block.Block;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldTest {
    @Test
    void loadsAndUnloadsChunks() {
        World world = world("world");
        ChunkPos pos = new ChunkPos(0, 0);

        Chunk chunk = world.loadChunk(pos, (chunkPos, settings) -> new Chunk(chunkPos));

        assertEquals(pos, chunk.getPos());
        assertTrue(world.getChunk(pos).isPresent());
        assertEquals(Set.of(pos), world.getLoadedChunks());
        assertTrue(world.unloadChunk(pos).isPresent());
        assertTrue(world.getChunk(pos).isEmpty());
    }

    @Test
    void setsBlocksAndEnvironment() {
        World world = world("world");
        ChunkPos pos = new ChunkPos(0, 0);
        world.loadChunk(pos, (chunkPos, settings) -> new Chunk(chunkPos));
        BlockPos blockPos = new BlockPos(1, 1, 1);
        Block block = new Block("custom:block");

        world.setBlock(blockPos, block);
        world.setTime(1000);
        world.setWeather(Weather.RAIN);
        world.setSpawn(new BlockPos(1, 2, 3));

        assertEquals(Optional.of(block), world.getBlock(blockPos));
        assertEquals(1000, world.getTime());
        assertEquals(Weather.RAIN, world.getWeather());
        assertEquals(new BlockPos(1, 2, 3), world.getSpawn());
    }

    @Test
    void breaksAndPlacesBlocks() {
        World world = world("world");
        world.loadChunk(new ChunkPos(0, 0), (chunkPos, settings) -> new Chunk(chunkPos));
        BlockPos pos = new BlockPos(0, 0, 0);
        Block block = new Block("custom:block");

        world.placeBlock(pos, block);
        assertThrows(IllegalStateException.class, () -> world.placeBlock(pos, block));
        assertEquals(Optional.of(block), world.breakBlock(pos));
        assertTrue(world.getBlock(pos).isEmpty());
    }

    @Test
    void rejectsBlockInUnloadedChunk() {
        World world = world("world");

        assertThrows(IllegalStateException.class,
                () -> world.setBlock(new BlockPos(0, 0, 0), new Block("custom:block")));
    }

    @Test
    void chunkRejectsOutsideBlock() {
        Chunk chunk = new Chunk(new ChunkPos(0, 0));

        assertThrows(IllegalArgumentException.class,
                () -> chunk.setBlock(new BlockPos(16, 0, 0), new Block("custom:block")));
    }

    private static World world(String name) {
        return new World(name, new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
    }
}
