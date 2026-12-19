package org.powertodium.server.gameplay;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class StructureManagerTest {
    @Test void savesLoadsAndPlacesStructureWithRotation()throws Exception{
        var root=Files.createTempDirectory("powertodium-structures");
        var worldFile=root.resolve("world.dat");
        var structuresDir=root.resolve("structures");
        var first=new GameplayRuntime.BlockPosition(0,64,0);
        var second=new GameplayRuntime.BlockPosition(1,64,0);
        try(var world=new GameplayWorld(worldFile)){
            world.markChunkLoaded(0,0);
            world.setBlock(first,new GameplayRuntime.BlockState("minecraft:stone",1));
            world.setBlock(second,new GameplayRuntime.BlockState("minecraft:dirt",2));
            StructureManager manager=new StructureManager(structuresDir);
            assertTrue(manager.createFromWorld("demo:house",world,first,second));
        }
        try(var world=new GameplayWorld(worldFile)){
            world.markChunkLoaded(0,0);world.markChunkLoaded(1,1);
            StructureManager manager=new StructureManager(structuresDir);
            assertTrue(manager.ids().contains("demo:house"));
            assertTrue(manager.place("demo:house",world,new GameplayRuntime.BlockPosition(10,64,10),"90","none"));
            assertEquals("minecraft:stone",world.block(new GameplayRuntime.BlockPosition(10,64,10)).identifier());
            assertEquals("minecraft:dirt",world.block(new GameplayRuntime.BlockPosition(10,64,11)).identifier());
            assertTrue(manager.delete("demo:house"));
            assertNull(manager.get("demo:house"));
        }
    }
    @Test void rejectsInvalidStructureIdsAndOversizedRegions()throws Exception{
        var root=Files.createTempDirectory("powertodium-structures-invalid");
        try(var world=new GameplayWorld(root.resolve("world.dat"))){
            StructureManager manager=new StructureManager(root.resolve("structures"));
            assertThrows(IllegalArgumentException.class,()->manager.createFromWorld("../escape",world,new GameplayRuntime.BlockPosition(0,64,0),new GameplayRuntime.BlockPosition(1,64,0)));
            assertFalse(manager.createFromWorld("demo:huge",world,new GameplayRuntime.BlockPosition(0,0,0),new GameplayRuntime.BlockPosition(100,100,100)));
        }
    }
}
