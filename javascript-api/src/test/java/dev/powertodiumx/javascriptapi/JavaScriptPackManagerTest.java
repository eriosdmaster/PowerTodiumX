package dev.powertodiumx.javascriptapi;

import dev.powertodiumx.block.Block;
import dev.powertodiumx.entity.Entity;
import dev.powertodiumx.entity.EntityRegistry;
import dev.powertodiumx.entity.EntityType;
import dev.powertodiumx.entity.Vector3;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.inventory.Inventory;
import dev.powertodiumx.player.GameMode;
import dev.powertodiumx.player.Player;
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
import dev.powertodiumx.world.Weather;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
             JavaScriptPackManager manager = new JavaScriptPackManager(temp.resolve("packs"), new EventBus(),
                     new PlayerRegistry(), worlds, scheduler)) {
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
    void bridgesEntitiesPlayersWeatherSpawnAndDelayedTasks() throws Exception {
        UUID entityId = UUID.randomUUID();
        UUID removedEntityId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        Path packs = temp.resolve("entity-packs");
        createPack(packs.resolve("entities"), "entities-uuid", null, """
                const {world, system} = require('@minecraft/server');
                const dimension = world.getDimension('overworld');
                dimension.setWeather('rain');
                dimension.setSpawn({x: 4, y: 65, z: 4});
                dimension.setBlock({x: 1, y: 64, z: 1}, {typeId: 'minecraft:stone'});
                const removed = dimension.breakBlock({x: 1, y: 64, z: 1});
                if (!removed || removed.typeId !== 'minecraft:stone') throw new Error('breakBlock failed');
                const entity = world.getEntity('%s');
                if (!entity || entity.typeId !== 'minecraft:zombie') throw new Error('entity lookup failed');
                entity.teleport({x: 1.5, y: 64, z: 2.5});
                entity.damage(5);
                entity.heal(2);
                entity.setDynamicProperty('nested', {value: 7});
                if (entity.getDynamicProperty('nested').value !== 7) throw new Error('typed property failed');
                entity.setDynamicProperty('nested', null);
                if (entity.getDynamicProperty('nested') !== null) throw new Error('property removal failed');
                const player = world.getPlayer('%s');
                if (!player || player.name !== 'Alex' || player.location.x !== 1) throw new Error('player snapshot failed');
                if (world.getPlayers()[0].gameMode !== 'survival') throw new Error('player list failed');
                world.getEntity('%s').remove();
                system.run(() => dimension.setBlock({x: 2, y: 64, z: 2}, {typeId: 'minecraft:dirt'}), 1);
                """.formatted(entityId, playerId, removedEntityId));

        WorldManager worlds = new WorldManager();
        World world = new World("world", new WorldSettings(1, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-100, 100, -100, 100));
        worlds.createWorld(world);
        world.loadChunk(new ChunkPos(0, 0), (pos, settings) -> new Chunk(pos));
        EntityRegistry entities = new EntityRegistry();
        Entity entity = new Entity(entityId, new EntityType("minecraft:zombie"), Vector3.ZERO, 20);
        entities.register(entity);
        entities.register(new Entity(removedEntityId, new EntityType("minecraft:zombie"), Vector3.ZERO, 20));
        PlayerRegistry players = new PlayerRegistry();
        players.register(new Player(playerId, "Alex", GameMode.SURVIVAL, new Vector3(1, 64, 1), new Inventory(36)));
        try (ServerScheduler scheduler = new ServerScheduler("javascript-entities");
             JavaScriptPackManager manager = new JavaScriptPackManager(packs, new EventBus(), players,
                     worlds, scheduler, entities)) {
            manager.loadAll();
            assertEquals(Weather.RAIN, world.getWeather());
            assertEquals(new BlockPos(4, 65, 4), world.getSpawn());
            assertEquals(new Vector3(1.5, 64, 2.5), entity.getPosition());
            assertEquals(17, entity.getHealth());
            assertEquals(1, entities.size());
            assertEquals(java.util.Optional.empty(), world.getBlock(new BlockPos(1, 64, 1)));
            awaitBlock(world, new BlockPos(2, 64, 2), "minecraft:dirt");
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
             JavaScriptPackManager manager = new JavaScriptPackManager(packs, new EventBus(),
                     new PlayerRegistry(), worlds, scheduler)) {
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

    private static void awaitBlock(World world, BlockPos position, String expected) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (expected.equals(world.getBlock(position).map(Block::id).orElse(null))) return;
            Thread.sleep(20);
        }
        assertEquals(expected, world.getBlock(position).orElseThrow().id());
    }

    private static void awaitTime(World world, long expected) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (world.getTime() == expected) return;
            Thread.sleep(20);
        }
        assertEquals(expected, world.getTime());
    }
}
