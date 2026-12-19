package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class GameplayWorldTest {
    @Test void removedDefaultTerrainRemainsAirAfterReload()throws Exception{
        var file=Files.createTempDirectory("powertodium-world-air").resolve("world.dat");
        GameplayRuntime.BlockPosition floor;
        try(var world=new GameplayWorld(file)){floor=new GameplayRuntime.BlockPosition(0,world.surfaceHeight(0,0),0);assertTrue(world.isSolid(floor));world.setBlock(floor,new GameplayRuntime.BlockState("minecraft:air",0));world.save();}
        try(var world=new GameplayWorld(file)){assertFalse(world.isSolid(floor));}
    }
    @Test void terrainIsSeededVariedAndPersistsWithEdits()throws Exception{
        var file=Files.createTempDirectory("powertodium-seeded").resolve("world.dat");
        int heightA,heightB;
        try(var world=new GameplayWorld(file,123456789L)){
            heightA=world.surfaceHeight(0,0);heightB=world.surfaceHeight(900,700);
            assertNotEquals(heightA,heightB);
            assertEquals("minecraft:grass_block",world.block(new GameplayRuntime.BlockPosition(0,heightA,0)).identifier());
            assertEquals("minecraft:bedrock",world.block(new GameplayRuntime.BlockPosition(0,-64,0)).identifier());
            world.setBlock(new GameplayRuntime.BlockPosition(1,heightA,0),new GameplayRuntime.BlockState("minecraft:diamond_block",77));
        }
        try(var loaded=new GameplayWorld(file,1L)){
            assertEquals(123456789L,loaded.seed());assertEquals(heightA,loaded.surfaceHeight(0,0));
            assertEquals("minecraft:diamond_block",loaded.block(new GameplayRuntime.BlockPosition(1,heightA,0)).identifier());
        }
    }
    @Test void modifiedAndGeneratedChunksPersistAsChecksummedChunkFiles()throws Exception{
        var file=Files.createTempDirectory("powertodium-chunk-files").resolve("world.dat");
        var block=new GameplayRuntime.BlockPosition(-1,70,17);
        try(var world=new GameplayWorld(file,99L)){
            world.markChunkLoaded(-1,1);
            world.setBlock(block,new GameplayRuntime.BlockState("minecraft:gold_block",88));
            world.save();
        }
        var chunkFile=file.resolveSibling(file.getFileName()+".chunks").resolve("-1_1.ptc");
        assertTrue(Files.isRegularFile(chunkFile));
        try(var loaded=new GameplayWorld(file)){
            assertTrue(loaded.isChunkLoaded(-1,1));
            assertEquals("minecraft:gold_block",loaded.block(block).identifier());
        }
    }
    @Test void skyAndBlockLightAreComputedFromTerrainAndEmitters()throws Exception{
        var file=Files.createTempDirectory("powertodium-light").resolve("world.dat");
        try(var world=new GameplayWorld(file,42L)){
            int surface=world.surfaceHeight(0,0);
            assertEquals(15,world.skyLightAt(0,319,0));
            assertEquals(0,world.skyLightAt(0,surface-1,0));
            world.setBlock(new GameplayRuntime.BlockPosition(0,80,0),new GameplayRuntime.BlockState("minecraft:torch",900));
            assertEquals(14,world.blockLightAt(0,80,0));
            assertTrue(world.blockLightAt(1,80,0)>0);
        }
    }
    @Test void typedWorldDynamicPropertiesPersistAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-world-properties").resolve("world.dat");
        try(var world=new GameplayWorld(file)){
            assertTrue(world.setDynamicProperty("test:coins",125));
            assertTrue(world.setDynamicProperty("test:enabled",true));
            assertTrue(world.setDynamicProperty("test:title","Champion"));
            assertTrue(world.setDynamicProperty("test:spawn",java.util.Map.of("x",12.5,"y",80.0,"z",-4.25)));
            assertFalse(world.setDynamicProperty("test:invalid",new Object()));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals(125.0,loaded.dynamicProperty("test:coins"));
            assertEquals(true,loaded.dynamicProperty("test:enabled"));
            assertEquals("Champion",loaded.dynamicProperty("test:title"));
            assertEquals(java.util.Map.of("x",12.5,"y",80.0,"z",-4.25),loaded.dynamicProperty("test:spawn"));
            assertEquals(4,loaded.dynamicPropertyIds().size());
            assertTrue(loaded.setDynamicProperty("test:coins",null));
            assertFalse(loaded.dynamicPropertyIds().contains("test:coins"));
        }
    }
    @Test void registeredWorldClockTimeAndPauseStatePersistAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-world-clocks").resolve("world.dat");
        try(var world=new GameplayWorld(file)){
            assertTrue(world.setWorldClockState("minecraft:overworld",48000,false));
            assertTrue(world.setWorldClockState("minigame:round",320,true));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals(new GameplayWorld.WorldClockData(48000,false),loaded.worldClockState("minecraft:overworld"));
            assertEquals(new GameplayWorld.WorldClockData(320,true),loaded.worldClockState("minigame:round"));
            loaded.retainWorldClockStates(java.util.Set.of("minecraft:overworld"));
            assertNull(loaded.worldClockState("minigame:round"));
        }
    }
    @Test void playerDynamicPropertiesPersistAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-player-properties").resolve("world.dat");
        var playerId=java.util.UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        try(var world=new GameplayWorld(file)){
            assertTrue(world.setPlayerDynamicProperty(playerId,"test:coins",250));
            assertTrue(world.setPlayerDynamicProperty(playerId,"test:vip",true));
            assertTrue(world.setPlayerDynamicProperty(playerId,"test:home",java.util.Map.of("x",10.0,"y",75.0,"z",2.0)));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals(250.0,loaded.playerDynamicProperty(playerId,"test:coins"));
            assertEquals(true,loaded.playerDynamicProperty(playerId,"test:vip"));
            assertEquals(java.util.Map.of("x",10.0,"y",75.0,"z",2.0),loaded.playerDynamicProperty(playerId,"test:home"));
            assertEquals(3,loaded.playerDynamicPropertyIds(playerId).size());
            assertTrue(loaded.setPlayerDynamicProperty(playerId,"test:coins",null));
            assertFalse(loaded.playerDynamicPropertyIds(playerId).contains("test:coins"));
            loaded.clearPlayerDynamicProperties(playerId);
            assertTrue(loaded.playerDynamicPropertyIds(playerId).isEmpty());
        }
    }
    @Test void entityDynamicPropertiesPersistByEntityUuidAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-entity-properties").resolve("world.dat");
        var entityId=java.util.UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
        try(var world=new GameplayWorld(file)){
            assertTrue(world.setEntityDynamicProperty(entityId,"test:rage",true));
            assertTrue(world.setEntityDynamicProperty(entityId,"test:damage",12.5));
            assertTrue(world.setEntityDynamicProperty(entityId,"test:home",java.util.Map.of("x",1.0,"y",70.0,"z",2.0)));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals(true,loaded.entityDynamicProperty(entityId,"test:rage"));
            assertEquals(12.5,loaded.entityDynamicProperty(entityId,"test:damage"));
            assertEquals(java.util.Map.of("x",1.0,"y",70.0,"z",2.0),loaded.entityDynamicProperty(entityId,"test:home"));
            assertEquals(3,loaded.entityDynamicPropertyIds(entityId).size());
            assertTrue(loaded.setEntityDynamicProperty(entityId,"test:rage",null));
            assertFalse(loaded.entityDynamicPropertyIds(entityId).contains("test:rage"));
            loaded.clearEntityDynamicProperties(entityId);
            assertTrue(loaded.entityDynamicPropertyIds(entityId).isEmpty());
        }
    }
    @Test void scoreboardObjectivesParticipantsScoresAndDisplaySlotsPersistAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-scoreboard").resolve("world.dat");
        try(var world=new GameplayWorld(file)){
            assertTrue(world.addScoreboardObjective("coins","Coins"));
            assertTrue(world.registerScoreboardParticipant("player:alex","Alex"));
            assertTrue(world.registerScoreboardParticipant("entity:boss","Boss"));
            assertTrue(world.setScoreboardScore("coins","player:alex",125));
            assertTrue(world.setScoreboardScore("coins","entity:boss",900));
            assertNull(world.setScoreboardDisplayObjective("sidebar","coins","descending"));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals("Coins",loaded.scoreboardObjective("coins").displayName());
            assertEquals(125,loaded.scoreboardScore("coins","player:alex"));
            assertEquals(900,loaded.scoreboardScore("coins","entity:boss"));
            assertEquals("Alex",loaded.scoreboardParticipantName("player:alex"));
            assertEquals("coins",loaded.scoreboardDisplayObjective("sidebar"));
            assertEquals("descending",loaded.scoreboardDisplaySortOrder("sidebar"));
            assertTrue(loaded.removeScoreboardObjective("coins"));
            assertNull(loaded.scoreboardDisplayObjective("sidebar"));
        }
    }
    @Test void blockChangesPersistAcrossRestart()throws Exception{
        var file=Files.createTempDirectory("powertodium-world").resolve("world.dat");
        var pos=new GameplayRuntime.BlockPosition(4,70,-2);
        try(var world=new GameplayWorld(file)){
            world.markChunkLoaded(0,-1);
            world.setBlock(pos,new GameplayRuntime.BlockState("minecraft:diamond_block",42));
            world.save();
        }
        try(var loaded=new GameplayWorld(file)){
            assertEquals("minecraft:diamond_block",loaded.block(pos).identifier());
            assertEquals(42,loaded.block(pos).runtimeId());
        }
    }

    @Test void behaviorPackEntitySnapshotsPersistAndRestoreFromWorldMetadata()throws Exception{
        var file=Files.createTempDirectory("powertodium-behavior-actors").resolve("world.dat");
        var id=java.util.UUID.fromString("123e4567-e89b-12d3-a456-426614174099");
        var actor=new org.powertodium.server.entity.EntityRuntime.PersistedEntity(id,"demo:guardian",4.5,72,-3.25,8.0,
                java.util.List.of("quest_mob"),java.util.Map.of("quest:stage",3.0),
                java.util.Map.of("minecraft:movement",java.util.Map.of("value",0.4)),
                java.util.List.of(new org.powertodium.server.entity.EntityActor.EffectState("minecraft:speed",1,2,120,false,true)));
        try(var world=new GameplayWorld(file)){world.setBehaviorEntitySnapshotSupplier(()->java.util.List.of(actor));world.save();}
        try(var loaded=new GameplayWorld(file)){
            var restored=loaded.persistedBehaviorEntities().stream().filter(value->value.id().equals(id)).findFirst().orElseThrow();
            assertEquals(actor,restored);
        }
    }

    @Test void blockContainerSlotsPersistAcrossWorldReload()throws Exception{
        var file=Files.createTempDirectory("powertodium-block-inventory").resolve("world.dat");
        var pos=new GameplayRuntime.BlockPosition(4,70,9);
        try(var world=new GameplayWorld(file)){
            world.setBlock(pos,new GameplayRuntime.BlockState("minecraft:chest",1));
            assertTrue(world.setBlockInventorySlot(pos,0,new GameplayRuntime.ItemStack("minecraft:diamond",12,3)));
            world.save();
        }
        try(var world=new GameplayWorld(file)){
            var slots=world.blockInventory(pos);assertEquals(27,slots.size());
            assertEquals(new GameplayRuntime.ItemStack("minecraft:diamond",12,3),slots.get(0));assertNull(slots.get(1));
            assertTrue(world.setBlockInventorySlot(pos,0,null));world.save();
        }
        try(var world=new GameplayWorld(file)){assertTrue(world.blockInventory(pos).stream().allMatch(java.util.Objects::isNull));}
    }

    @Test void explosionRespectsResistanceAndNeverDestroysBedrock()throws Exception{
        var file=Files.createTempDirectory("powertodium-explosion").resolve("world.dat");
        var dirt=new GameplayRuntime.BlockPosition(1,64,0);var bedrock=new GameplayRuntime.BlockPosition(0,63,0);
        try(var world=new GameplayWorld(file)){
            world.setBlock(dirt,new GameplayRuntime.BlockState("minecraft:dirt",1));
            world.setBlock(bedrock,new GameplayRuntime.BlockState("minecraft:bedrock",2));
            java.util.List<GameplayRuntime.BlockPosition> updates=new java.util.ArrayList<>();
            world.setBlockUpdateSink((position,state)->updates.add(position));
            int affected=world.explodeBlocks(new GameplayRuntime.BlockPosition(0,64,0),4,true);
            assertTrue(affected>0);assertEquals("minecraft:air",world.block(dirt).identifier());
            assertEquals("minecraft:bedrock",world.block(bedrock).identifier());assertTrue(updates.contains(dirt));
        }
    }

    @Test void overworldNetherAndEndWorldFilesRemainIsolated()throws Exception{
        var root=Files.createTempDirectory("powertodium-dimensions");
        var overworld=root.resolve("world.dat");var nether=root.resolve("DIM-1/world.dat");var end=root.resolve("DIM1/world.dat");
        var pos=new GameplayRuntime.BlockPosition(3,64,7);
        try(var ow=new GameplayWorld(overworld);var ne=new GameplayWorld(nether);var en=new GameplayWorld(end)){
            ow.setBlock(pos,new GameplayRuntime.BlockState("minecraft:stone",1));
            ne.setBlock(pos,new GameplayRuntime.BlockState("minecraft:netherrack",2));
            en.setBlock(pos,new GameplayRuntime.BlockState("minecraft:end_stone",3));
            ow.save();ne.save();en.save();
        }
        try(var ow=new GameplayWorld(overworld);var ne=new GameplayWorld(nether);var en=new GameplayWorld(end)){
            assertEquals("minecraft:stone",ow.block(pos).identifier());
            assertEquals("minecraft:netherrack",ne.block(pos).identifier());
            assertEquals("minecraft:end_stone",en.block(pos).identifier());
        }
    }

    @Test void netherAndEndUseDimensionSpecificTerrainAndBuildHeights()throws Exception{
        var root=Files.createTempDirectory("powertodium-dimension-terrain");
        try(var nether=new GameplayWorld(root.resolve("nether.dat"),GameplayWorld.DimensionType.NETHER);
            var end=new GameplayWorld(root.resolve("end.dat"),GameplayWorld.DimensionType.END)){
            assertEquals("minecraft:netherrack",nether.block(new GameplayRuntime.BlockPosition(0,64,0)).identifier());
            assertEquals("minecraft:bedrock",nether.block(new GameplayRuntime.BlockPosition(0,127,0)).identifier());
            assertFalse(nether.isInsideBuildHeight(-1));assertFalse(nether.isInsideBuildHeight(128));
            assertEquals("minecraft:end_stone",end.block(new GameplayRuntime.BlockPosition(0,60,0)).identifier());
            assertEquals("minecraft:bedrock",end.block(new GameplayRuntime.BlockPosition(0,0,0)).identifier());
            assertFalse(end.isInsideBuildHeight(-1));assertFalse(end.isInsideBuildHeight(256));
        }
    }
}
