package org.powertodium.server.behavior;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Indexes Bedrock shaped/shapeless recipes and matches 2x2/3x3 crafting grids. */
public final class RecipeRegistry {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Map<String, Recipe> recipes = new LinkedHashMap<>();

    public void load(Path pack) throws IOException {
        Path root = pack.resolve("recipes");
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> stream = Files.walk(root, 12)) {
            for (Path file : stream.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
                JsonNode doc = JSON.readTree(file.toFile());
                boolean shaped = doc.has("minecraft:recipe_shaped");
                JsonNode body = shaped ? doc.path("minecraft:recipe_shaped") : doc.path("minecraft:recipe_shapeless");
                if (!body.isObject()) continue;
                String id = body.path("description").path("identifier").asText("");
                if (id.isBlank()) id = pack.getFileName() + ":" + root.relativize(file).toString()
                        .replace('\\', '/').replaceAll("\\.json$", "");
                Map<Character, String> key = new LinkedHashMap<>();
                JsonNode keyNode = body.path("key");
                if (keyNode.isObject()) keyNode.fields().forEachRemaining(entry ->
                        key.put(entry.getKey().charAt(0), itemId(entry.getValue())));
                List<String> pattern = new ArrayList<>();
                JsonNode patternNode = body.path("pattern");
                if (patternNode.isArray()) patternNode.forEach(row -> pattern.add(row.asText()));
                List<String> ingredients = new ArrayList<>();
                if (shaped) {
                    for (String row : pattern) for (char symbol : row.toCharArray())
                        if (symbol != ' ' && key.containsKey(symbol)) ingredients.add(key.get(symbol));
                } else if (body.path("ingredients").isArray()) {
                    for (JsonNode ingredient : body.path("ingredients")) ingredients.add(itemId(ingredient));
                }
                JsonNode result = body.path("result");
                String output = result.path("item").asText(result.path("id").asText(""));
                int count = result.path("count").asInt(1);
                if (!output.isBlank() && !ingredients.isEmpty())
                    recipes.put(id, new Recipe(id, ingredients, output, Math.max(1, count), shaped, pattern, key));
            }
        }
    }

    private static String itemId(JsonNode node) {
        return node.isTextual() ? node.asText() : node.path("item").asText(node.path("tag").asText(""));
    }

    public Optional<Recipe> findMatch(List<String> grid) {
        for (Recipe recipe : recipes.values()) {
            if (recipe.shaped() ? matchesShaped(recipe, grid) : matchesShapeless(recipe, grid))
                return Optional.of(recipe);
        }
        return Optional.empty();
    }

    private boolean matchesShapeless(Recipe recipe, List<String> grid) {
        Map<String, Integer> have = new HashMap<>();
        for (String item : grid) if (item != null && !item.isBlank()) have.merge(item, 1, Integer::sum);
        Map<String, Integer> need = new HashMap<>();
        recipe.ingredients().forEach(item -> need.merge(item, 1, Integer::sum));
        return need.equals(have);
    }

    private boolean matchesShaped(Recipe recipe, List<String> grid) {
        int side = grid.size() == 4 ? 2 : grid.size() == 9 ? 3 : 0;
        if (side == 0 || recipe.pattern().isEmpty()) return false;
        List<String> rows = recipe.pattern();
        int height = rows.size(), width = rows.stream().mapToInt(String::length).max().orElse(0);
        if (height > side || width > side) return false;
        for (int oy = 0; oy <= side - height; oy++) for (int ox = 0; ox <= side - width; ox++) {
            if (matchesAt(recipe, grid, side, ox, oy, false) || matchesAt(recipe, grid, side, ox, oy, true)) return true;
        }
        return false;
    }

    private boolean matchesAt(Recipe recipe, List<String> grid, int side, int ox, int oy, boolean mirror) {
        for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
            String expected = null;
            int py = y - oy, px = x - ox;
            if (py >= 0 && py < recipe.pattern().size()) {
                String row = recipe.pattern().get(py);
                if (px >= 0 && px < row.length()) {
                    int symbolIndex = mirror ? row.length() - 1 - px : px;
                    char symbol = row.charAt(symbolIndex);
                    if (symbol != ' ') expected = recipe.key().get(symbol);
                }
            }
            String actual = grid.get(y * side + x);
            if (expected == null ? actual != null && !actual.isBlank() : !expected.equals(actual)) return false;
        }
        return true;
    }

    public Collection<Recipe> recipes() { return List.copyOf(recipes.values()); }

    public record Recipe(String identifier, List<String> ingredients, String result, int count,
                         boolean shaped, List<String> pattern, Map<Character, String> key) {
        public Recipe {
            ingredients = List.copyOf(ingredients);
            pattern = List.copyOf(pattern);
            key = Map.copyOf(key);
        }
    }
}
