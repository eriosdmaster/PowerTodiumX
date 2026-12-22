package dev.powertodiumx.worldgeneration;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.utilities.Preconditions;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkGenerator;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.WorldSettings;

public final class FlatChunkGenerator implements ChunkGenerator {
    private final int height;

    public FlatChunkGenerator() {
        this(4);
    }

    public FlatChunkGenerator(int height) {
        if (height < 1) {
            throw new IllegalArgumentException("height must be positive");
        }
        this.height = height;
    }

    @Override
    public Chunk generate(ChunkPos pos, WorldSettings settings) {
        Preconditions.requireNonNull(pos, "pos");
        Preconditions.requireNonNull(settings, "settings");
        Chunk chunk = new Chunk(pos);
        Block stone = new Block("minecraft:stone");
        Block dirt = new Block("minecraft:dirt");
        Block grass = new Block("minecraft:grass");
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < height; y++) {
                    Block block = y == height - 1 ? grass : y == height - 2 ? dirt : stone;
                    chunk.setBlock(new BlockPos((pos.x() << 4) + x, y, (pos.z() << 4) + z), block);
                }
            }
        }
        return chunk;
    }

    public int getHeight() {
        return height;
    }
}
