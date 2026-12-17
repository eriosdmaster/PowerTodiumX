package org.powertodium.server.behavior;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.powertodium.api.CustomBlockDefinition;
import org.powertodium.api.CustomBlockRegistry;
import org.powertodium.api.CustomItemDefinition;
import org.powertodium.api.CustomItemRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Loads BP item/block definitions and executes .mcfunction files through the server command dispatcher. */
public final class BehaviorPackRuntime {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long MAX_JSON_BYTES = 4L * 1024 * 1024;
    private static final int MAX_FUNCTION_DEPTH = 16;
    private static final int MAX_COMMANDS_PER_CALL = 10_000;
    private final Map<String, List<String>> functions = new LinkedHashMap<>();
    private final Consumer<String> commandDispatcher;
    private int executedCommands;
    private final LootTableRegistry lootTables = new LootTableRegistry();
    private final RecipeRegistry recipes = new RecipeRegistry();
    private final TradeTableRegistry tradeTables = new TradeTableRegistry();
    private final BehaviorScriptCatalog scripts = new BehaviorScriptCatalog();

    public BehaviorPackRuntime(Consumer<String> commandDispatcher) {
        this.commandDispatcher = Objects.requireNonNull(commandDispatcher);
    }

    public LoadResult load(Path root, CustomItemRegistry items, CustomBlockRegistry blocks) throws IOException {
        if (!Files.isDirectory(root)) throw new IOException("Behavior packs directory does not exist: " + root);
        int itemCount = 0, blockCount = 0, functionCount = 0;
        List<String> warnings = new ArrayList<>();
        try (Stream<Path> packDirs = Files.list(root)) {
            for (Path pack : packDirs.filter(Files::isDirectory).sorted().toList()) {
                Path manifest = pack.resolve("manifest.json");
                if (!Files.isRegularFile(manifest)) continue;
                JsonNode header = read(manifest).path("header");
                lootTables.load(pack); recipes.load(pack); tradeTables.load(pack); scripts.load(pack);
                String namespace = pack.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
                if (namespace.isBlank()) namespace = "behavior";
                Path itemDir = pack.resolve("items");
                if (Files.isDirectory(itemDir)) for (Path file : jsonFiles(itemDir)) {
                    JsonNode rootNode = read(file);
                    JsonNode description = rootNode.path("minecraft:item").path("description");
                    if (description.isMissingNode()) description = rootNode.path("description");
                    String identifier = description.path("identifier").asText("");
                    if (identifier.isBlank()) throw new IOException("Behavior item has no description.identifier: " + file);
                    JsonNode components = rootNode.path("minecraft:item").path("components");
                    if (components.isMissingNode()) components = rootNode.path("components");
                    Map<String,String> componentMap = stringComponents(components);
                    int maxStack = components.path("minecraft:max_stack_size").asInt(64);
                    int maxDamage = components.path("minecraft:durability").path("max_durability").asInt(0);
                    String display = components.path("minecraft:display_name").path("value").asText(identifier);
                    items.register(new CustomItemDefinition(identifier, display, maxStack, maxDamage, componentMap));
                    itemCount++;
                }
                Path blockDir = pack.resolve("blocks");
                if (Files.isDirectory(blockDir)) for (Path file : jsonFiles(blockDir)) {
                    JsonNode rootNode = read(file);
                    JsonNode description = rootNode.path("minecraft:block").path("description");
                    if (description.isMissingNode()) description = rootNode.path("description");
                    String identifier = description.path("identifier").asText("");
                    if (identifier.isBlank()) throw new IOException("Behavior block has no description.identifier: " + file);
                    JsonNode components = rootNode.path("minecraft:block").path("components");
                    if (components.isMissingNode()) components = rootNode.path("components");
                    double hardness = components.path("minecraft:destructible_by_mining").path("seconds_to_destroy").asDouble(1);
                    double resistance = components.path("minecraft:destructible_by_explosion").path("explosion_resistance").asDouble(1);
                    boolean solid = !components.path("minecraft:collision_box").isMissingNode()
                            && !components.path("minecraft:collision_box").isNull()
                            && !components.path("minecraft:collision_box").isBoolean();
                    boolean transparent = components.has("minecraft:material_instances")
                            && components.path("minecraft:material_instances").toString().toLowerCase(Locale.ROOT).contains("transparent");
                    Map<String,String> states = stringComponents(description.path("states"));
                    String display = description.path("menu_category").path("category").asText(identifier);
                    blocks.register(new CustomBlockDefinition(identifier, display, hardness, resistance, solid, transparent, states));
                    blockCount++;
                }
                Path functionDir = pack.resolve("functions");
                if (Files.isDirectory(functionDir)) try (Stream<Path> files = Files.walk(functionDir, 12)) {
                    for (Path file : files.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().endsWith(".mcfunction")).sorted().toList()) {
                        String relative = functionDir.relativize(file).toString().replace('\\','/');
                        String name = namespace + ":" + relative.substring(0, relative.length() - ".mcfunction".length());
                        List<String> lines = Files.readAllLines(file);
                        functions.put(name, lines.stream().map(String::trim)
                                .filter(line -> !line.isEmpty() && !line.startsWith("#")).toList());
                        functionCount++;
                    }
                }
            }
        }
        return new LoadResult(itemCount, blockCount, functionCount, List.copyOf(functions.keySet()), List.copyOf(warnings), lootTables.identifiers().size(), recipes.recipes().size(), tradeTables.tables().size(), scripts.modules().size());
    }

    public boolean execute(String name) {
        executedCommands = 0;
        return execute(name, 0);
    }
    private boolean execute(String name, int depth) {
        if (depth >= MAX_FUNCTION_DEPTH) throw new IllegalStateException("Behavior function recursion limit reached");
        String requested=normalize(name);
        List<String> lines=functions.get(requested);
        if(lines==null&&!requested.contains(":")){
            List<List<String>> matches=functions.entrySet().stream()
                    .filter(entry->entry.getKey().endsWith(":"+requested)).map(Map.Entry::getValue).toList();
            if(matches.size()>1)throw new IllegalArgumentException("Ambiguous behavior function; use namespace:path: "+requested);
            if(matches.size()==1)lines=matches.get(0);
        }
        if (lines == null) return false;
        for (String line : lines) {
            if (++executedCommands > MAX_COMMANDS_PER_CALL)
                throw new IllegalStateException("Behavior function command budget exceeded");
            String command = line.startsWith("/") ? line.substring(1) : line;
            if (command.regionMatches(true, 0, "function ", 0, 9)) {
                if (!execute(command.substring(9).trim(), depth + 1))
                    throw new IllegalArgumentException("Unknown nested behavior function: " + command.substring(9).trim());
            } else commandDispatcher.accept(command);
        }
        return true;
    }
    public List<String> functionNames() { return List.copyOf(functions.keySet()); }
    public LootTableRegistry lootTables() { return lootTables; }
    public RecipeRegistry recipes() { return recipes; }
    public TradeTableRegistry tradeTables() { return tradeTables; }
    public BehaviorScriptCatalog scripts() { return scripts; }

    private static String normalize(String name) {
        String value = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("/") || value.contains("..") || value.contains("\\"))
            throw new IllegalArgumentException("Invalid behavior function identifier");
        return value;
    }
    private static Map<String,String> stringComponents(JsonNode node) {
        Map<String,String> result = new LinkedHashMap<>();
        if (node != null && node.isObject()) node.fields().forEachRemaining(e -> result.put(e.getKey(), e.getValue().toString()));
        return result;
    }
    private static JsonNode read(Path file) throws IOException {
        if (Files.size(file) > MAX_JSON_BYTES) throw new IOException("Behavior JSON exceeds 4 MiB: " + file);
        JsonNode node = JSON.readTree(file.toFile());
        if (node == null || !node.isObject()) throw new IOException("Expected JSON object: " + file);
        return node;
    }
    private static List<Path> jsonFiles(Path dir) throws IOException {
        try (Stream<Path> stream = Files.walk(dir, 12)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted().toList();
        }
    }
    public record LoadResult(int items, int blocks, int functions, List<String> functionNames, List<String> warnings, int lootTables, int recipes, int tradeTables, int scripts) {}
}