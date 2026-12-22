package dev.powertodiumx.item;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemStackTest {
    @Test
    void tracksCountAndDamage() {
        Item item = new Item("minecraft:pickaxe", 1, 100, Map.of());
        ItemStack stack = new ItemStack(item);

        ItemStack damaged = stack.withDamage(25);

        assertEquals(1, stack.count());
        assertEquals(100, stack.remainingDurability());
        assertTrue(damaged.isDamaged());
        assertEquals(75, damaged.remainingDurability());
    }

    @Test
    void rejectsInvalidCountAndDamage() {
        Item item = new Item("minecraft:stone", 16, 100, Map.of());

        assertThrows(IllegalArgumentException.class, () -> new ItemStack(item, 0));
        assertThrows(IllegalArgumentException.class, () -> new ItemStack(item, 17));
        assertThrows(IllegalArgumentException.class, () -> new ItemStack(item, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> new ItemStack(item, 1, 101));
    }
}
