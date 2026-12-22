package dev.powertodiumx.world;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class Chunk {
    private final ChunkPos pos;
    private final Map<BlockPos, Block> blocks = new ConcurrentHashMap<>();

    public Chunk(ChunkPos pos) {
        this.pos = Preconditions.requireNonNull(pos, "pos");
    }

    public ChunkPos getPos() {
        return pos;
    }

    public void setBlock(BlockPos pos, Block block) {
        Preconditions.requireNonNull(pos, "pos");
        Preconditions.requireNonNull(block, "block");
        if (!belongsToChunk(pos)) {
            throw new IllegalArgumentException("Block position does not belong to chunk " + this.pos);
        }
        blocks.put(pos, block);
    }

    public Optional<Block> getBlock(BlockPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        return Optional.ofNullable(blocks.get(pos));
    }

    public boolean removeBlock(BlockPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        return blocks.remove(pos) != null;
    }

    public Map<BlockPos, Block> getBlocks() {
        return Map.copyOf(blocks);
    }

    public int size() {
        return blocks.size();
    }

    private boolean belongsToChunk(BlockPos pos) {
        return (pos.x() >> 4) == this.pos.x() && (pos.z() >> 4) == this.pos.z();
    }
}
