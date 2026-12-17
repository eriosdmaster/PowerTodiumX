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
}
