package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Registry of component identifiers understood by the runtime. */
public final class EntityComponentRegistry {
    private static final Set<String> BUILT_INS = Set.of(
            "minecraft:health", "minecraft:movement", "minecraft:attack",
            "minecraft:collision_box", "minecraft:physics", "minecraft:type_family",
            "minecraft:scale", "minecraft:variant", "minecraft:mark_variant",
            "minecraft:skin_id", "minecraft:can_climb", "minecraft:can_fly",
            "minecraft:can_swim", "minecraft:pushable", "minecraft:fire_immune",
            "minecraft:nameable", "minecraft:despawn", "minecraft:persistent",
            "minecraft:damage_sensor", "minecraft:environment_sensor",
            "minecraft:interact", "minecraft:rideable", "minecraft:loot",
            "minecraft:experience_reward", "minecraft:timer", "minecraft:ageable",
            "minecraft:breathable", "minecraft:equipment", "minecraft:equippable",
            "minecraft:leashable", "minecraft:inventory", "minecraft:behavior.float",
            "minecraft:behavior.look_at_player", "minecraft:behavior.random_stroll",
            "minecraft:behavior.nearest_attackable_target", "minecraft:behavior.melee_attack",
            "minecraft:behavior.hurt_by_target", "minecraft:navigation.walk",
            "minecraft:navigation.generic", "minecraft:jump.static"
    );
    private final Map<String, BiConsumer<EntityInstance, JsonNode>> handlers = new ConcurrentHashMap<>();
    private final Set<String> stateOnlyHandlers=ConcurrentHashMap.newKeySet();

    public EntityComponentRegistry() {
        register("minecraft:health", EntityInstance::applyHealthComponent);
        register("minecraft:movement", EntityInstance::applyMovementComponent);
        register("minecraft:attack", EntityInstance::applyAttackComponent);
        register("minecraft:scale", EntityInstance::applyScaleComponent);
        register("minecraft:collision_box", EntityInstance::applyCollisionBoxComponent);
        register("minecraft:physics", EntityInstance::applyPhysicsComponent);
        registerStateOnly("minecraft:variant", (entity, value) -> entity.setBuiltInValue("minecraft:variant", value.path("value")));
        registerStateOnly("minecraft:mark_variant", (entity, value) -> entity.setBuiltInValue("minecraft:mark_variant", value.path("value")));
        registerStateOnly("minecraft:skin_id", (entity, value) -> entity.setBuiltInValue("minecraft:skin_id", value.path("value")));
        register("minecraft:type_family", (entity, value) -> entity.setFamilies(value.path("family")));
        register("minecraft:movement.basic",(entity,value)->entity.setBuiltInValue("minecraft:movement.basic",value));
        register("minecraft:movement.fly",(entity,value)->entity.setBuiltInValue("minecraft:movement.fly",value));
        register("minecraft:movement.jump",(entity,value)->entity.setBuiltInValue("minecraft:movement.jump",value));
        register("minecraft:follow_range",(entity,value)->entity.setBuiltInValue("minecraft:follow_range",value));
        register("minecraft:knockback_resistance",(entity,value)->entity.setBuiltInValue("minecraft:knockback_resistance",value));
        register("minecraft:fall_damage",(entity,value)->entity.setBuiltInValue("minecraft:fall_damage",value));
        register("minecraft:underwater_movement",(entity,value)->entity.setBuiltInValue("minecraft:underwater_movement",value));
        register("minecraft:ground_offset",(entity,value)->entity.setBuiltInValue("minecraft:ground_offset",value));
        register("minecraft:behavior.random_stroll", (entity,value)->entity.setBuiltInValue("minecraft:behavior.random_stroll",value));
        register("minecraft:behavior.nearest_attackable_target", (entity,value)->entity.setBuiltInValue("minecraft:behavior.nearest_attackable_target",value));
        register("minecraft:behavior.melee_attack", (entity,value)->entity.setBuiltInValue("minecraft:behavior.melee_attack",value));
        register("minecraft:behavior.look_at_player", (entity,value)->entity.setBuiltInValue("minecraft:behavior.look_at_player",value));
        registerStateOnly("minecraft:scale_by_age");registerStateOnly("minecraft:can_power_jump");
        registerStateOnly("minecraft:can_climb");registerStateOnly("minecraft:can_fly");registerStateOnly("minecraft:can_swim");
        registerStateOnly("minecraft:pushable");registerStateOnly("minecraft:fire_immune");registerStateOnly("minecraft:nameable");
        registerStateOnly("minecraft:despawn");registerStateOnly("minecraft:persistent");register("minecraft:damage_sensor",(entity,value)->entity.setBuiltInValue("minecraft:damage_sensor",value));
        register("minecraft:environment_sensor",(entity,value)->entity.setBuiltInValue("minecraft:environment_sensor",value));registerStateOnly("minecraft:interact");registerStateOnly("minecraft:rideable");
        registerStateOnly("minecraft:loot");registerStateOnly("minecraft:experience_reward");register("minecraft:timer",(entity,value)->entity.setBuiltInValue("minecraft:timer",value));
        register("minecraft:ageable",(entity,value)->entity.setBuiltInValue("minecraft:ageable",value));registerStateOnly("minecraft:breathable");registerStateOnly("minecraft:equipment");
        registerStateOnly("minecraft:equippable");registerStateOnly("minecraft:leashable");registerStateOnly("minecraft:inventory");
        registerStateOnly("minecraft:behavior.float");registerStateOnly("minecraft:behavior.hurt_by_target");
        registerStateOnly("minecraft:navigation.walk");registerStateOnly("minecraft:navigation.generic");registerStateOnly("minecraft:jump.static");
    }

    private void registerStateOnly(String identifier){
        registerStateOnly(identifier,(entity,value)->entity.setBuiltInValue(identifier,value));
    }
    private void registerStateOnly(String identifier,BiConsumer<EntityInstance,JsonNode> handler){
        handlers.put(identifier,handler);stateOnlyHandlers.add(identifier);
    }

    public void register(String identifier, BiConsumer<EntityInstance, JsonNode> handler) {
        if (identifier == null || identifier.isBlank()) throw new IllegalArgumentException("Component identifier is required");
        if (handler == null) throw new IllegalArgumentException("Component handler is required");
        handlers.put(identifier, handler);
    }

    public boolean isKnown(String identifier) { return BUILT_INS.contains(identifier) || handlers.containsKey(identifier); }
    public boolean hasRuntimeHandler(String identifier) { return handlers.containsKey(identifier)&&!stateOnlyHandlers.contains(identifier); }
    public Set<String> knownBuiltIns() { return BUILT_INS; }

    void apply(EntityInstance entity, String identifier, JsonNode value) {
        BiConsumer<EntityInstance, JsonNode> handler = handlers.get(identifier);
        if (handler != null) handler.accept(entity, value.deepCopy());
    }

    public Map<String, String> describeSupport(Iterable<String> identifiers) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String id : identifiers) {
            String status = hasRuntimeHandler(id) ? "runtime-handler"
                    : isKnown(id) ? "recognized-not-simulated" : "unknown-preserved-not-executed";
            result.put(id, status);
        }
        return Collections.unmodifiableMap(result);
    }
}
