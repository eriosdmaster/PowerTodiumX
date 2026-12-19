package org.powertodium.server.entity;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.powertodium.server.behavior.LootTableRegistry;

/** Entity tick loop with target acquisition, bounded A* navigation, melee cooldowns and random stroll. */
public final class EntityRuntime {
    private final EntityRegistry registry;
    private final Map<UUID,EntityActor> entities=new LinkedHashMap<>();
    private final List<PersistedEntity> unresolvedSnapshots=new ArrayList<>();
    private final RandomGenerator random;
    private long tick;
    private static final Map<String,Integer> EFFECT_IDS=Map.ofEntries(
            Map.entry("minecraft:speed",1),Map.entry("minecraft:slowness",2),Map.entry("minecraft:haste",3),
            Map.entry("minecraft:mining_fatigue",4),Map.entry("minecraft:strength",5),Map.entry("minecraft:instant_health",6),
            Map.entry("minecraft:instant_damage",7),Map.entry("minecraft:jump_boost",8),Map.entry("minecraft:nausea",9),
            Map.entry("minecraft:regeneration",10),Map.entry("minecraft:resistance",11),Map.entry("minecraft:fire_resistance",12),
            Map.entry("minecraft:water_breathing",13),Map.entry("minecraft:invisibility",14),Map.entry("minecraft:blindness",15),
            Map.entry("minecraft:night_vision",16),Map.entry("minecraft:hunger",17),Map.entry("minecraft:weakness",18),
            Map.entry("minecraft:poison",19),Map.entry("minecraft:wither",20),Map.entry("minecraft:health_boost",21),
            Map.entry("minecraft:absorption",22),Map.entry("minecraft:saturation",23),Map.entry("minecraft:levitation",24),
            Map.entry("minecraft:fatal_poison",25),Map.entry("minecraft:conduit_power",26),Map.entry("minecraft:slow_falling",27),
            Map.entry("minecraft:bad_omen",28),Map.entry("minecraft:village_hero",29),Map.entry("minecraft:darkness",30)
    );
    public record PersistedEntity(UUID id,String identifier,double x,double y,double z,double health,List<String> tags,
                                   Map<String,Object> dynamicProperties,Map<String,Map<String,Object>> componentOverrides,
                                   List<EntityActor.EffectState> effects) {
        public PersistedEntity {
            tags=tags==null?List.of():List.copyOf(tags);
            dynamicProperties=dynamicProperties==null?Map.of():Map.copyOf(dynamicProperties);
            if(componentOverrides==null)componentOverrides=Map.of();
            else {Map<String,Map<String,Object>> copy=new LinkedHashMap<>();componentOverrides.forEach((key,value)->copy.put(key,Map.copyOf(value)));componentOverrides=Map.copyOf(copy);}
            effects=effects==null?List.of():List.copyOf(effects);
        }
    }
    private LootTableRegistry lootTables;

    public EntityRuntime(EntityRegistry registry,RandomGenerator random){this.registry=registry;this.random=random;}
    public void setLootTables(LootTableRegistry lootTables){this.lootTables=lootTables;}
    public EntityActor spawn(String identifier,double x,double y,double z,EntityWorldAccess world){
        EntityInstance instance=registry.createForSpawn(identifier);
        EntityActor actor=new EntityActor(UUID.randomUUID(),instance,x,y,z);entities.put(actor.id(),actor);
        trigger(actor,"minecraft:entity_spawned",world);world.entitySpawned(actor);return actor;
    }
    public boolean damage(UUID id,double amount,EntityWorldAccess world){return damage(id,amount,world,"none");}
    /** Teleports a live actor and clears stale navigation so its next tick cannot undo the move. */
    public boolean teleport(UUID id,double x,double y,double z) {
        if(id==null||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
                ||Math.abs(x)>30_000_000||Math.abs(z)>30_000_000||y<-64||y>320)return false;
        EntityActor actor=entities.get(id);
        if(actor==null||!actor.alive())return false;
        actor.position(x,y,z);
        actor.path(List.of());
        actor.target(null);
        actor.nextPathTick(tick+1);
        actor.nextWanderTick(tick+20);
        return true;
    }

