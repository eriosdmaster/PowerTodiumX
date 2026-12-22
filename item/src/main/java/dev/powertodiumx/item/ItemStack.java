package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

public record ItemStack(Item item, int count, int damage) {
    public ItemStack {
        item = Preconditions.requireNonNull(item, "item");
        if (count < 1 || count > item.maxStackSize()) {
            throw new IllegalArgumentException("count must be between 1 and " + item.maxStackSize());
        }
        if (damage < 0 || damage > item.maxDurability()) {
            throw new IllegalArgumentException("damage must be between 0 and " + item.maxDurability());
        }
    }

    public ItemStack(Item item) {
        this(item, 1, 0);
    }

    public ItemStack(Item item, int count) {
        this(item, count, 0);
    }

    public ItemStack withCount(int count) {
        return new ItemStack(item, count, damage);
    }

    public ItemStack withDamage(int damage) {
        return new ItemStack(item, count, damage);
    }

    public boolean isDamaged() {
        return damage > 0;
    }

    public int remainingDurability() {
        return item.maxDurability() - damage;
    }
}
