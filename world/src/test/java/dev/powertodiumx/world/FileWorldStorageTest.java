package dev.powertodiumx.world;

import dev.powertodiumx.block.Block;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileWorldStorageTest {
    @TempDir
    Path tempDir;

    @Test
    void savesAndLoadsWorld() throws IOException {
        World world = new World("world", new WorldSettings(42, Dimension.OVERWORLD, true),
                new BlockPos(1, 64, 1), new WorldBorder(-10, 10, -10, 10));
        ChunkPos chunkPos = new ChunkPos(0, 0);
        BlockPos blockPos = new BlockPos(1, 2, 3);
        Block block = new Block("custom:block", Map.of("facing", "north"), Map.of("owner", "test"));
        world.loadChunk(chunkPos, (pos, settings) -> {
            Chunk chunk = new Chunk(pos);
            chunk.setBlock(blockPos, block);
            return chunk;
        });
        world.setTime(1234);
        world.setWeather(Weather.RAIN);
        FileWorldStorage storage = new FileWorldStorage(tempDir);

        storage.save(world);
        World loaded = storage.load("world");

        assertEquals(world.getName(), loaded.getName());
        assertEquals(world.getSettings(), loaded.getSettings());
        assertEquals(1234, loaded.getTime());
        assertEquals(Weather.RAIN, loaded.getWeather());
        assertEquals(world.getSpawn(), loaded.getSpawn());
        assertEquals(world.getBorder(), loaded.getBorder());
        assertEquals(Optional.of(block), loaded.getBlock(blockPos));
    }

    @Test
    void loadMissingWorldThrows() throws IOException {
        FileWorldStorage storage = new FileWorldStorage(tempDir);

        assertThrows(IOException.class, () -> storage.load("missing"));
    }

    @Test
    void rejectsPathsOutsideStorageDirectory() throws IOException {
        FileWorldStorage storage = new FileWorldStorage(tempDir);
        World world = new World("../outside", new WorldSettings(42, Dimension.OVERWORLD, true),
                new BlockPos(1, 64, 1), new WorldBorder(-10, 10, -10, 10));

        assertThrows(IllegalArgumentException.class, () -> storage.save(world));
        assertThrows(IllegalArgumentException.class, () -> storage.load("../outside"));
    }
}
