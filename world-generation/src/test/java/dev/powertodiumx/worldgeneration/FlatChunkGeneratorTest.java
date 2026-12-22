package dev.powertodiumx.worldgeneration;

import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.WorldSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FlatChunkGeneratorTest {
    @Test
    void generatesFlatLayers() {
        FlatChunkGenerator generator = new FlatChunkGenerator(4);
        ChunkPos pos = new ChunkPos(1, -1);

        Chunk chunk = generator.generate(pos, new WorldSettings(1, Dimension.OVERWORLD, true));

        assertEquals(16 * 16 * 4, chunk.size());
        assertEquals("minecraft:grass", chunk.getBlock(new BlockPos(16, 3, -16)).orElseThrow().id());
        assertEquals("minecraft:dirt", chunk.getBlock(new BlockPos(16, 2, -16)).orElseThrow().id());
        assertEquals("minecraft:stone", chunk.getBlock(new BlockPos(16, 0, -16)).orElseThrow().id());
    }

    @Test
    void rejectsInvalidHeight() {
        assertThrows(IllegalArgumentException.class, () -> new FlatChunkGenerator(0));
    }
}
