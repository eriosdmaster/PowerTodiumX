package dev.powertodiumx.block;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class BlockRegistry {
    private final Map<String, Block> blocks = new ConcurrentHashMap<>();

    public void register(Block block) {
        Preconditions.requireNonNull(block, "block");
        Block existing = blocks.putIfAbsent(block.id(), block);
        if (existing != null) {
            throw new IllegalArgumentException("Block already registered: " + block.id());
        }
    }

    public Optional<Block> get(String id) {
        Preconditions.requireNotBlank(id, "id");
        return Optional.ofNullable(blocks.get(id));
    }

    public Block require(String id) {
        Preconditions.requireNotBlank(id, "id");
        Block block = blocks.get(id);
        if (block == null) {
            throw new IllegalArgumentException("Unknown block: " + id);
        }
        return block;
    }

    public boolean unregister(String id) {
        Preconditions.requireNotBlank(id, "id");
        return blocks.remove(id) != null;
    }

    public Set<String> ids() {
        return blocks.keySet().stream()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    public int size() {
        return blocks.size();
    }
}
