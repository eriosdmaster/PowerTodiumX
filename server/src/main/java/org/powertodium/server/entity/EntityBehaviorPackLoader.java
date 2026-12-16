package org.powertodium.server.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Loads entity and spawn_rules JSON files from one behavior pack or a folder of packs. */
public final class EntityBehaviorPackLoader {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long MAX_JSON_BYTES = 4L * 1024 * 1024;

    public LoadResult load(Path packsRoot) throws IOException {
        if (!Files.isDirectory(packsRoot)) throw new IOException("Behavior packs directory does not exist: " + packsRoot);
        EntityComponentRegistry componentRegistry = new EntityComponentRegistry();
        EntitySpawnRuleRegistry spawnRules = new EntitySpawnRuleRegistry();
        EntityRegistry registry = new EntityRegistry(componentRegistry, spawnRules);
        List<String> warnings = new ArrayList<>();
        int entityFiles = 0, spawnFiles = 0;
        List<Path> entityDirs = findDirectories(packsRoot, "entities");
        List<Path> spawnDirs = findDirectories(packsRoot, "spawn_rules");
        for (Path dir : entityDirs) {
            for (Path file : jsonFiles(dir)) {
                JsonNode json = read(file);
                EntityDefinition definition = EntityDefinition.fromJson(json);
                registry.register(definition);
                entityFiles++;
                warnForComponents(definition.identifier(), definition.components(), componentRegistry, warnings);
                definition.componentGroups().forEach((group, components) ->
                        warnForComponents(definition.identifier() + " group " + group, components, componentRegistry, warnings));
            }
        }
        for (Path dir : spawnDirs) {
            for (Path file : jsonFiles(dir)) {
                spawnRules.register(null, read(file));
                spawnFiles++;
            }
        }
        return new LoadResult(registry, entityFiles, spawnFiles, List.copyOf(warnings));
    }

    private static void warnForComponents(String owner, java.util.Map<String, JsonNode> components,
            EntityComponentRegistry registry, List<String> warnings) {
        components.keySet().forEach(component -> {
            if (!registry.hasRuntimeHandler(component)) {
                String status = registry.isKnown(component) ? "recognized but not simulated"
                        : "unknown and not executed";
                warnings.add(owner + " component " + component + " is " + status + "; raw JSON is retained");
            }
        });
    }

    private static JsonNode read(Path file) throws IOException {
        long size = Files.size(file);
        if (size > MAX_JSON_BYTES) throw new IOException("Behavior JSON exceeds 4 MiB: " + file);
        return JSON.readTree(file.toFile());
    }

    private static List<Path> findDirectories(Path root, String name) throws IOException {
        try (Stream<Path> stream = Files.walk(root, 8)) {
            return stream.filter(Files::isDirectory).filter(path -> path.getFileName().toString().equals(name))
                    .sorted().toList();
        }
    }

    private static List<Path> jsonFiles(Path dir) throws IOException {
        try (Stream<Path> stream = Files.walk(dir, 8)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".json"))
                    .sorted(Comparator.naturalOrder()).toList();
        }
    }

    public record LoadResult(EntityRegistry registry, int entityFiles, int spawnRuleFiles, List<String> warnings) {}
}
