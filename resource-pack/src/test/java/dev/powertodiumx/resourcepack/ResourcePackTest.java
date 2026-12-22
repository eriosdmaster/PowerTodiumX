package dev.powertodiumx.resourcepack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void discoversTextures() throws IOException {
        Path pack = Files.createDirectories(tempDir.resolve("resource-pack"));
        Files.writeString(pack.resolve("manifest.json"), "{}");
        Path textures = Files.createDirectories(pack.resolve("textures"));
        Files.writeString(textures.resolve("block.png"), "png");
        Files.writeString(textures.resolve("item.png"), "png");
        Files.writeString(textures.resolve("notes.txt"), "text");
        ResourcePack resourcePack = new ResourcePack(pack, "{}");

        List<Path> discovered = resourcePack.discoverTextures();

        assertEquals(2, discovered.size());
        assertTrue(discovered.contains(textures.resolve("block.png")));
        assertTrue(discovered.contains(textures.resolve("item.png")));
    }
}
