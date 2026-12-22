package dev.powertodiumx.item;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class EnchantmentRegistry {
    private final Map<String, Enchantment> enchantments = new ConcurrentHashMap<>();

    public void register(Enchantment enchantment) {
        Preconditions.requireNonNull(enchantment, "enchantment");
        Enchantment existing = enchantments.putIfAbsent(enchantment.id(), enchantment);
        if (existing != null) {
            throw new IllegalArgumentException("Enchantment already registered: " + enchantment.id());
        }
    }

    public Optional<Enchantment> get(String id) {
        Preconditions.requireNotBlank(id, "id");
        return Optional.ofNullable(enchantments.get(id));
    }

    public Enchantment require(String id) {
        Preconditions.requireNotBlank(id, "id");
        Enchantment enchantment = enchantments.get(id);
        if (enchantment == null) {
            throw new IllegalArgumentException("Unknown enchantment: " + id);
        }
        return enchantment;
    }

    public boolean unregister(String id) {
        Preconditions.requireNotBlank(id, "id");
        return enchantments.remove(id) != null;
    }

    public Set<String> ids() {
        return enchantments.keySet().stream()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    public int size() {
        return enchantments.size();
    }
}
