package org.powertodium.server.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Applies weighted spawn rules, herd events and global/per-identifier population limits. */
public final class EntitySpawnController {
    private final EntityRuntime runtime;
    private final EntitySpawnRuleRegistry rules;
    private final RandomGenerator random;
    private final int maxEntities,maxPerType;

    public EntitySpawnController(EntityRuntime runtime,EntitySpawnRuleRegistry rules,RandomGenerator random,
                                 int maxEntities,int maxPerType){
        if(maxEntities<1||maxPerType<1)throw new IllegalArgumentException("Spawn limits must be positive");
        this.runtime=runtime;this.rules=rules;this.random=random;this.maxEntities=maxEntities;this.maxPerType=maxPerType;
    }

    public List<EntityActor> attempt(String identifier,EntitySpawnRuleRegistry.SpawnContext context,
                                     double x,double y,double z,EntityWorldAccess world){
        if(runtime.entities().size()>=maxEntities||runtime.count(identifier)>=maxPerType)return List.of();
        EntitySpawnRuleRegistry.SpawnCandidate candidate=rules.choose(identifier,context,random);
        if(candidate==null)return List.of();
        int requested=candidate.minHerdSize()==candidate.maxHerdSize()?candidate.minHerdSize()
                :random.nextInt(candidate.minHerdSize(),candidate.maxHerdSize()+1);
        int amount=Math.min(requested,Math.min(maxEntities-runtime.entities().size(),maxPerType-runtime.count(identifier)));
        List<EntityActor> spawned=new ArrayList<>();
        for(int i=0;i<amount;i++){
            double offsetX=i==0?0:random.nextDouble(-2.0,2.0),offsetZ=i==0?0:random.nextDouble(-2.0,2.0);
            EntityActor actor=runtime.spawn(identifier,x+offsetX,y,z+offsetZ,world);
            if(candidate.spawnEvent()!=null)triggerIfDeclared(actor,candidate.spawnEvent(),world);
            if(candidate.herdEvent()!=null&&i>=candidate.eventSkipCount())triggerIfDeclared(actor,candidate.herdEvent(),world);
            spawned.add(actor);
        }
        return List.copyOf(spawned);
    }

    private void triggerIfDeclared(EntityActor actor,String event,EntityWorldAccess world){
        if(actor.instance().definition().events().containsKey(event))
            actor.instance().triggerEvent(event,random,action->world.executeAction(actor,action));
    }
}
