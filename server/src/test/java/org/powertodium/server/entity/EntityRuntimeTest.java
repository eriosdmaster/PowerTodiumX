package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import static org.junit.jupiter.api.Assertions.*;

class EntityRuntimeTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test void loadsDefinitionComponentsGroupsAndProperties() throws Exception {
        EntityDefinition definition = EntityDefinition.fromJson(JSON.readTree("""
            {
              "format_version":"1.21.0",
              "minecraft:entity":{
                "description":{"identifier":"demo:guardian","is_summonable":true,
                  "properties":{"demo:mode":{"type":"enum","default":"calm","values":["calm","angry"]}}},
                "components":{"minecraft:health":{"value":30,"max":40},"minecraft:type_family":{"family":["monster","demo"]}},
                "component_groups":{"demo:angry":{"minecraft:attack":{"damage":8}}},
                "events":{"demo:rage":{"add":{"component_groups":["demo:angry"]}}}
              }
            }
            """));
        EntityInstance entity = new EntityInstance(definition, new EntityComponentRegistry());
        assertEquals("demo:guardian", entity.identifier());
        assertEquals(30.0, entity.health());
        assertEquals(40.0, entity.maxHealth());
        assertTrue(entity.families().contains("monster"));
        entity.setProperty("demo:mode", JSON.readTree("\"angry\""));
        assertEquals("angry", entity.property("demo:mode").asText());
        assertThrows(IllegalArgumentException.class,
                () -> entity.setProperty("demo:mode", JSON.getNodeFactory().numberNode(2)));
    }

    @Test void eventsAddAndRemoveGroupsAndEmitResponses() throws Exception {
        EntityDefinition definition = EntityDefinition.fromJson(JSON.readTree("""
            {
              "minecraft:entity":{
                "description":{"identifier":"demo:mob"},
                "components":{"minecraft:health":{"value":20,"max":20}},
                "component_groups":{"demo:enraged":{"minecraft:attack":{"damage":6}}},
                "events":{
                  "demo:enrage":{"sequence":[
                    {"add":{"component_groups":["demo:enraged"]}},
                    {"queue_command":{"command":"say enraged"}}
                  ]},
                  "demo:calm":{"remove":{"component_groups":["demo:enraged"]}}
                }
              }
            }
            """));
        EntityInstance entity = new EntityInstance(definition, new EntityComponentRegistry());
        List<EntityInstance.Action> actions = new ArrayList<>();
        entity.triggerEvent("demo:enrage", RandomGenerator.getDefault(), actions::add);
        assertTrue(entity.activeComponentGroups().contains("demo:enraged"));
        assertEquals(6.0, entity.attribute("minecraft:attack", 0));
        assertEquals(1, actions.size());
        entity.triggerEvent("demo:calm", RandomGenerator.getDefault(), actions::add);
        assertFalse(entity.activeComponentGroups().contains("demo:enraged"));
        assertEquals(0.0, entity.attribute("minecraft:attack", 0));
    }

    @Test void collisionAndPhysicsComponentsConfigureRuntimeDimensions() throws Exception {
        EntityDefinition definition=EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:wide"},
             "components":{"minecraft:collision_box":{"width":1.4,"height":2.5},
                           "minecraft:physics":{"has_gravity":false,"has_collision":false}}}}
            """));
        EntityInstance entity=new EntityInstance(definition,new EntityComponentRegistry());
        assertEquals(1.4,entity.collisionWidth(),0.0001);
        assertEquals(2.5,entity.collisionHeight(),0.0001);
        assertFalse(entity.hasGravity());
        assertFalse(entity.hasCollision());
    }

    @Test void rejectsDuplicateEntityIdentifiers() throws Exception {
        EntityDefinition definition = EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:duplicate"}}}
            """));
        EntityRegistry registry = new EntityRegistry(new EntityComponentRegistry(), new EntitySpawnRuleRegistry());
        registry.register(definition);
        assertThrows(IllegalArgumentException.class, () -> registry.register(definition));
    }
}
