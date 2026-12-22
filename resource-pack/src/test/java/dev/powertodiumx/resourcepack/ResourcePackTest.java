package dev.powertodiumx.resourcepack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ResourcePackTest {
    @TempDir
    Path tempDir;

    @Test
    void discoversResourcePacks() throws IOException {
        Path pack = Files.createDirectories(tempDir.resolve("resource-pack"));
        Files.writeString(pack.resolve("manifest.json"), "{\"name\":\"Resource\"}");

        List<ResourcePack> packs = ResourcePack.discover(tempDir);

        assertEquals(1, packs.size());
        assertEquals(pack, packs.get(0).path());
        assertEquals("{\"name\":\"Resource\"}", packs.get(0).manifestJson());
    }
}
