package dev.powertodiumx.item;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemTest {
    @Test
    void providesDefaultsAndImmutableComponents() {
        Item item = new Item("minecraft:stick");

        Item updated = item.withComponent("owner", "test");

        assertEquals(64, item.maxStackSize());
        assertEquals(0, item.maxDurability());
        assertTrue(item.components().isEmpty());
        assertEquals(Optional.of("test"), updated.getComponent("owner"));
    }

    @Test
    void rejectsInvalidLimits() {
        assertThrows(IllegalArgumentException.class, () -> new Item("invalid", 0, 0, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Item("invalid", 64, -1, Map.of()));
    }
}
