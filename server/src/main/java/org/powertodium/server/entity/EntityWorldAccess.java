package org.powertodium.server.entity;

import java.util.List;
import java.util.UUID;

/**
 * Adapter implemented by the actual world/chunk layer. The entity runtime does not
 * assume a particular block storage or network implementation.
 */
public interface EntityWorldAccess {
    boolean isPassable(int x, int y, int z);
    List<LivingTarget> livingTargets(double x, double y, double z, double radius);
    void applyDamage(String targetId, double amount, UUID sourceEntity);
    default void entitySpawned(EntityActor entity) {}
    default void entityRemoved(EntityActor entity) {}
    default void executeAction(EntityActor entity, EntityInstance.Action action) {}

    record LivingTarget(String id, double x, double y, double z, double health,
                        boolean alive, boolean attackable, String family) {}
}
