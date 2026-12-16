package org.powertodium.data;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Immutable, version-pinned views of the vanilla registries exported by BedrockExtractor.
 * Every JSON asset is opened through BedrockDataAccess, which re-checks its manifest SHA-256.
 */
public final class BedrockRuntimeRegistries {
    private static final Map<String, String> JSON_ASSETS = Map.of(
            "blocks", "blocks.json.gz",
            "items", "items.json.gz",
            "biomes", "biomes.json.gz",
            "entities", "entities.json.gz",
            "recipes", "recipes.json.gz",
            "enchantments", "enchantments.json.gz",
            "attributes", "attributes.json.gz",
            "commands", "commands.json.gz"
    );

    private final String releaseTag;
    private final int protocolVersion;
    private final Map<String, JsonNode> registries;
    private final boolean hasBlockPalette;

    private BedrockRuntimeRegistries(String releaseTag, int protocolVersion,
                                     Map<String, JsonNode> registries, boolean hasBlockPalette) {
        this.releaseTag = releaseTag;
        this.protocolVersion = protocolVersion;
        this.registries = Map.copyOf(registries);
        this.hasBlockPalette = hasBlockPalette;
    }

    public static BedrockRuntimeRegistries load(BedrockDataAccess data) throws IOException {
        Map<String, JsonNode> loaded = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : JSON_ASSETS.entrySet()) {
            if (data.hasAsset(entry.getValue())) {
                JsonNode root = data.readJson(entry.getValue());
                if (root == null || root.isNull()) {
                    throw new IOException("BedrockExtractor registry is empty: " + entry.getValue());
                }
                loaded.put(entry.getKey(), root);
            }
        }
        if (!loaded.containsKey("blocks") || !loaded.containsKey("items")) {
            throw new IOException("BedrockExtractor release must include blocks.json.gz and items.json.gz");
        }
        return new BedrockRuntimeRegistries("verified", 0, loaded, data.hasAsset("block_palette.nbt"));
    }

    public JsonNode get(String registryName) {
        return registries.get(registryName);
    }

    public Set<String> names() {
        return registries.keySet();
    }

    public int entryCount(String registryName) {
        JsonNode root = registries.get(registryName);
        if (root == null) return 0;
        if (root.isArray() || root.isObject()) return root.size();
        return 1;
    }

    public boolean hasBlockPalette() {
        return hasBlockPalette;
    }
}