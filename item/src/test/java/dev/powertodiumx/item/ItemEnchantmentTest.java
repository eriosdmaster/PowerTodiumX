package dev.powertodiumx.item;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ItemEnchantmentTest {
    @Test
    void addsAndReadsEnchantments() {
        Item item = new Item("minecraft:sword", 1, 100, Map.of());
        ItemStack stack = new ItemStack(item).withEnchantment("sharpness", 2);

        assertEquals(OptionalInt.of(2), stack.getEnchantmentLevel("sharpness"));
        assertEquals(1, stack.enchantments().size());
        assertThrows(IllegalArgumentException.class, () -> stack.withEnchantment("sharpness", 0));
    }

    @Test
    void registersEnchantments() {
        EnchantmentRegistry registry = new EnchantmentRegistry();
        Enchantment enchantment = new Enchantment("sharpness", 5);

        registry.register(enchantment);

        assertEquals(Optional.of(enchantment), registry.get("sharpness"));
        assertEquals(enchantment, registry.require("sharpness"));
        assertThrows(IllegalArgumentException.class, () -> registry.register(enchantment));
    }
}
