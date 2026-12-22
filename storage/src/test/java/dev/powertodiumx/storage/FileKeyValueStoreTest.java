package dev.powertodiumx.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileKeyValueStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void persistsValuesAcrossInstances() throws IOException {
        Path path = tempDir.resolve("data/store.properties");
        FileKeyValueStore store = new FileKeyValueStore(path);
        store.put("motd", "Hello");
        store.put("level", "10");

        FileKeyValueStore reloaded = new FileKeyValueStore(path);

        assertEquals(Optional.of("Hello"), reloaded.get("motd"));
        assertEquals(Optional.of("10"), reloaded.get("level"));
        assertEquals(2, reloaded.size());
    }

    @Test
    void persistsRemoval() throws IOException {
        Path path = tempDir.resolve("store.properties");
        FileKeyValueStore store = new FileKeyValueStore(path);
        store.put("first", "1");
        store.put("second", "2");

        assertTrue(store.remove("first"));

        FileKeyValueStore reloaded = new FileKeyValueStore(path);
        assertEquals(Optional.empty(), reloaded.get("first"));
        assertEquals(Optional.of("2"), reloaded.get("second"));
    }

    @Test
    void startsEmptyWhenFileIsMissing() throws IOException {
        FileKeyValueStore store = new FileKeyValueStore(tempDir.resolve("missing.properties"));

        assertEquals(Optional.empty(), store.get("missing"));
        assertEquals(0, store.size());
    }

    @Test
    void rejectsBlankKey() throws IOException {
        FileKeyValueStore store = new FileKeyValueStore(tempDir.resolve("store.properties"));

        assertThrows(IllegalArgumentException.class, () -> store.put(" ", "value"));
    }
}
