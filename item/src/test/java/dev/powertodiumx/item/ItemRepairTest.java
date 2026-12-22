package dev.powertodiumx.item;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItemRepairTest {
    @Test
    void repairsDamage() {
        Item item = new Item("minecraft:pickaxe", 1, 100, Map.of());
        ItemStack stack = new ItemStack(item, 1, 50);

        ItemStack repaired = stack.repair(20);

        assertEquals(30, repaired.damage());
        assertEquals(70, repaired.remainingDurability());
        assertEquals(0, stack.repair(100).damage());
        assertThrows(IllegalArgumentException.class, () -> stack.repair(-1));
    }
}
