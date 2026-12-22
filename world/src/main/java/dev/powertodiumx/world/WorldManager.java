package dev.powertodiumx.world;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldManager {
    private final ConcurrentHashMap<String, World> worlds = new ConcurrentHashMap<>();
    private String activeWorld;

    public synchronized void createWorld(World world) {
        Preconditions.requireNonNull(world, "world");
        World existing = worlds.putIfAbsent(world.getName(), world);
        if (existing != null) {
            throw new IllegalArgumentException("World already exists: " + world.getName());
        }
        if (activeWorld == null) {
            activeWorld = world.getName();
        }
    }

    public synchronized boolean deleteWorld(String name) {
        Preconditions.requireNotBlank(name, "name");
        World removed = worlds.remove(name);
        if (removed == null) {
            return false;
        }
        if (name.equals(activeWorld)) {
            activeWorld = worlds.keySet().stream().sorted().findFirst().orElse(null);
        }
        return true;
    }

    public synchronized void loadWorld(String name) {
        requireWorld(name);
        activeWorld = name;
    }

    public synchronized Optional<World> getWorld(String name) {
        Preconditions.requireNotBlank(name, "name");
        return Optional.ofNullable(worlds.get(name));
    }

    public synchronized World requireWorld(String name) {
        Preconditions.requireNotBlank(name, "name");
        World world = worlds.get(name);
        if (world == null) {
            throw new IllegalArgumentException("Unknown world: " + name);
        }
        return world;
    }

    public synchronized Optional<World> getActiveWorld() {
        return activeWorld == null ? Optional.empty() : Optional.ofNullable(worlds.get(activeWorld));
    }

    public synchronized List<World> getWorlds() {
        return worlds.values().stream()
                .sorted(Comparator.comparing(World::getName))
                .toList();
    }

    public synchronized void teleport(String worldName, BlockPos position) {
        World world = requireWorld(worldName);
        world.setSpawn(position);
        activeWorld = worldName;
    }

    public synchronized int size() {
        return worlds.size();
    }
}
