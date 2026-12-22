package dev.powertodiumx.behaviorpack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void discoversScripts() throws IOException {
        Path pack = Files.createDirectories(tempDir.resolve("behavior-pack"));
        Files.writeString(pack.resolve("manifest.json"), "{}");
        Path scripts = Files.createDirectories(pack.resolve("scripts"));
        Files.writeString(scripts.resolve("main.js"), "// main");
        Path lib = Files.createDirectories(scripts.resolve("lib"));
        Files.writeString(lib.resolve("util.js"), "// util");
        Files.writeString(scripts.resolve("readme.txt"), "text");
        BehaviorPack behaviorPack = new BehaviorPack(pack, "{}");

        List<Path> discovered = behaviorPack.discoverScripts();

        assertEquals(2, discovered.size());
        assertTrue(discovered.contains(scripts.resolve("main.js")));
        assertTrue(discovered.contains(lib.resolve("util.js")));
    }
}
