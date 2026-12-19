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

    @Test void appliesAndExpiresTimedEntityEffects() throws Exception {
        EntityDefinition definition=EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:effect_mob"},
             "components":{"minecraft:health":{"value":20,"max":20}}}}
            """));
        EntityRegistry registry=new EntityRegistry(new EntityComponentRegistry(),new EntitySpawnRuleRegistry());registry.register(definition);
        EntityRuntime runtime=new EntityRuntime(registry,RandomGenerator.getDefault());
        List<EntityActor.EffectState> added=new ArrayList<>(),removed=new ArrayList<>();
        boolean[] cancelled={true};
        EntityWorldAccess world=new EntityWorldAccess(){
            @Override public boolean isPassable(int x,int y,int z){return true;}
            @Override public List<LivingTarget> livingTargets(double x,double y,double z,double radius){return List.of();}
            @Override public void applyDamage(String targetId,double amount,java.util.UUID sourceEntity){}
            @Override public boolean cancelDamage(EntityActor actor,double damage,String cause){return cancelled[0];}
            @Override public void applyEffect(EntityActor actor,EntityActor.EffectState effect){added.add(effect);}
            @Override public void removeEffect(EntityActor actor,EntityActor.EffectState effect){removed.add(effect);}
        };
        EntityActor actor=runtime.spawn("demo:effect_mob",0,64,0,world);
        assertFalse(runtime.damage(actor.id(),5,world,"script"));assertEquals(20,actor.health());
        cancelled[0]=false;assertTrue(runtime.damage(actor.id(),5,world,"script"));assertEquals(15,actor.health());
        assertTrue(runtime.addEffect(actor.id(),"speed",2,1,true,false,world));
        assertEquals(1,added.size());assertEquals("minecraft:speed",added.get(0).typeId());
        assertEquals(1,runtime.effect(actor.id(),"minecraft:speed").amplifier());
        assertEquals(1,runtime.effects(actor.id()).size());
        runtime.tick(world);assertEquals(1,runtime.effect(actor.id(),"speed").durationTicks());
        runtime.tick(world);assertNull(runtime.effect(actor.id(),"speed"));assertEquals(1,removed.size());
        assertFalse(runtime.addEffect(actor.id(),"not_an_effect",20,0,false,true,world));
    }

    @Test void rejectsDuplicateEntityIdentifiers() throws Exception {
        EntityDefinition definition = EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:duplicate"}}}
            """));
        EntityRegistry registry = new EntityRegistry(new EntityComponentRegistry(), new EntitySpawnRuleRegistry());
        registry.register(definition);
        assertThrows(IllegalArgumentException.class, () -> registry.register(definition));
    }

    @Test void behaviorEntitySnapshotsRestoreStableIdentityHealthTagsPropertiesAndEffects()throws Exception{
        EntityDefinition definition=EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:persistent"},
             "components":{"minecraft:health":{"value":20,"max":30},"minecraft:movement":{"value":0.25}}}}
            """));
        EntityRegistry registry=new EntityRegistry(new EntityComponentRegistry(),new EntitySpawnRuleRegistry());registry.register(definition);
        EntityWorldAccess world=new EntityWorldAccess(){
            @Override public boolean isPassable(int x,int y,int z){return true;}
            @Override public List<LivingTarget> livingTargets(double x,double y,double z,double radius){return List.of();}
            @Override public void applyDamage(String targetId,double amount,java.util.UUID sourceEntity){}
            @Override public boolean cancelDamage(EntityActor actor,double damage,String cause){return false;}
        };
        EntityRuntime first=new EntityRuntime(registry,RandomGenerator.getDefault());
        EntityActor actor=first.spawn("demo:persistent",12.5,70,-8.25,world);
        actor.setHealth(9);actor.addTag("quest_mob");actor.setDynamicProperty("quest:stage",3);
        actor.setComponentValue("minecraft:movement","value",0.4);
        assertTrue(first.addEffect(actor.id(),"speed",120,2,false,true,world));
        EntityRuntime restored=new EntityRuntime(registry,RandomGenerator.getDefault());
        assertEquals(1,restored.restoreSnapshots(first.snapshots()));
        EntityActor loaded=restored.entity(actor.id());
        assertNotNull(loaded);assertEquals(actor.id(),loaded.id());assertEquals("demo:persistent",loaded.identifier());
        assertEquals(12.5,loaded.x());assertEquals(70,loaded.y());assertEquals(-8.25,loaded.z());assertEquals(9,loaded.health());
        assertTrue(loaded.hasTag("quest_mob"));assertEquals(3,loaded.dynamicProperty("quest:stage"));
        assertEquals(0.4,loaded.componentValue("minecraft:movement","value"));
        assertEquals(120,loaded.effect("minecraft:speed").durationTicks());
    }

    @Test void entityImpulseIntegratesVelocityAndClearVelocityStopsIt()throws Exception{
        EntityDefinition definition=EntityDefinition.fromJson(JSON.readTree("""
            {"minecraft:entity":{"description":{"identifier":"demo:impulse"},
             "components":{"minecraft:health":{"value":20,"max":20},"minecraft:collision_box":{"width":0.6,"height":1.8}}}}
            """));
        EntityRegistry registry=new EntityRegistry(new EntityComponentRegistry(),new EntitySpawnRuleRegistry());registry.register(definition);
        EntityWorldAccess world=new EntityWorldAccess(){
            @Override public boolean isPassable(int x,int y,int z){return true;}
            @Override public List<LivingTarget> livingTargets(double x,double y,double z,double radius){return List.of();}
            @Override public void applyDamage(String targetId,double amount,java.util.UUID sourceEntity){}
            @Override public boolean cancelDamage(EntityActor actor,double damage,String cause){return false;}
        };
        EntityRuntime runtime=new EntityRuntime(registry,RandomGenerator.getDefault());
        EntityActor actor=runtime.spawn("demo:impulse",0,64,0,world);
        assertTrue(runtime.applyImpulse(actor.id(),1,0.5,0));
        assertEquals(1,actor.velocity().x());assertEquals(0.5,actor.velocity().y());
        runtime.tick(world);assertTrue(actor.x()>0);assertTrue(actor.y()>64);
        assertTrue(runtime.clearVelocity(actor.id()));assertEquals(0,actor.velocity().x());assertEquals(0,actor.velocity().y());
    }
}