    public boolean navigateTo(UUID id,int x,int y,int z,int maxDistance,EntityWorldAccess world){
        EntityActor actor=entities.get(id);if(actor==null||maxDistance<1||maxDistance>128)return false;
        List<EntityNavigator.Node> path=EntityNavigator.findPath(world,actor.instance(),(int)Math.floor(actor.x()),(int)Math.floor(actor.y()),(int)Math.floor(actor.z()),x,z,maxDistance);
        if(path.isEmpty()&&((int)Math.floor(actor.x())!=x||(int)Math.floor(actor.z())!=z))return false;
        actor.path(path);return true;
    }
    public boolean stopNavigation(UUID id){
        EntityActor actor=entities.get(id);if(actor==null)return false;actor.path(List.of());actor.target(null);return true;
    }
    public boolean addEffect(UUID id,String typeId,int durationTicks,int amplifier,boolean ambient,boolean showParticles,EntityWorldAccess world){
        EntityActor actor=entities.get(id);if(actor==null||durationTicks<1||durationTicks>20*60*60*24||amplifier<0||amplifier>255)return false;
        String normalized=typeId==null?"":(typeId.contains(":")?typeId:"minecraft:"+typeId);
        Integer effectId=EFFECT_IDS.get(normalized);if(effectId==null)return false;
        EntityActor.EffectState effect=new EntityActor.EffectState(normalized,effectId,amplifier,durationTicks,ambient,showParticles);
        actor.addEffect(effect);world.applyEffect(actor,effect);return true;
    }
    public EntityActor.EffectState effect(UUID id,String typeId){
        EntityActor actor=entities.get(id);if(actor==null)return null;String normalized=typeId.contains(":")?typeId:"minecraft:"+typeId;return actor.effect(normalized);
    }
    public List<EntityActor.EffectState> effects(UUID id){
        EntityActor actor=entities.get(id);return actor==null?List.of():actor.effects();
    }
    public boolean removeEffect(UUID id,String typeId,EntityWorldAccess world){
        EntityActor actor=entities.get(id);if(actor==null)return false;String normalized=typeId.contains(":")?typeId:"minecraft:"+typeId;
        EntityActor.EffectState effect=actor.removeEffect(normalized);if(effect==null)return false;world.removeEffect(actor,effect);return true;
    }
    public boolean isNavigating(UUID id){
        EntityActor actor=entities.get(id);return actor!=null&&actor.pathIndex()<actor.path().size();
    }
    public boolean setHealth(UUID id,double value,EntityWorldAccess world){
        if(!Double.isFinite(value)||value<0)return false;
        EntityActor actor=entities.get(id);if(actor==null)return false;
        double bounded=Math.min(actor.instance().health(),value);
        if(bounded<actor.health())return damage(id,actor.health()-bounded,world,"script");
        actor.setHealth(bounded);return true;
    }

