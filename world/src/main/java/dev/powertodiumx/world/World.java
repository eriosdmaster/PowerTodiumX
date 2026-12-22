package dev.powertodiumx.world;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.utilities.Preconditions;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class World {
    private final String name;
    private final WorldSettings settings;
    private final WorldBorder border;
    private final Map<ChunkPos, Chunk> chunks = new ConcurrentHashMap<>();
    private long time;
    private Weather weather = Weather.CLEAR;
    private BlockPos spawn;

    public World(String name, WorldSettings settings, BlockPos spawn, WorldBorder border) {
        this.name = Preconditions.requireNotBlank(name, "name");
        this.settings = Preconditions.requireNonNull(settings, "settings");
        this.spawn = Preconditions.requireNonNull(spawn, "spawn");
        this.border = Preconditions.requireNonNull(border, "border");
    }

    public Chunk loadChunk(ChunkPos pos, ChunkGenerator generator) {
        Preconditions.requireNonNull(pos, "pos");
        Preconditions.requireNonNull(generator, "generator");
        return chunks.computeIfAbsent(pos, key -> {
            Chunk generated = generator.generate(key, settings);
            if (generated == null) {
                throw new IllegalStateException("Chunk generator returned null");
            }
            return generated;
        });
    }

    public Optional<Chunk> unloadChunk(ChunkPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        return Optional.ofNullable(chunks.remove(pos));
    }

    public Optional<Chunk> getChunk(ChunkPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        return Optional.ofNullable(chunks.get(pos));
    }

    public Set<ChunkPos> getLoadedChunks() {
        return chunks.keySet().stream()
                .sorted(Comparator.comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z))
                .collect(Collectors.toUnmodifiableSet());
    }

    public void setBlock(BlockPos pos, Block block) {
        Preconditions.requireNonNull(pos, "pos");
        Preconditions.requireNonNull(block, "block");
        ChunkPos chunkPos = new ChunkPos(pos.x() >> 4, pos.z() >> 4);
        Chunk chunk = chunks.get(chunkPos);
        if (chunk == null) {
            throw new IllegalStateException("Chunk not loaded: " + chunkPos);
        }
        chunk.setBlock(pos, block);
    }

    public Optional<Block> breakBlock(BlockPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        Chunk chunk = chunks.get(new ChunkPos(pos.x() >> 4, pos.z() >> 4));
        if (chunk == null) {
            return Optional.empty();
        }
        Optional<Block> removed = chunk.getBlock(pos);
        removed.ifPresent(block -> chunk.removeBlock(pos));
        return removed;
    }

    public void placeBlock(BlockPos pos, Block block) {
        Preconditions.requireNonNull(pos, "pos");
        Preconditions.requireNonNull(block, "block");
        if (getBlock(pos).isPresent()) {
            throw new IllegalStateException("Block position already occupied: " + pos);
        }
        setBlock(pos, block);
    }

    public Optional<Block> getBlock(BlockPos pos) {
        Preconditions.requireNonNull(pos, "pos");
        Chunk chunk = chunks.get(new ChunkPos(pos.x() >> 4, pos.z() >> 4));
        return chunk == null ? Optional.empty() : chunk.getBlock(pos);
    }

    public long getTime() {
        return time;
    }

    public void setTime(long time) {
        if (time < 0) {
            throw new IllegalArgumentException("time must not be negative");
        }
        this.time = time;
    }

    public Weather getWeather() {
        return weather;
    }

    public void setWeather(Weather weather) {
        this.weather = Preconditions.requireNonNull(weather, "weather");
    }

    public BlockPos getSpawn() {
        return spawn;
    }

    public void setSpawn(BlockPos spawn) {
        this.spawn = Preconditions.requireNonNull(spawn, "spawn");
    }

    public String getName() {
        return name;
    }

    public WorldSettings getSettings() {
        return settings;
    }

    public WorldBorder getBorder() {
        return border;
    }
}
