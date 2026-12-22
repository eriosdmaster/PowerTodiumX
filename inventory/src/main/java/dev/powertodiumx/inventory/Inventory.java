package dev.powertodiumx.inventory;

import dev.powertodiumx.item.ItemStack;
import dev.powertodiumx.utilities.Preconditions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class Inventory {
    private final int size;
    private final Map<Integer, ItemStack> slots = new HashMap<>();

    public Inventory(int size) {
        if (size < 1) {
            throw new IllegalArgumentException("size must be positive");
        }
        this.size = size;
    }

    public synchronized void setItem(int slot, ItemStack stack) {
        validateSlot(slot);
        slots.put(slot, Preconditions.requireNonNull(stack, "stack"));
    }

    public synchronized Optional<ItemStack> getItem(int slot) {
        validateSlot(slot);
        return Optional.ofNullable(slots.get(slot));
    }

    public synchronized boolean removeItem(int slot) {
        validateSlot(slot);
        return slots.remove(slot) != null;
    }

    public synchronized void clear() {
        slots.clear();
    }

    public synchronized int usedSlots() {
        return slots.size();
    }

    public int size() {
        return size;
    }

    public synchronized List<SlotItem> getItems() {
        return slots.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new SlotItem(entry.getKey(), entry.getValue()))
                .toList();
    }

    public synchronized Optional<ItemStack> addItem(ItemStack stack) {
        Preconditions.requireNonNull(stack, "stack");
        int remaining = stack.count();
        List<Integer> occupiedSlots = slots.keySet().stream().sorted().toList();
        for (int slot : occupiedSlots) {
            if (remaining == 0) {
                break;
            }
            ItemStack current = slots.get(slot);
            if (current != null && current.item().equals(stack.item()) && current.damage() == stack.damage()
                    && current.enchantments().equals(stack.enchantments())) {
                int available = current.item().maxStackSize() - current.count();
                if (available > 0) {
                    int moved = Math.min(remaining, available);
                    slots.put(slot, current.withCount(current.count() + moved));
                    remaining -= moved;
                }
            }
        }
        for (int slot = 0; slot < size && remaining > 0; slot++) {
            if (!slots.containsKey(slot)) {
                int moved = Math.min(remaining, stack.item().maxStackSize());
                slots.put(slot, new ItemStack(stack.item(), moved, stack.damage()));
                remaining -= moved;
            }
        }
        if (remaining == 0) {
            return Optional.empty();
        }
        return Optional.of(new ItemStack(stack.item(), remaining, stack.damage()));
    }

    private void validateSlot(int slot) {
        if (slot < 0 || slot >= size) {
            throw new IllegalArgumentException("Slot out of range: " + slot);
        }
    }
}
