package dev.powertodiumx.storage;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryKeyValueStoreTest {
    @Test
    void supportsKeyValueOperations() {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore();

        store.put("motd", "Hello");
        store.put("level", "10");

        assertEquals(Optional.of("Hello"), store.get("motd"));
        assertTrue(store.contains("level"));
        assertEquals(Set.of("motd", "level"), store.keys());
        assertEquals(2, store.size());
        assertTrue(store.remove("motd"));
        assertFalse(store.contains("motd"));
        assertEquals(1, store.size());
    }

    @Test
    void rejectsBlankKey() {
        InMemoryKeyValueStore store = new InMemoryKeyValueStore();

        assertThrows(IllegalArgumentException.class, () -> store.put(" ", "value"));
    }
}
