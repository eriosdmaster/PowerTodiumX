package dev.powertodiumx.javascriptapi;

import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.Chunk;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldBorder;
import dev.powertodiumx.world.WorldManager;
import dev.powertodiumx.world.WorldSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JavaScriptPackManagerTest {
    @TempDir
    Path temp;

    @Test
    void loadsBehaviorPackAndBridgesEventsTasksAndBlocks() throws Exception {
        Path pack = Files.createDirectories(temp.resolve("packs/example/scripts"));
        Files.writeString(pack.getParent().resolve("manifest.json"), """
                {
                  "header": {"uuid": "example-uuid", "version": [1, 0, 0]},
                  "modules": [{"type": "script", "language": "javascript", "entry": "main.js", "uuid": "example-module", "version": [1, 0, 0]}]
                }
                """);
        Files.writeString(pack.resolve("main.js"), """
                const { world, system } = require('@minecraft/server');
                system.run(() => {
                    const dimension = world.getDimension('overworld');
                    dimension.setBlock({x: 1, y: 64, z: 1}, {typeId: 'minecraft:stone'});
                    dimension.setTime(1234);
                });
                world.afterEvents.customEvent.subscribe(() => {
                    world.getDimension('overworld').setBlock(
                        {x: 2, y: 64, z: 2},
                        {typeId: 'minecraft:dirt', states: {facing: 'north'}}
                    );
                });
                """);

        WorldManager worlds = new WorldManager();
        World world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
        worlds.createWorld(world);
        world.loadChunk(new ChunkPos(0, 0), (pos, settings) -> new Chunk(pos));
        try (ServerScheduler scheduler = new ServerScheduler("javascript-test");
             JavaScriptPackManager manager = new JavaScriptPackManager(temp.resolve("packs"), JavaScriptRuntime.defaultExecutable(),
                     new EventBus(), new PlayerRegistry(), worlds, scheduler)) {
            manager.loadAll();
            awaitTime(world, 1234);
            assertEquals("minecraft:stone", world.getBlock(new BlockPos(1, 64, 1)).orElseThrow().id());

            manager.publishEvent("customEvent", Map.of("value", "test"));
            assertEquals("minecraft:dirt", world.getBlock(new BlockPos(2, 64, 2)).orElseThrow().id());
            assertEquals("north", world.getBlock(new BlockPos(2, 64, 2)).orElseThrow().getState("facing").orElseThrow());
            assertEquals(1, manager.getLoadedPacks().size());
        }
    }

    @Test
    void loadsDependenciesBeforeDependents() throws Exception {
        Path packs = temp.resolve("dependent-packs");
        createPack(packs.resolve("base"), "base-uuid", null,
                "const {world} = require('@minecraft/server');\n"
                        + "world.getDimension('overworld').setBlock({x: 3, y: 64, z: 3}, {typeId: 'minecraft:stone'});\n");
        createPack(packs.resolve("dependent"), "dependent-uuid", "base-uuid",
                "const {world} = require('@minecraft/server');\n"
                        + "const dimension = world.getDimension('overworld');\n"
                        + "const base = dimension.getBlock({x: 3, y: 64, z: 3});\n"
                        + "if (!base) throw new Error('dependency was not loaded');\n"
                        + "dimension.setBlock({x: 3, y: 64, z: 3}, {typeId: 'minecraft:dirt'});\n");
        WorldManager worlds = new WorldManager();
        World world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
        worlds.createWorld(world);
        world.loadChunk(new ChunkPos(0, 0), (pos, settings) -> new Chunk(pos));
        try (ServerScheduler scheduler = new ServerScheduler("javascript-dependencies");
             JavaScriptPackManager manager = new JavaScriptPackManager(packs, JavaScriptRuntime.defaultExecutable(),
                     new EventBus(), new PlayerRegistry(), worlds, scheduler)) {
            manager.loadAll();
            assertEquals(List.of("base", "dependent"), manager.getLoadedPacks());
            assertEquals("minecraft:dirt", world.getBlock(new BlockPos(3, 64, 3)).orElseThrow().id());
            assertThrows(IllegalStateException.class, () -> manager.unload("base"));
            manager.unload("dependent");
            manager.unload("base");
            assertEquals(List.of(), manager.getLoadedPacks());
        }
    }

    private void createPack(Path directory, String uuid, String dependency, String script) throws Exception {
        Files.createDirectories(directory.resolve("scripts"));
        String dependencies = dependency == null ? "[]" : "[{\"uuid\": \"" + dependency + "\", \"version\": [1, 0, 0]}]";
        Files.writeString(directory.resolve("manifest.json"), """
                {
                  "header": {"uuid": "%s", "version": [1, 0, 0]},
                  "modules": [{"type": "script", "language": "javascript", "entry": "main.js", "uuid": "%s-module", "version": [1, 0, 0]}],
                  "dependencies": %s
                }
                """.formatted(uuid, uuid, dependencies));
        Files.writeString(directory.resolve("scripts/main.js"), script);
    }

    private static void awaitTime(World world, long expected) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (world.getTime() == expected) return;
            Thread.sleep(20);
        }
        assertEquals(expected, world.getTime());
    }
}
