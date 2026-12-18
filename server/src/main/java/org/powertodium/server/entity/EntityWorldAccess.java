package org.powertodium.server.entity;

import java.util.List;
import java.util.UUID;

/**
 * Adapter implemented by the actual world/chunk layer. The entity runtime does not
 * assume a particular block storage or network implementation.
 */
public interface EntityWorldAccess {
    boolean isPassable(int x, int y, int z);
    default boolean isPassable(EntityInstance entity,int x,int y,int z){
        if(entity==null)return isPassable(x,y,z);
        if(!entity.hasCollision())return true;
        int rx=Math.max(0,(int)Math.ceil((entity.collisionWidth()-1.0)/2.0));
        int height=Math.max(1,(int)Math.ceil(entity.collisionHeight()));
        for(int dx=-rx;dx<=rx;dx++)for(int dz=-rx;dz<=rx;dz++)for(int dy=0;dy<height;dy++)if(!isPassable(x+dx,y+dy,z+dz))return false;
        return true;
    }
    List<LivingTarget> livingTargets(double x, double y, double z, double radius);
    void applyDamage(String targetId, double amount, UUID sourceEntity);
    default void entitySpawned(EntityActor entity) {}
    default void entityRemoved(EntityActor entity) {}
    default void entityDespawned(EntityActor entity) { entityRemoved(entity); }
    default void entityHurt(EntityActor entity,double damage,String cause) {}
    default boolean cancelDamage(EntityActor entity,double damage,String cause){return false;}
    default void applyEffect(EntityActor entity,EntityActor.EffectState effect) {}
    default void removeEffect(EntityActor entity,EntityActor.EffectState effect) {}
    default boolean shouldDespawn(EntityActor entity) { return false; }
    default void entityLootDropped(EntityActor entity, List<org.powertodium.server.behavior.LootTableRegistry.ItemDrop> drops) {}
    default void executeAction(EntityActor entity, EntityInstance.Action action) {}

    record LivingTarget(String id, double x, double y, double z, double health,
                        boolean alive, boolean attackable, String family) {}
}
