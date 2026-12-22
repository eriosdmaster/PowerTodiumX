package dev.powertodiumx.inventory;

import dev.powertodiumx.item.ItemStack;
import dev.powertodiumx.utilities.Preconditions;

public record SlotItem(int slot, ItemStack stack) {
    public SlotItem {
        if (slot < 0) {
            throw new IllegalArgumentException("slot must not be negative");
        }
        Preconditions.requireNonNull(stack, "stack");
    }
}
