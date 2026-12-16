package org.powertodium.data;

import com.fasterxml.jackson.databind.JsonNode;
import org.cloudburstmc.nbt.NBTInputStream;
import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.nbt.NbtUtils;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only runtime view of the real BedrockExtractor 1.26.70 release assets.
 * Names match the release manifest (JSON files are plain JSON, not gzip).
 */
public final class BedrockRuntimeRegistries {
    private static final Map<String, String> JSON_ASSETS = Map.ofEntries(
            Map.entry("biomes", "biomes.json"),
            Map.entry("itemPalette", "item_palette.json"),
            Map.entry("creativeItems", "creative_items.json"),
            Map.entry("recipes", "recipes.json"),
            Map.entry("blockTags", "block_tags.json"),
            Map.entry("itemTags", "item_tags.json"),
            Map.entry("biomeMappings", "mappings_biomes.json"),
            Map.entry("trimData", "trim_data.json"),
            Map.entry("voxelShapes", "voxel_shapes.json"),
            Map.entry("disconnectMessages", "disconnection_error_messaging.json")
    );

    private final Map<String, JsonNode> json;
    private final NbtList<NbtMap> blockPalette;
    private final NbtMap blockDefinitions;
    private final NbtMap biomeDefinitions;
    private final NbtMap entityIdentifiers;
    private final NbtMap itemComponents;

    private BedrockRuntimeRegistries(Map<String, JsonNode> json, NbtList<NbtMap> blockPalette,
                                     NbtMap blockDefinitions, NbtMap biomeDefinitions,
                                     NbtMap entityIdentifiers, NbtMap itemComponents) {
        this.json = Map.copyOf(json);
        this.blockPalette = blockPalette;
        this.blockDefinitions = blockDefinitions;
        this.biomeDefinitions = biomeDefinitions;
        this.entityIdentifiers = entityIdentifiers;
        this.itemComponents = itemComponents;
    }

    public static BedrockRuntimeRegistries load(BedrockDataAccess data) throws IOException {
        Map<String, JsonNode> json = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : JSON_ASSETS.entrySet()) {
            if (data.hasAsset(entry.getValue())) {
                JsonNode root = data.readJson(entry.getValue());
                if (root == null || root.isNull()) throw new IOException("Empty BedrockExtractor asset: " + entry.getValue());
                json.put(entry.getKey(), root);
            }
        }

        NbtMap paletteRoot = readGzipNbtMap(data, "block_palette.nbt");
        List<NbtMap> paletteEntries = paletteRoot.getList("blocks", NbtType.COMPOUND);
        if (paletteEntries == null || paletteEntries.isEmpty()) throw new IOException("block_palette.nbt contains no block states");
        NbtList<NbtMap> palette = new NbtList<>(NbtType.COMPOUND, paletteEntries);

        NbtMap blockDefinitions = readOptionalGzipNbtMap(data, "block_definitions.nbt");
        NbtMap biomeDefinitions = readOptionalGzipNbtMap(data, "biome_definitions.nbt");
        NbtMap entityIdentifiers = readOptionalGzipNbtMap(data, "entity_identifiers.nbt");
        NbtMap itemComponents = readOptionalGzipNbtMap(data, "item_components.nbt");

        if (!json.containsKey("itemPalette")) throw new IOException("Missing item_palette.json");
        if (!json.containsKey("biomes")) throw new IOException("Missing biomes.json");
        return new BedrockRuntimeRegistries(json, palette, blockDefinitions, biomeDefinitions,
                entityIdentifiers, itemComponents);
    }

    private static NbtMap readOptionalGzipNbtMap(BedrockDataAccess data, String name) throws IOException {
        return data.hasAsset(name) ? readGzipNbtMap(data, name) : NbtMap.EMPTY;
    }

    private static NbtMap readGzipNbtMap(BedrockDataAccess data, String name) throws IOException {
        try (var input = data.openAsset(name);
             NBTInputStream nbt = NbtUtils.createGZIPReader(input, true, true, 64L * 1024 * 1024)) {
            Object root = nbt.readTag();
            if (!(root instanceof NbtMap map)) throw new IOException(name + " root tag is not a compound");
            return map;
        }
    }

    public JsonNode get(String name) { return json.get(name); }
    public Set<String> names() { return json.keySet(); }
    public NbtList<NbtMap> blockPalette() { return blockPalette; }
    public NbtMap blockDefinitions() { return blockDefinitions; }
    public NbtMap biomeDefinitions() { return biomeDefinitions; }
    public NbtMap entityIdentifiers() { return entityIdentifiers; }
    public NbtMap itemComponents() { return itemComponents; }
    public int blockCount() { return blockPalette.size(); }

    public int entryCount(String name) {
        JsonNode root = json.get(name);
        if (root == null) return 0;
        JsonNode value = root.isObject() && root.size() == 1 ? root.elements().next() : root;
        return value.isArray() || value.isObject() ? value.size() : 1;
    }
}