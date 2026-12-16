package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Set;
import java.util.random.RandomGenerator;
import static org.junit.jupiter.api.Assertions.*;

class EntitySpawnRuleRegistryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test void evaluatesBiomeLightDifficultyAndSurfaceConditions() throws Exception {
        EntitySpawnRuleRegistry registry = new EntitySpawnRuleRegistry();
        registry.register(null, JSON.readTree("""
            {"minecraft:spawn_rules":{
              "description":{"identifier":"demo:cave_beast","population_control":"monster"},
              "conditions":[{
                "minecraft:biome_filter":[{"test":"has_biome_tag","operator":"==","value":"overworld"}],
                "minecraft:brightness_filter":{"min":0,"max":7},
                "minecraft:difficulty_filter":{"min":"easy","max":"hard"},
                "minecraft:spawns_underground":{},
                "minecraft:weight":{"default":40},
                "minecraft:herd":{"min_size":1,"max_size":3,"event":"demo:spawn"}
              }]
            }}
            """));
        var valid = new EntitySpawnRuleRegistry.SpawnContext("minecraft:plains", Set.of("overworld"),
                2, 4, 20, false, "minecraft:stone");
        var invalidLight = new EntitySpawnRuleRegistry.SpawnContext("minecraft:plains", Set.of("overworld"),
                2, 12, 20, false, "minecraft:stone");
        assertEquals(1, registry.candidates("demo:cave_beast", valid).size());
        assertTrue(registry.candidates("demo:cave_beast", invalidLight).isEmpty());
        assertNotNull(registry.choose("demo:cave_beast", valid, RandomGenerator.getDefault()));
    }
}
