package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Bedrock spawn_rules loader/evaluator for the explicitly supported condition subset. */
public final class EntitySpawnRuleRegistry {
    private static final Set<String> SUPPORTED_CONDITIONS = Set.of(
            "minecraft:biome_filter", "minecraft:brightness_filter", "minecraft:difficulty_filter",
            "minecraft:spawns_on_surface", "minecraft:spawns_underground", "minecraft:height_filter",
            "minecraft:weight", "minecraft:herd", "minecraft:spawns_on_block_filter",
            "minecraft:spawns_on_block_prevented_filter", "minecraft:spawn_event"
    );
    private final Map<String, JsonNode> rules = new LinkedHashMap<>();

    public void register(String ignoredIdentifier, JsonNode document) {
        JsonNode root = document.path("minecraft:spawn_rules");
        if (!root.isObject()) throw new IllegalArgumentException("Missing minecraft:spawn_rules object");
        String identifier = root.path("description").path("identifier").asText(null);
        if (identifier == null || !identifier.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Spawn rules require minecraft:spawn_rules.description.identifier");
        if (rules.putIfAbsent(identifier, root.deepCopy()) != null)
            throw new IllegalArgumentException("Duplicate spawn rules for " + identifier);
    }

    public boolean hasRules(String identifier) { return rules.containsKey(identifier); }
    public Map<String, JsonNode> definitions() {
        Map<String, JsonNode> copy = new LinkedHashMap<>();
        rules.forEach((key, value) -> copy.put(key, value.deepCopy()));
        return Collections.unmodifiableMap(copy);
    }

    public List<SpawnCandidate> candidates(String identifier, SpawnContext context) {
        JsonNode root = rules.get(identifier);
        if (root == null) return List.of();
        List<SpawnCandidate> result = new ArrayList<>();
        JsonNode conditions = root.path("conditions");
        if (!conditions.isArray()) return List.of();
        for (JsonNode condition : conditions) {
            if (!matches(condition, context)) continue;
            JsonNode weight = condition.path("minecraft:weight");
            double value = weight.path("default").asDouble(0);
            if (value <= 0) continue;
            JsonNode herd = condition.path("minecraft:herd");
            int min = herd.path("min_size").asInt(1);
            int max = herd.path("max_size").asInt(1);
            JsonNode spawnEvent = condition.path("minecraft:spawn_event");
            result.add(new SpawnCandidate(identifier, value, min, max,
                    herd.path("event").asText(null), herd.path("event_skip_count").asInt(0),
                    spawnEvent.path("event").asText(null)));
        }
        return List.copyOf(result);
    }

    public SpawnCandidate choose(String identifier, SpawnContext context, RandomGenerator random) {
        List<SpawnCandidate> options = candidates(identifier, context);
        double total = options.stream().mapToDouble(SpawnCandidate::weight).sum();
        if (total <= 0) return null;
        double value = random.nextDouble(total);
        for (SpawnCandidate candidate : options) {
            value -= candidate.weight();
            if (value < 0) return candidate;
        }
        return options.get(options.size() - 1);
    }

    private boolean matches(JsonNode condition, SpawnContext context) {
        JsonNode biome = condition.path("minecraft:biome_filter");
        if (!biome.isMissingNode() && !matchesBiome(biome, context)) return false;
        JsonNode brightness = condition.path("minecraft:brightness_filter");
        if (brightness.isObject() && (context.lightLevel() < brightness.path("min").asInt(0)
                || context.lightLevel() > brightness.path("max").asInt(15))) return false;
        JsonNode difficulty = condition.path("minecraft:difficulty_filter");
        if (difficulty.isObject() && (context.difficulty() < difficultyLevel(difficulty.path("min").asText("peaceful"))
                || context.difficulty() > difficultyLevel(difficulty.path("max").asText("hard")))) return false;
        if (condition.has("minecraft:spawns_on_surface") && !context.onSurface()) return false;
        if (condition.has("minecraft:spawns_underground") && context.onSurface()) return false;
        JsonNode height = condition.path("minecraft:height_filter");
        if (height.isObject() && (context.y() < height.path("min").asInt(Integer.MIN_VALUE)
                || context.y() > height.path("max").asInt(Integer.MAX_VALUE))) return false;
        JsonNode blocks = condition.path("minecraft:spawns_on_block_filter");
        if (!blocks.isMissingNode() && !containsBlock(blocks, context.blockId())) return false;
        JsonNode prevented = condition.path("minecraft:spawns_on_block_prevented_filter");
        if (!prevented.isMissingNode() && containsBlock(prevented, context.blockId())) return false;
        var fields = condition.fieldNames();
        while (fields.hasNext()) if (!SUPPORTED_CONDITIONS.contains(fields.next())) return false;
        return true;
    }

    private static int difficultyLevel(String difficulty) {
        return switch (difficulty.toLowerCase()) {
            case "peaceful" -> 0;
            case "easy" -> 1;
            case "normal" -> 2;
            case "hard" -> 3;
            default -> -1;
        };
    }

    private boolean matchesBiome(JsonNode filter, SpawnContext context) {
        if (filter.isArray()) {
            for (JsonNode entry : filter) if (!matchesBiomeEntry(entry, context)) return false;
            return true;
        }
        if (filter.has("all_of")) {
            for (JsonNode entry : filter.path("all_of")) if (!matchesBiome(entry, context)) return false;
        }
        if (filter.has("any_of")) {
            boolean found = false;
            for (JsonNode entry : filter.path("any_of")) if (matchesBiome(entry, context)) { found = true; break; }
            if (!found) return false;
        }
        if (filter.has("none_of")) {
            for (JsonNode entry : filter.path("none_of")) if (matchesBiome(entry, context)) return false;
        }
        if (filter.has("test")) return matchesBiomeEntry(filter, context);
        return true;
    }

    private boolean matchesBiomeEntry(JsonNode entry, SpawnContext context) {
        String test = entry.path("test").asText("");
        String value = entry.path("value").asText("");
        String operator = entry.path("operator").asText("==");
        if ("is_biome".equals(test)) return compare(operator, context.biome(), value);
        if ("has_biome_tag".equals(test)) {
            boolean present = context.biomeTags().contains(value) || context.biome().equals(value);
            return "!=".equals(operator) ? !present : present;
        }
        return false;
    }

    private boolean containsBlock(JsonNode filter, String blockId) {
        if (blockId == null) return false;
        if (filter.isTextual()) return filter.asText().equals(blockId);
        if (filter.isArray()) {
            for (JsonNode entry : filter) {
                String name = entry.isTextual() ? entry.asText() : entry.path("name").asText("");
                if (name.equals(blockId)) return true;
            }
        }
        return false;
    }

    private boolean compare(String operator, String actual, String expected) {
        if (actual == null) return false;
        return switch (operator) {
            case "==", "=" -> actual.equals(expected);
            case "!=" -> !actual.equals(expected);
            default -> false;
        };
    }

    public record SpawnContext(String biome, Set<String> biomeTags, int difficulty,
            int lightLevel, int y, boolean onSurface, String blockId) {
        public SpawnContext {
            biomeTags = biomeTags == null ? Set.of() : Set.copyOf(new LinkedHashSet<>(biomeTags));
            if (difficulty < 0 || difficulty > 3) throw new IllegalArgumentException("difficulty must be 0..3");
            if (lightLevel < 0 || lightLevel > 15) throw new IllegalArgumentException("lightLevel must be 0..15");
        }
        public SpawnContext(String biome, int difficulty, int lightLevel, int y, boolean onSurface) {
            this(biome, Set.of(), difficulty, lightLevel, y, onSurface, null);
        }
    }
    public record SpawnCandidate(String entityIdentifier, double weight, int minHerdSize,
            int maxHerdSize, String herdEvent, int eventSkipCount, String spawnEvent) {
        public SpawnCandidate {
            if (minHerdSize < 1 || maxHerdSize < minHerdSize) throw new IllegalArgumentException("Invalid herd size");
        }
    }
}