    public boolean damage(UUID id,double amount,EntityWorldAccess world,String cause){
        EntityActor actor=entities.get(id);if(actor==null||!actor.alive()||amount<=0)return false;
        if(world.cancelDamage(actor,amount,cause))return false;
        if(actor.instance().fireImmune()&&("fire".equals(cause)||"on_fire".equals(cause)||"lava".equals(cause)))return false;
        EntityInstance.DamageResponse response=actor.instance().onDamage(cause);
        for(String event:response.events())trigger(actor,event,world);
        if(!response.dealsDamage())return true;
        actor.damage(amount);trigger(actor,"minecraft:entity_hurt",world);world.entityHurt(actor,amount,cause);
        if(!actor.alive()){trigger(actor,"minecraft:entity_die",world);dropLoot(actor,world);remove(id,world);}
        return true;
    }
    private void dropLoot(EntityActor actor,EntityWorldAccess world){
        if(lootTables==null)return;
        String reference=actor.instance().lootTableReference();
        if(reference==null||reference.isBlank())return;
        List<LootTableRegistry.ItemDrop> drops=lootTables.rollReference(reference,random);
        if(!drops.isEmpty())world.entityLootDropped(actor,drops);
    }
    private void trigger(EntityActor actor,String event,EntityWorldAccess world){
        if(actor.instance().definition().events().containsKey(event))
            actor.instance().triggerEvent(event,random,action->world.executeAction(actor,action));
    }
    /** Runs a declared behavior-pack entity event through the same action pipeline used by vanilla triggers. */
    public boolean triggerEvent(UUID id,String event,EntityWorldAccess world){
        EntityActor actor=entities.get(id);
        if(actor==null||event==null||event.isBlank()||!actor.instance().definition().events().containsKey(event))return false;
        trigger(actor,event,world);
        return true;
    }
    public boolean despawn(UUID id,EntityWorldAccess world){
        EntityActor actor=entities.remove(id);if(actor==null)return false;
        world.entityDespawned(actor);return true;
    }
    public boolean remove(UUID id,EntityWorldAccess world){EntityActor removed=entities.remove(id);if(removed==null)return false;world.entityRemoved(removed);return true;}
    public synchronized List<PersistedEntity> snapshots(){
        List<PersistedEntity> result=new ArrayList<>(unresolvedSnapshots);
        result.addAll(entities.values().stream().filter(EntityActor::alive).sorted(Comparator.comparing(actor->actor.id().toString()))
                .map(actor->new PersistedEntity(actor.id(),actor.identifier(),actor.x(),actor.y(),actor.z(),actor.health(),
                        List.copyOf(actor.tags()),actor.dynamicProperties(),actor.componentOverrides(),actor.effects())).toList());
        result.sort(Comparator.comparing(actor->actor.id().toString()));return List.copyOf(result);
    }
    /** Restores behavior-pack actors without replaying spawn events or loot. Unknown definitions are skipped safely. */
    public int restoreSnapshots(java.util.Collection<PersistedEntity> snapshots){
        if(snapshots==null)return 0;int restored=0;
        for(PersistedEntity snapshot:snapshots){
            if(snapshot==null||snapshot.id()==null||snapshot.identifier()==null||snapshot.identifier().isBlank()
                    ||!Double.isFinite(snapshot.x())||!Double.isFinite(snapshot.y())||!Double.isFinite(snapshot.z())
                    ||!Double.isFinite(snapshot.health())||snapshot.health()<=0||entities.containsKey(snapshot.id()))continue;
            try{
                EntityInstance instance=registry.createForSpawn(snapshot.identifier());
                EntityActor actor=new EntityActor(snapshot.id(),instance,snapshot.x(),snapshot.y(),snapshot.z());
                actor.setHealth(snapshot.health());
                for(String tag:snapshot.tags())actor.addTag(tag);
                snapshot.dynamicProperties().forEach((key,value)->{try{actor.setDynamicProperty(key,value);}catch(IllegalArgumentException ignored){}});
                snapshot.componentOverrides().forEach((component,properties)->properties.forEach((property,value)->{
                    if(value instanceof Number number)actor.setComponentValue(component,property,number.doubleValue());
                }));
                for(EntityActor.EffectState effect:snapshot.effects())if(effect!=null&&effect.durationTicks()>0)actor.addEffect(effect);
                entities.put(actor.id(),actor);restored++;
            }catch(IllegalArgumentException|IllegalStateException unknownDefinition){unresolvedSnapshots.add(snapshot);}
        }
        return restored;
    }
    public List<EntityActor> entities(){return List.copyOf(entities.values());}
    public EntityActor entity(UUID id){return entities.get(id);}
    public boolean applyImpulse(UUID id,double x,double y,double z){EntityActor actor=entities.get(id);if(actor==null||!actor.alive()||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||Math.abs(x)>100||Math.abs(y)>100||Math.abs(z)>100)return false;try{actor.applyImpulse(x,y,z);return true;}catch(IllegalArgumentException invalid){return false;}}
    public boolean clearVelocity(UUID id){EntityActor actor=entities.get(id);if(actor==null)return false;actor.clearVelocity();return true;}
    public int count(String identifier){return (int)entities.values().stream().filter(e->e.alive()&&e.identifier().equals(identifier)).count();}

