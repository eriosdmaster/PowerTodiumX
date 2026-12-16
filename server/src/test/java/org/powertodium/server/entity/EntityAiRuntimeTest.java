package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;
import static org.junit.jupiter.api.Assertions.*;

class EntityAiRuntimeTest {
    @Test void acquiresTargetNavigatesAndAppliesMeleeDamage() throws Exception {
        var json=new ObjectMapper().readTree("""
          {"minecraft:entity":{"description":{"identifier":"demo:hunter"},
           "components":{"minecraft:movement":{"value":0.25},"minecraft:attack":{"damage":3},
             "minecraft:behavior.nearest_attackable_target":{"priority":1},
             "minecraft:behavior.melee_attack":{"priority":2}}}}
          """);
        var definition=EntityDefinition.fromJson(json);
        var registry=new EntityRegistry(new EntityComponentRegistry(),new EntitySpawnRuleRegistry());
        registry.register(definition);
        var runtime=new EntityRuntime(registry,RandomGenerator.getDefault());
        List<Double> damage=new ArrayList<>();
        EntityWorldAccess world=new EntityWorldAccess(){
            public boolean isPassable(int x,int y,int z){return true;}
            public List<LivingTarget> livingTargets(double x,double y,double z,double radius){
                return List.of(new LivingTarget("player-1",2.5,64,0.5,20,true,true,"player"));
            }
            public void applyDamage(String id,double amount,UUID source){damage.add(amount);}
        };
        EntityActor hunter=runtime.spawn("demo:hunter",0.5,64,0.5,world);
        for(int i=0;i<100;i++)runtime.tick(world);
        assertTrue(hunter.x()>1.0,"hunter should move toward its target");
        assertFalse(damage.isEmpty(),"hunter should eventually attack");
        assertEquals(3.0,damage.get(0));
    }
}
