package org.powertodium.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BedrockDataAccessTest {
    @TempDir Path temp;

    @Test
    void readsOnlyManifestListedJsonAssets() throws Exception {
        Path file = temp.resolve("items.json");
        Files.writeString(file, "{\"minecraft:items\":[{\"name\":\"minecraft:stone\"}]}");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        GameDataSet data = new GameDataSet("1.26.70.1", "1.26.70", 2259, temp, Map.of("items.json", hash));
        BedrockDataAccess access = new BedrockDataAccess(data);

        assertTrue(access.hasAsset("items.json"));
        assertEquals("minecraft:stone", access.readJson("items.json").path("minecraft:items").get(0).path("name").asText());
        assertThrows(java.io.IOException.class, () -> access.openAsset("other.json"));
    }

    @Test
    void detectsFilesChangedAfterInitialManifestValidation() throws Exception {
        Path file = temp.resolve("items.json");
        Files.writeString(file, "{\"items\":[]}");
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        GameDataSet data = new GameDataSet("1.26.70.1", "1.26.70", 2259, temp, Map.of("items.json", hash));
        Files.writeString(file, "{\"items\":[\"tampered\"]}");

        assertThrows(java.io.IOException.class, () -> new BedrockDataAccess(data).readJson("items.json"));
    }
}
