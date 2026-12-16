package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class GameplayWorldTest {
    @Test void removedDefaultTerrainRemainsAirAfterReload()throws Exception{
        var file=Files.createTempDirectory("powertodium-world-air").resolve("world.dat");
        var floor=new GameplayRuntime.BlockPosition(0,63,0);
        try(var world=new GameplayWorld(file)){assertTrue(world.isSolid(floor));world.setBlock(floor,new GameplayRuntime.BlockState("minecraft:air",0));world.save();}
        try(var world=new GameplayWorld(file)){assertFalse(world.isSolid(floor));}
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
