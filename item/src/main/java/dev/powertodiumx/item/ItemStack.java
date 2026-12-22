package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;

public record ItemStack(Item item, int count, int damage, Map<String, Integer> enchantments) {
    public ItemStack {
        item = Preconditions.requireNonNull(item, "item");
        if (count < 1 || count > item.maxStackSize()) {
            throw new IllegalArgumentException("count must be between 1 and " + item.maxStackSize());
        }
        if (damage < 0 || damage > item.maxDurability()) {
            throw new IllegalArgumentException("damage must be between 0 and " + item.maxDurability());
        }
        enchantments = immutableEnchantments(enchantments);
    }

    public ItemStack(Item item) {
        this(item, 1, 0, Map.of());
    }

    public ItemStack(Item item, int count) {
        this(item, count, 0, Map.of());
    }

    public ItemStack(Item item, int count, int damage) {
        this(item, count, damage, Map.of());
    }

    public ItemStack withCount(int count) {
        return new ItemStack(item, count, damage, enchantments);
    }

    public ItemStack withDamage(int damage) {
        return new ItemStack(item, count, damage, enchantments);
    }

    public ItemStack withEnchantment(String id, int level) {
        Preconditions.requireNotBlank(id, "id");
        if (level < 1) {
            throw new IllegalArgumentException("level must be positive");
        }
        Map<String, Integer> updated = new HashMap<>(enchantments);
        updated.put(id, level);
        return new ItemStack(item, count, damage, updated);
    }

    public OptionalInt getEnchantmentLevel(String id) {
        Preconditions.requireNotBlank(id, "id");
        Integer level = enchantments.get(id);
        return level == null ? OptionalInt.empty() : OptionalInt.of(level);
    }

    public ItemStack repair(int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
        return new ItemStack(item, count, Math.max(0, damage - amount), enchantments);
    }

    public boolean isDamaged() {
        return damage > 0;
    }

    public int remainingDurability() {
        return item.maxDurability() - damage;
    }

    private static Map<String, Integer> immutableEnchantments(Map<String, Integer> source) {
        Preconditions.requireNonNull(source, "enchantments");
        Map<String, Integer> copy = new HashMap<>();
        source.forEach((key, value) -> {
            Preconditions.requireNotBlank(key, "enchantment id");
            Preconditions.requireNonNull(value, "enchantment level");
            if (value < 1) {
                throw new IllegalArgumentException("enchantment level must be positive");
            }
            copy.put(key, value);
        });
        return Map.copyOf(copy);
    }
}