    public void tick(EntityWorldAccess world){
        tick++;List<EntityActor> dead=new ArrayList<>();
        for(EntityActor actor:entities.values()){if(!actor.alive()){dead.add(actor);continue;}for(EntityActor.EffectState expired:actor.tickEffects())world.removeEffect(actor,expired);tickActor(actor,world);if(!actor.alive())dead.add(actor);}
        for(EntityActor actor:dead){trigger(actor,"minecraft:entity_die",world);dropLoot(actor,world);remove(actor.id(),world);}
    }
    private void tickActor(EntityActor actor,EntityWorldAccess world){
        for(String event:actor.instance().tickBehaviorEvents())trigger(actor,event,world);
        if(world.shouldDespawn(actor)){trigger(actor,"minecraft:entity_despawn",world);despawn(actor.id(),world);return;}
        Map<String,com.fasterxml.jackson.databind.JsonNode> components=actor.instance().components();
        boolean hunts=components.containsKey("minecraft:behavior.nearest_attackable_target")||components.containsKey("minecraft:behavior.melee_attack");
        boolean looks=components.containsKey("minecraft:behavior.look_at_player");
        boolean wanders=components.containsKey("minecraft:behavior.random_stroll");
        EntityWorldAccess.LivingTarget target=findTarget(actor,world,hunts||looks);
        if(target!=null){
            actor.target(UUID.nameUUIDFromBytes(target.id().getBytes(StandardCharsets.UTF_8)));
            if(!hunts){applyPhysics(actor,world);return;}
            double distance=distance(actor.x(),actor.z(),target.x(),target.z());
            if(distance<=1.6){
                actor.path(List.of());
                if(tick>=actor.nextAttackTick()){
                    double damage=actor.instance().attribute("minecraft:attack",0);
                    if(damage>0)world.applyDamage(target.id(),damage,actor.id());
                    actor.nextAttackTick(tick+20);
                }
            }else{
                if(tick>=actor.nextPathTick()){
                    actor.path(EntityNavigator.findPath(world,actor.instance(),(int)Math.floor(actor.x()),(int)Math.floor(actor.y()),
                            (int)Math.floor(actor.z()),(int)Math.floor(target.x()),(int)Math.floor(target.z()),24));
                    actor.nextPathTick(tick+10);
                }
                followPath(actor,world);
            }
        }else{
            actor.target(null);
            if(wanders&&tick>=actor.nextWanderTick()){
                int dx=random.nextInt(-6,7),dz=random.nextInt(-6,7);
                actor.path(EntityNavigator.findPath(world,actor.instance(),(int)Math.floor(actor.x()),(int)Math.floor(actor.y()),
                        (int)Math.floor(actor.z()),(int)Math.floor(actor.x())+dx,(int)Math.floor(actor.z())+dz,8));
                actor.nextWanderTick(tick+60);
            }
            followPath(actor,world);
        }
        applyPhysics(actor,world);
    }
    private EntityWorldAccess.LivingTarget findTarget(EntityActor actor,EntityWorldAccess world,boolean enabled){
        if(!enabled)return null;
        return world.livingTargets(actor.x(),actor.y(),actor.z(),16).stream()
                .filter(t->t.alive()&&t.attackable()&&t.health()>0)
                .filter(t->t.family()==null||!actor.instance().families().contains(t.family()))
                .min(Comparator.comparingDouble(t->distance(actor.x(),actor.z(),t.x(),t.z()))).orElse(null);
    }
    private void followPath(EntityActor actor,EntityWorldAccess world){
        List<EntityNavigator.Node> path=actor.path();if(actor.pathIndex()>=path.size())return;
        EntityNavigator.Node node=path.get(actor.pathIndex());
        double dx=node.x()+0.5-actor.x(),dz=node.z()+0.5-actor.z(),distance=Math.hypot(dx,dz);
        double speed=Math.max(0.02,actor.instance().attribute("minecraft:movement",0.1));
        boolean reached=distance<=speed;
        double nx=reached?node.x()+0.5:actor.x()+dx/distance*speed;
        double nz=reached?node.z()+0.5:actor.z()+dz/distance*speed;
        int y=(int)Math.floor(actor.y());
        if(actor.instance().hasCollision()&&!world.isPassable(actor.instance(),(int)Math.floor(nx),y,(int)Math.floor(nz)))return;
        actor.position(nx,actor.y(),nz);
        if(reached)actor.advancePath();
    }
    private void applyPhysics(EntityActor actor,EntityWorldAccess world){
        EntityActor.Velocity velocity=actor.velocity();double vx=velocity.x(),vy=velocity.y(),vz=velocity.z();
        if(actor.instance().hasGravity())vy-=0.08;
        double nx=actor.x()+vx,ny=actor.y()+vy,nz=actor.z()+vz;
        if(actor.instance().hasCollision()){
            if(!world.isPassable(actor.instance(),(int)Math.floor(nx),(int)Math.floor(actor.y()),(int)Math.floor(nz))){nx=actor.x();vx=vz=0;}
            if(!world.isPassable(actor.instance(),(int)Math.floor(nx),(int)Math.floor(ny),(int)Math.floor(nz))){ny=actor.y();vy=0;}
        }
        actor.position(nx,ny,nz);actor.velocity(vx*0.91,vy*0.98,vz*0.91);
    }
    private static double distance(double x1,double z1,double x2,double z2){return Math.hypot(x1-x2,z1-z2);}
}
