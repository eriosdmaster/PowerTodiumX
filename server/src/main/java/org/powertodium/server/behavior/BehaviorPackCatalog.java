package org.powertodium.server.behavior;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * First-stage Bedrock behavior-pack catalog. Validates pack manifests and indexes
 * entity, item, block and function resources without pretending to execute scripts.
 */
public final class BehaviorPackCatalog {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long MAX_JSON_BYTES = 4L * 1024 * 1024;

    public Result load(Path root) throws IOException {
        if (!Files.isDirectory(root)) throw new IOException("Behavior packs directory does not exist: " + root);
        List<Pack> packs = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int entities = 0, items = 0, blocks = 0, functions = 0;
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path manifest = dir.resolve("manifest.json");
                if (!Files.isRegularFile(manifest)) { warnings.add("Ignored folder without manifest.json: " + dir); continue; }
                JsonNode json = read(manifest);
                JsonNode header = json.path("header");
                String name = header.path("name").asText(dir.getFileName().toString());
                String uuid = header.path("uuid").asText("");
                String version = header.path("version").toString();
                if (uuid.isBlank() || !validUuid(uuid)) throw new IOException("Invalid behavior pack header UUID: " + manifest);
                JsonNode modules = json.path("modules");
                if (!modules.isArray() || modules.isEmpty()) throw new IOException("Behavior pack has no modules: " + manifest);
                packs.add(new Pack(name, uuid, version, dir));
                entities += countJson(dir.resolve("entities"));
                items += countJson(dir.resolve("items"));
                blocks += countJson(dir.resolve("blocks"));
                functions += countFiles(dir.resolve("functions"), ".mcfunction");
                // Parse every indexed definition now so malformed JSON fails during startup.
                validateJsonDirectory(dir.resolve("entities"));
                validateJsonDirectory(dir.resolve("items"));
                validateJsonDirectory(dir.resolve("blocks"));
            }
        }
        return new Result(List.copyOf(packs), entities, items, blocks, functions, List.copyOf(warnings));
    }

    private static boolean validUuid(String value) {
        try { UUID.fromString(value); return true; } catch (IllegalArgumentException e) { return false; }
    }
    private static JsonNode read(Path file) throws IOException {
        long size = Files.size(file);
        if (size > MAX_JSON_BYTES) throw new IOException("Behavior pack JSON exceeds 4 MiB: " + file);
        JsonNode node = JSON.readTree(file.toFile());
        if (node == null || !node.isObject()) throw new IOException("Expected JSON object: " + file);
        return node;
    }
    private static void validateJsonDirectory(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return;
        for (Path file : files(dir, ".json")) read(file);
    }
    private static int countJson(Path dir) throws IOException { return Files.isDirectory(dir) ? files(dir, ".json").size() : 0; }
    private static int countFiles(Path dir, String suffix) throws IOException { return Files.isDirectory(dir) ? files(dir, suffix).size() : 0; }
    private static List<Path> files(Path dir, String suffix) throws IOException {
        try (Stream<Path> stream = Files.walk(dir, 8)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(suffix))
                    .sorted(Comparator.naturalOrder()).toList();
        }
    }
    public record Pack(String name, String uuid, String version, Path directory) {}
    public record Result(List<Pack> packs, int entityDefinitions, int itemDefinitions,
                         int blockDefinitions, int functions, List<String> warnings) {}
}