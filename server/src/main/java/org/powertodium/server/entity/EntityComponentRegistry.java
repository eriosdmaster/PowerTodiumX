package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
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

    public EntityComponentRegistry() {
        register("minecraft:health", EntityInstance::applyHealthComponent);
        register("minecraft:movement", EntityInstance::applyMovementComponent);
        register("minecraft:attack", EntityInstance::applyAttackComponent);
        register("minecraft:scale", EntityInstance::applyScaleComponent);
        register("minecraft:variant", (entity, value) -> entity.setBuiltInValue("minecraft:variant", value.path("value")));
        register("minecraft:mark_variant", (entity, value) -> entity.setBuiltInValue("minecraft:mark_variant", value.path("value")));
        register("minecraft:skin_id", (entity, value) -> entity.setBuiltInValue("minecraft:skin_id", value.path("value")));
        register("minecraft:type_family", (entity, value) -> entity.setFamilies(value.path("family")));
    }

    public void register(String identifier, BiConsumer<EntityInstance, JsonNode> handler) {
        if (identifier == null || identifier.isBlank()) throw new IllegalArgumentException("Component identifier is required");
        if (handler == null) throw new IllegalArgumentException("Component handler is required");
        handlers.put(identifier, handler);
    }

    public boolean isKnown(String identifier) { return BUILT_INS.contains(identifier) || handlers.containsKey(identifier); }
    public boolean hasRuntimeHandler(String identifier) { return handlers.containsKey(identifier); }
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
