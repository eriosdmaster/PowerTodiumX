package org.powertodium.server.entity;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Runtime registry for loaded entity definitions and their spawn rules. */
public final class EntityRegistry {
    private final Map<String, EntityDefinition> definitions = new LinkedHashMap<>();
    private final EntityComponentRegistry components;
    private final EntitySpawnRuleRegistry spawnRules;

    public EntityRegistry(EntityComponentRegistry components, EntitySpawnRuleRegistry spawnRules) {
        this.components = components;
        this.spawnRules = spawnRules;
    }

    public void register(EntityDefinition definition) {
        if (definitions.putIfAbsent(definition.identifier(), definition) != null)
            throw new IllegalArgumentException("Duplicate entity identifier: " + definition.identifier());
    }

    public EntityDefinition definition(String identifier) { return definitions.get(identifier); }
    public boolean contains(String identifier) { return definitions.containsKey(identifier); }
    public Set<String> identifiers() { return Collections.unmodifiableSet(definitions.keySet()); }
    public Map<String, EntityDefinition> definitions() { return Collections.unmodifiableMap(definitions); }
    public EntityComponentRegistry components() { return components; }
    public EntitySpawnRuleRegistry spawnRules() { return spawnRules; }

    /** Creates an entity for a summon request; Bedrock's is_summonable flag is enforced. */
    public EntityInstance create(String identifier) {
        EntityDefinition definition = requireDefinition(identifier);
        if (!definition.summonable()) throw new IllegalStateException("Entity is not summonable: " + identifier);
        return new EntityInstance(definition, components);
    }

    /** Creates a naturally spawned entity and runs minecraft:entity_spawned when declared. */
    public EntityInstance spawn(String identifier, RandomGenerator random, EntityInstance.ActionSink sink) {
        EntityInstance entity = new EntityInstance(requireDefinition(identifier), components);
        if (entity.definition().events().containsKey("minecraft:entity_spawned"))
            entity.triggerEvent("minecraft:entity_spawned", random, sink);
        return entity;
    }

    public EntityInstance createForSpawn(String identifier) {
        return new EntityInstance(requireDefinition(identifier), components);
    }

    private EntityDefinition requireDefinition(String identifier) {
        EntityDefinition definition = definitions.get(identifier);
        if (definition == null) throw new IllegalArgumentException("Unknown entity: " + identifier);
        return definition;
    }
}
