package dev.powertodiumx.world;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.utilities.Preconditions;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FileWorldStorage implements WorldStorage {
    private static final int MAGIC = 0x50575831;
    private static final int VERSION = 1;

    private final Path directory;

    public FileWorldStorage(Path directory) throws IOException {
        this.directory = Preconditions.requireNonNull(directory, "directory").toAbsolutePath();
        Files.createDirectories(this.directory);
    }

    @Override
    public void save(World world) throws IOException {
        Preconditions.requireNonNull(world, "world");
        Path target = resolveWorldFile(world.getName());
        Path temporary = Files.createTempFile(directory, "world-", ".tmp");
        try {
            try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(temporary))) {
                writeWorld(output, world);
            }
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Override
    public World load(String name) throws IOException {
        Path source = resolveWorldFile(name);
        if (Files.notExists(source)) {
            throw new IOException("World file not found: " + source);
        }
        try (DataInputStream input = new DataInputStream(Files.newInputStream(source))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("Invalid world file: " + source);
            }
            if (input.readInt() != VERSION) {
                throw new IOException("Unsupported world version: " + source);
            }
            String worldName = input.readUTF();
            if (!worldName.equals(name)) {
                throw new IOException("World name mismatch in file: " + source);
            }
            WorldSettings settings = new WorldSettings(input.readLong(), Dimension.valueOf(input.readUTF()), input.readBoolean());
            long time = input.readLong();
            Weather weather = Weather.valueOf(input.readUTF());
            BlockPos spawn = readBlockPos(input);
            WorldBorder border = new WorldBorder(input.readInt(), input.readInt(), input.readInt(), input.readInt());
            World world = new World(worldName, settings, spawn, border);
            world.setTime(time);
            world.setWeather(weather);
            int chunkCount = input.readInt();
            for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
                ChunkPos chunkPos = new ChunkPos(input.readInt(), input.readInt());
                Chunk chunk = world.loadChunk(chunkPos, (pos, ignored) -> new Chunk(pos));
                int blockCount = input.readInt();
                for (int blockIndex = 0; blockIndex < blockCount; blockIndex++) {
                    BlockPos blockPos = readBlockPos(input);
                    String id = input.readUTF();
                    Map<String, String> states = readStringMap(input);
                    Map<String, String> properties = readStringMap(input);
                    chunk.setBlock(blockPos, new Block(id, states, properties));
                }
            }
            return world;
        }
    }

    private Path resolveWorldFile(String name) {
        Preconditions.requireNotBlank(name, "name");
        if (name.contains("/") || name.contains("\\")) {
            throw new IllegalArgumentException("World name must not contain path separators: " + name);
        }
        return directory.resolve(name + ".bin");
    }

    private static void writeWorld(DataOutputStream output, World world) throws IOException {
        output.writeInt(MAGIC);
        output.writeInt(VERSION);
        output.writeUTF(world.getName());
        WorldSettings settings = world.getSettings();
        output.writeLong(settings.seed());
        output.writeUTF(settings.dimension().name());
        output.writeBoolean(settings.structures());
        output.writeLong(world.getTime());
        output.writeUTF(world.getWeather().name());
        writeBlockPos(output, world.getSpawn());
        WorldBorder border = world.getBorder();
        output.writeInt(border.minX());
        output.writeInt(border.maxX());
        output.writeInt(border.minZ());
        output.writeInt(border.maxZ());
        List<ChunkPos> chunkPositions = new ArrayList<>(world.getLoadedChunks());
        output.writeInt(chunkPositions.size());
        for (ChunkPos chunkPos : chunkPositions) {
            Chunk chunk = world.getChunk(chunkPos).orElseThrow();
            output.writeInt(chunkPos.x());
            output.writeInt(chunkPos.z());
            List<Map.Entry<BlockPos, Block>> blocks = new ArrayList<>(chunk.getBlocks().entrySet());
            blocks.sort(Comparator.comparing((Map.Entry<BlockPos, Block> entry) -> entry.getKey().toString()));
            output.writeInt(blocks.size());
            for (Map.Entry<BlockPos, Block> entry : blocks) {
                BlockPos pos = entry.getKey();
                Block block = entry.getValue();
                output.writeInt(pos.x());
                output.writeInt(pos.y());
                output.writeInt(pos.z());
                output.writeUTF(block.id());
                writeStringMap(output, block.states());
                writeStringMap(output, block.properties());
            }
        }
    }

    private static void writeBlockPos(DataOutputStream output, BlockPos pos) throws IOException {
        output.writeInt(pos.x());
        output.writeInt(pos.y());
        output.writeInt(pos.z());
    }

    private static BlockPos readBlockPos(DataInputStream input) throws IOException {
        return new BlockPos(input.readInt(), input.readInt(), input.readInt());
    }

    private static void writeStringMap(DataOutputStream output, Map<String, String> map) throws IOException {
        output.writeInt(map.size());
        List<String> keys = new ArrayList<>(map.keySet());
        keys.sort(String::compareTo);
        for (String key : keys) {
            output.writeUTF(key);
            output.writeUTF(map.get(key));
        }
    }

    private static Map<String, String> readStringMap(DataInputStream input) throws IOException {
        int size = input.readInt();
        Map<String, String> map = new HashMap<>();
        for (int index = 0; index < size; index++) {
            map.put(input.readUTF(), input.readUTF());
        }
        return map;
    }
}
