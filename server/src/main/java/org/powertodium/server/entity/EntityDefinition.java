package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Immutable, validated representation of a Bedrock minecraft:entity document. */
public final class EntityDefinition {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String formatVersion;
    private final String identifier;
    private final String runtimeIdentifier;
    private final boolean spawnable;
    private final boolean summonable;
    private final JsonNode properties;
    private final Map<String, JsonNode> components;
    private final Map<String, Map<String, JsonNode>> componentGroups;
    private final Map<String, JsonNode> events;

    private EntityDefinition(String formatVersion, String identifier, String runtimeIdentifier,
            boolean spawnable, boolean summonable, JsonNode properties,
            Map<String, JsonNode> components, Map<String, Map<String, JsonNode>> componentGroups,
            Map<String, JsonNode> events) {
        this.formatVersion = formatVersion;
        this.identifier = identifier;
        this.runtimeIdentifier = runtimeIdentifier;
        this.spawnable = spawnable;
        this.summonable = summonable;
        this.properties = properties.deepCopy();
        this.components = immutableNodes(components);
        Map<String, Map<String, JsonNode>> groups = new LinkedHashMap<>();
        componentGroups.forEach((key, value) -> groups.put(key, immutableNodes(value)));
        this.componentGroups = Collections.unmodifiableMap(groups);
        this.events = immutableNodes(events);
    }

    public static EntityDefinition fromJson(JsonNode document) {
        Objects.requireNonNull(document, "document");
        JsonNode entity = document.path("minecraft:entity");
        if (!entity.isObject()) throw new IllegalArgumentException("Missing minecraft:entity object");
        JsonNode description = entity.path("description");
        String identifier = text(description, "identifier", null);
        if (identifier == null || !identifier.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Invalid or missing entity identifier: " + identifier);
        String format = text(document, "format_version", "1.0.0");
        String runtime = text(description, "runtime_identifier", null);
        return new EntityDefinition(format, identifier, runtime,
                description.path("is_spawnable").asBoolean(false),
                description.path("is_summonable").asBoolean(true),
                objectOrEmpty(description.path("properties")),
                readObject(entity.path("components"), "components"),
                readGroups(entity.path("component_groups")),
                readObject(entity.path("events"), "events"));
    }

    private static String text(JsonNode node, String key, String fallback) {
        JsonNode value = node.path(key);
        return value.isTextual() ? value.asText() : fallback;
    }
    private static JsonNode objectOrEmpty(JsonNode node) {
        return node != null && node.isObject() ? node.deepCopy() : JSON.createObjectNode();
    }
    private static Map<String, JsonNode> readObject(JsonNode node, String name) {
        Map<String, JsonNode> result = new LinkedHashMap<>();
        if (node == null || node.isMissingNode() || node.isNull()) return result;
        if (!node.isObject()) throw new IllegalArgumentException(name + " must be an object");
        node.fields().forEachRemaining(entry -> {
            if (entry.getKey().isBlank()) throw new IllegalArgumentException("Empty key in " + name);
            result.put(entry.getKey(), entry.getValue().deepCopy());
        });
        return result;
    }
    private static Map<String, Map<String, JsonNode>> readGroups(JsonNode node) {
        Map<String, Map<String, JsonNode>> result = new LinkedHashMap<>();
        if (node == null || node.isMissingNode() || node.isNull()) return result;
        if (!node.isObject()) throw new IllegalArgumentException("component_groups must be an object");
        node.fields().forEachRemaining(entry ->
                result.put(entry.getKey(), readObject(entry.getValue(), "component group " + entry.getKey())));
        return result;
    }
    private static Map<String, JsonNode> immutableNodes(Map<String, JsonNode> source) {
        Map<String, JsonNode> copy = new LinkedHashMap<>();
        source.forEach((key, value) -> copy.put(key, value.deepCopy()));
        return Collections.unmodifiableMap(copy);
    }

    public String formatVersion() { return formatVersion; }
    public String identifier() { return identifier; }
    public String runtimeIdentifier() { return runtimeIdentifier; }
    public boolean spawnable() { return spawnable; }
    public boolean summonable() { return summonable; }
    public JsonNode properties() { return properties.deepCopy(); }
    public Map<String, JsonNode> components() { return immutableNodes(components); }
    public Map<String, Map<String, JsonNode>> componentGroups() {
        Map<String, Map<String, JsonNode>> copy = new LinkedHashMap<>();
        componentGroups.forEach((key, value) -> copy.put(key, immutableNodes(value)));
        return Collections.unmodifiableMap(copy);
    }
    public Map<String, JsonNode> events() { return immutableNodes(events); }
}
