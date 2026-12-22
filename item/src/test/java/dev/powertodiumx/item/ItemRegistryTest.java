package dev.powertodiumx.item;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemRegistryTest {
    @Test
    void registersAndRetrievesItems() {
        ItemRegistry registry = new ItemRegistry();
        Item item = new Item("minecraft:stick");

        registry.register(item);

        assertEquals(Optional.of(item), registry.get("minecraft:stick"));
        assertEquals(item, registry.require("minecraft:stick"));
        assertEquals(Set.of("minecraft:stick"), registry.ids());
        assertEquals(1, registry.size());
        assertThrows(IllegalArgumentException.class, () -> registry.register(item));
    }

    @Test
    void unregistersItem() {
        ItemRegistry registry = new ItemRegistry();
        registry.register(new Item("minecraft:stick"));

        assertTrue(registry.unregister("minecraft:stick"));
        assertTrue(registry.get("minecraft:stick").isEmpty());
        assertEquals(0, registry.size());
    }

    @Test
    void requireRejectsUnknownItem() {
        ItemRegistry registry = new ItemRegistry();

        assertThrows(IllegalArgumentException.class, () -> registry.require("missing"));
    }
}
