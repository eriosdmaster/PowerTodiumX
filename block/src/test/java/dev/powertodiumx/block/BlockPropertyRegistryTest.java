package dev.powertodiumx.block;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockPropertyRegistryTest {
    @TempDir
    Path temp;

    @Test
    void loadsDataDrivenDatasetFromJson() throws Exception {
        Path dataset = temp.resolve("block_properties.json");
        Files.writeString(dataset, """
                {
                  "minecraft:custom_block": {"rotation": 2, "enabled": true, "label": "base"},
                  "minecraft:other": {"level": 4000000000}
                }
                """);

        BlockPropertyRegistry registry = BlockPropertyRegistry.load(dataset);

        assertEquals(2, registry.size());
        assertEquals(Map.of("rotation", 2, "enabled", true, "label", "base"), registry.properties("minecraft:custom_block").orElseThrow());
        assertEquals(4_000_000_000L, registry.properties("minecraft:other").orElseThrow().get("level"));
        assertTrue(registry.properties("minecraft:missing").isEmpty());
    }

    @Test
    void loadsFromStreamAndRejectsInvalidDatasets() throws Exception {
        String json = "{\"minecraft:block\":{\"value\":1.5}}";
        BlockPropertyRegistry registry = BlockPropertyRegistry.load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1.5, registry.properties("minecraft:block").orElseThrow().get("value"));

        assertThrows(Exception.class, () -> BlockPropertyRegistry.load(
                new ByteArrayInputStream("[]".getBytes(StandardCharsets.UTF_8))));
        assertThrows(Exception.class, () -> BlockPropertyRegistry.load(
                new ByteArrayInputStream("{\"minecraft:block\":{\"value\":{}}}".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void supportsProgrammaticEntriesAndDefaultsToEmpty() {
        BlockPropertyRegistry registry = new BlockPropertyRegistry(Map.of(
                "minecraft:block", Map.of("flag", true)));
        assertEquals(Map.of("flag", true), registry.properties("minecraft:block").orElseThrow());

        assertTrue(BlockPropertyRegistry.empty().isEmpty());
        assertTrue(BlockPropertyRegistry.loadDefault().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new BlockPropertyRegistry(Map.of(
                "minecraft:block", Map.of("value", java.util.List.of(1)))));
    }
}
