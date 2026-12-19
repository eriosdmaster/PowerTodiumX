package org.powertodium.server.gameplay;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BiomeRuntimeTest {
    private static final ObjectMapper JSON=new ObjectMapper();
    @Test void samplesOnlyRegisteredBiomeIdentifiersAndReturnsClimateAndTags()throws Exception{
        var registry=JSON.readTree("""
            {
              "minecraft:plains":{"minecraft:climate":{"temperature":0.8,"downfall":0.4},"minecraft:tags":{"tags":["overworld","plains"]}},
              "minecraft:desert":{"minecraft:climate":{"temperature":2.0,"downfall":0.0},"minecraft:tags":{"tags":["overworld","desert"]}},
              "minecraft:nether_wastes":{"minecraft:climate":{"temperature":2.0,"downfall":0.0},"minecraft:tags":{"tags":["nether"]}},
              "minecraft:the_end":{"minecraft:climate":{"temperature":0.5,"downfall":0.5},"minecraft:tags":{"tags":["the_end"]}}
            }
            """);
        BiomeRuntime runtime=new BiomeRuntime(registry,12345L);
        assertEquals(4,runtime.types().size());
        assertTrue(runtime.types().stream().anyMatch(biome->biome.id().equals("minecraft:plains")&&biome.tags().contains("plains")));
        assertEquals("minecraft:nether_wastes",runtime.at("minecraft:nether",0,0).id());
        assertEquals("minecraft:the_end",runtime.at("minecraft:the_end",0,0).id());
        assertTrue(runtime.types().stream().anyMatch(biome->biome.id().equals(runtime.at("minecraft:overworld",100,-200).id())));
    }
    @Test void samplingIsDeterministicForSeedAndCoordinates()throws Exception{
        var registry=JSON.readTree("""
            {"minecraft:plains":{},"minecraft:forest":{},"minecraft:desert":{}}
            """);
        BiomeRuntime first=new BiomeRuntime(registry,99),second=new BiomeRuntime(registry,99),different=new BiomeRuntime(registry,100);
        assertEquals(first.at("minecraft:overworld",125,-400),second.at("minecraft:overworld",125,-400));
        assertNotNull(different.at("minecraft:overworld",125,-400));
    }
}
