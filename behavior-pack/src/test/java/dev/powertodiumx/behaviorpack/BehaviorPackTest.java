package dev.powertodiumx.behaviorpack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BehaviorPackTest {
    @TempDir
    Path tempDir;

    @Test
    void discoversBehaviorPacks() throws IOException {
        Path pack = Files.createDirectories(tempDir.resolve("behavior-pack"));
        Files.writeString(pack.resolve("manifest.json"), "{\"name\":\"Behavior\"}");

        List<BehaviorPack> packs = BehaviorPack.discover(tempDir);

        assertEquals(1, packs.size());
        assertEquals(pack, packs.get(0).path());
        assertEquals("{\"name\":\"Behavior\"}", packs.get(0).manifestJson());
    }
}
