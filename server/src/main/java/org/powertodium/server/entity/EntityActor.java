package org.powertodium.server.entity;

import java.util.List;
import java.util.UUID;

/** Live world instance of a data-driven Bedrock entity. */
public final class EntityActor {
    private final UUID id;
    private final EntityInstance instance;
    private double x, y, z, health;
    private double velocityX,velocityY,velocityZ;
    public record Velocity(double x,double y,double z) {}
    private UUID target;
    private final java.util.Set<String> tags = new java.util.LinkedHashSet<>();
    private final java.util.Map<String,Object> dynamicProperties = new java.util.LinkedHashMap<>();
    private final java.util.Map<String,java.util.Map<String,Object>> componentOverrides=new java.util.LinkedHashMap<>();
    public record EffectState(String typeId,int effectId,int amplifier,int durationTicks,boolean ambient,boolean showParticles) {}
    private final java.util.Map<String,EffectState> effects=new java.util.LinkedHashMap<>();
    private List<EntityNavigator.Node> path = List.of();
    private int pathIndex;
    private long nextPathTick;
    private long nextAttackTick;
    private long nextWanderTick;

    EntityActor(UUID id, EntityInstance instance, double x, double y, double z) {
        this.id=id; this.instance=instance; this.x=x; this.y=y; this.z=z;
        this.health=Math.max(0, instance.health());
    }
    public UUID id(){return id;}
    public EntityInstance instance(){return instance;}
    public String identifier(){return instance.identifier();}
    public double x(){return x;} public double y(){return y;} public double z(){return z;}
    public synchronized Velocity velocity(){return new Velocity(velocityX,velocityY,velocityZ);}
    public synchronized void velocity(double x,double y,double z){if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||Math.abs(x)>100||Math.abs(y)>100||Math.abs(z)>100)throw new IllegalArgumentException("Entity velocity must be finite and within +/-100");velocityX=x;velocityY=y;velocityZ=z;}
    public synchronized void applyImpulse(double x,double y,double z){velocity(velocityX+x,velocityY+y,velocityZ+z);}
    public synchronized void clearVelocity(){velocityX=velocityY=velocityZ=0;}
    public double health(){return health;}
    public boolean alive(){return health>0;}
    public UUID target(){return target;}
    public java.util.Set<String> tags(){return java.util.Set.copyOf(tags);}
    public boolean addTag(String tag){return tag!=null&&!tag.isBlank()&&tags.add(tag);}
    public boolean removeTag(String tag){return tags.remove(tag);}
    public boolean hasTag(String tag){return tags.contains(tag);}
    public synchronized Object dynamicProperty(String key){return dynamicProperties.get(key);}
    public synchronized java.util.Set<String> dynamicPropertyIds(){return java.util.Set.copyOf(dynamicProperties.keySet());}
    public synchronized java.util.Map<String,Object> dynamicProperties(){return java.util.Map.copyOf(dynamicProperties);}
    public synchronized void setDynamicProperty(String key,Object value){
        if(key==null||key.isBlank())throw new IllegalArgumentException("Dynamic property id cannot be blank");
        if(value==null){dynamicProperties.remove(key);return;}
        if(!(value instanceof String||value instanceof Number||value instanceof Boolean||value instanceof java.util.Map<?,?>))
            throw new IllegalArgumentException("Unsupported dynamic property type");
        dynamicProperties.put(key,value instanceof java.util.Map<?,?> map?java.util.Map.copyOf(map):value);
    }
    public synchronized void clearDynamicProperties(){dynamicProperties.clear();}
    public synchronized Object componentValue(String component,String property){return componentOverrides.getOrDefault(component,java.util.Map.of()).get(property);}
    public synchronized boolean setComponentValue(String component,String property,Object value){
        if(component==null||property==null||!Double.isFinite(value instanceof Number n?n.doubleValue():Double.NaN))return false;
        if(!instance.components().containsKey(component))return false;
        componentOverrides.computeIfAbsent(component,key->new java.util.LinkedHashMap<>()).put(property,value);return true;
    }
    public synchronized void addEffect(EffectState effect){effects.put(effect.typeId(),effect);}
    public synchronized EffectState effect(String typeId){return effects.get(typeId);}
    public synchronized java.util.List<EffectState> effects(){return java.util.List.copyOf(effects.values());}
    public synchronized EffectState removeEffect(String typeId){return effects.remove(typeId);}
    public synchronized java.util.List<EffectState> tickEffects(){
        java.util.List<EffectState> expired=new java.util.ArrayList<>();
        for(var entry:new java.util.ArrayList<>(effects.entrySet())){
            EffectState current=entry.getValue();int remaining=current.durationTicks()-1;
            if(remaining<=0){expired.add(effects.remove(entry.getKey()));}
            else effects.put(entry.getKey(),new EffectState(current.typeId(),current.effectId(),current.amplifier(),remaining,current.ambient(),current.showParticles()));
        }
        return expired;
    }
    public synchronized java.util.Map<String,java.util.Map<String,Object>> componentOverrides(){
        java.util.Map<String,java.util.Map<String,Object>> copy=new java.util.LinkedHashMap<>();
        componentOverrides.forEach((key,value)->copy.put(key,java.util.Map.copyOf(value)));return java.util.Map.copyOf(copy);
    }
    void position(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    void damage(double amount){health=Math.max(0,health-Math.max(0,amount));}
    void setHealth(double value){health=Math.max(0,Math.min(instance.health(),value));}
    void target(UUID target){this.target=target;}
    List<EntityNavigator.Node> path(){return path;}
    int pathIndex(){return pathIndex;}
    void path(List<EntityNavigator.Node> path){this.path=path;this.pathIndex=0;}
    void advancePath(){pathIndex++;}
    long nextPathTick(){return nextPathTick;} void nextPathTick(long v){nextPathTick=v;}
    long nextAttackTick(){return nextAttackTick;} void nextAttackTick(long v){nextAttackTick=v;}
    long nextWanderTick(){return nextWanderTick;} void nextWanderTick(long v){nextWanderTick=v;}
}
