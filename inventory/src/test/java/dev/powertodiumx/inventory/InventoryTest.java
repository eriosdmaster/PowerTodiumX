package dev.powertodiumx.inventory;

import dev.powertodiumx.item.Item;
import dev.powertodiumx.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryTest {
    @Test
    void setsGetsAndRemovesSlots() {
        Inventory inventory = new Inventory(2);
        ItemStack stack = new ItemStack(item(10, 0), 1);
        inventory.setItem(0, stack);

        assertEquals(Optional.of(stack), inventory.getItem(0));
        assertEquals(1, inventory.usedSlots());
        assertTrue(inventory.removeItem(0));
        assertTrue(inventory.getItem(0).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> inventory.getItem(-1));
        assertThrows(IllegalArgumentException.class, () -> inventory.getItem(2));
    }

    @Test
    void addItemMergesAndUsesEmptySlots() {
        Inventory inventory = new Inventory(2);
        Item item = item(10, 0);

        assertTrue(inventory.addItem(new ItemStack(item, 6)).isEmpty());
        assertTrue(inventory.addItem(new ItemStack(item, 6)).isEmpty());

        assertEquals(List.of(10, 2), inventory.getItems().stream()
                .map(entry -> entry.stack().count()).toList());
    }

    @Test
    void addItemReturnsLeftoverWhenFull() {
        Inventory inventory = new Inventory(1);
        Item item = item(10, 0);
        assertTrue(inventory.addItem(new ItemStack(item, 10)).isEmpty());

        Optional<ItemStack> leftover = inventory.addItem(new ItemStack(item, 5));

        assertEquals(5, leftover.orElseThrow().count());
        assertEquals(1, inventory.usedSlots());
    }

    @Test
    void doesNotMergeDifferentDamage() {
        Inventory inventory = new Inventory(1);
        Item item = item(10, 100);
        assertTrue(inventory.addItem(new ItemStack(item, 5, 0)).isEmpty());

        Optional<ItemStack> leftover = inventory.addItem(new ItemStack(item, 5, 1));

        assertEquals(5, leftover.orElseThrow().count());
        assertEquals(0, inventory.getItem(0).orElseThrow().damage());
    }

    @Test
    void doesNotMergeDifferentEnchantments() {
        Inventory inventory = new Inventory(1);
        Item item = item(10, 0);
        assertTrue(inventory.addItem(new ItemStack(item, 5).withEnchantment("sharpness", 1)).isEmpty());

        Optional<ItemStack> leftover = inventory.addItem(new ItemStack(item, 5).withEnchantment("sharpness", 2));

        assertEquals(5, leftover.orElseThrow().count());
    }

    @Test
    void clearEmptiesInventory() {
        Inventory inventory = new Inventory(2);
        inventory.setItem(0, new ItemStack(item(10, 0), 1));

        inventory.clear();

        assertEquals(0, inventory.usedSlots());
        assertTrue(inventory.getItems().isEmpty());
    }

    private static Item item(int maxStackSize, int maxDurability) {
        return new Item("test:item", maxStackSize, maxDurability, Map.of());
    }
}
