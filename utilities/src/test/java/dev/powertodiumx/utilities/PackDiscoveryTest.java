package dev.powertodiumx.utilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackDiscoveryTest {
    @TempDir
    Path tempDir;

    @Test
    void discoversPacksWithManifests() throws IOException {
        Path first = Files.createDirectories(tempDir.resolve("pack-a"));
        Path second = Files.createDirectories(tempDir.resolve("pack-b"));
        Files.createDirectories(tempDir.resolve("without-manifest"));
        Files.writeString(first.resolve("manifest.json"), "{\"name\":\"A\"}");
        Files.writeString(second.resolve("manifest.json"), "{\"name\":\"B\"}");

        List<PackDescriptor> packs = PackDiscovery.discover(tempDir);

        assertEquals(2, packs.size());
        assertEquals(first, packs.get(0).path());
        assertEquals("{\"name\":\"A\"}", packs.get(0).manifestJson());
        assertEquals(second, packs.get(1).path());
    }

    @Test
    void returnsEmptyWhenRootDoesNotExist() throws IOException {
        assertTrue(PackDiscovery.discover(tempDir.resolve("missing")).isEmpty());
    }

    @Test
    void rejectsBlankManifest() throws IOException {
        Path pack = Files.createDirectories(tempDir.resolve("blank-pack"));
        Files.writeString(pack.resolve("manifest.json"), " ");

        assertThrows(IOException.class, () -> PackDiscovery.discover(tempDir));
    }
}
