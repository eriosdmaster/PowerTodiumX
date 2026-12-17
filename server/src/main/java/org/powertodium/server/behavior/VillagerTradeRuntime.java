package org.powertodium.server.behavior;

import com.fasterxml.jackson.databind.JsonNode;
import org.powertodium.server.gameplay.GameplayRuntime;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative villager trade engine. A session is bound to one player, one villager
 * and one trade table; all item costs and rewards are committed as one inventory
 * transaction so a failed trade cannot charge the player.
 */
public final class VillagerTradeRuntime {
    private final GameplayRuntime gameplay;
    private final TradeTableRegistry tables;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Integer> uses = new ConcurrentHashMap<>();

    public VillagerTradeRuntime(GameplayRuntime gameplay, TradeTableRegistry tables) {
        this.gameplay = Objects.requireNonNull(gameplay);
        this.tables = Objects.requireNonNull(tables);
    }

    public Session open(UUID playerId, UUID villagerId, String tableId, int tier) {
        Objects.requireNonNull(playerId);
        Objects.requireNonNull(villagerId);
        if (gameplay.player(playerId) == null) throw new IllegalArgumentException("Player is not online");
        TradeTableRegistry.TradeTable table = tables.get(tableId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown trade table: " + tableId));
        if (tier < 0 || tier >= table.tiers().size()) throw new IllegalArgumentException("Invalid villager trade tier");
        Session session = new Session(playerId, villagerId, tableId, tier, System.nanoTime());
        sessions.put(playerId, session);
        return session;
    }

    public void close(UUID playerId) {
        if (playerId != null) sessions.remove(playerId);
    }

    public Optional<Session> session(UUID playerId) {
        return Optional.ofNullable(sessions.get(playerId));
    }

    public List<Offer> offers(UUID playerId) {
        Session session = requireSession(playerId);
        TradeTableRegistry.TradeTable table = tables.get(session.tableId()).orElseThrow();
        List<Offer> result = new ArrayList<>();
        for (int i = 0; i < table.tiers().get(session.tier()).trades().size(); i++) {
            TradeTableRegistry.Trade trade = table.tiers().get(session.tier()).trades().get(i);
            result.add(new Offer(i, parseItems(trade.wants()), parseItems(trade.gives()),
                    trade.maxUses(), used(session, i), trade.traderExperience()));
        }
        return List.copyOf(result);
    }

    /** Executes a trade only if the exact session and offer are still valid. */
    public boolean execute(UUID playerId, UUID villagerId, int offerIndex) {
        Session session = requireSession(playerId);
        if (!session.villagerId().equals(villagerId)) return false;
        GameplayRuntime.PlayerSession player = gameplay.player(playerId);
        if (player == null) return false;
        TradeTableRegistry.TradeTable table = tables.get(session.tableId()).orElse(null);
        if (table == null || session.tier() >= table.tiers().size()) return false;
        List<TradeTableRegistry.Trade> tierTrades = table.tiers().get(session.tier()).trades();
        if (offerIndex < 0 || offerIndex >= tierTrades.size()) return false;
        TradeTableRegistry.Trade trade = tierTrades.get(offerIndex);
        String usageKey = usageKey(session, offerIndex);
        int currentUses = uses.getOrDefault(usageKey, 0);
        if (currentUses >= trade.maxUses()) return false;

        List<Ingredient> costs = parseItems(trade.wants());
        List<Ingredient> rewards = parseItems(trade.gives());
        if (costs.isEmpty() || rewards.isEmpty()) return false;

        List<GameplayRuntime.ItemStack> before = player.inventory();
        GameplayRuntime.ItemStack[] after = before.toArray(GameplayRuntime.ItemStack[]::new);
        if (!remove(after, costs) || !insert(after, rewards)) return false;

        Map<Integer, GameplayRuntime.ItemStack> expected = new LinkedHashMap<>();
        Map<Integer, GameplayRuntime.ItemStack> updates = new LinkedHashMap<>();
        for (int slot = 0; slot < after.length; slot++) {
            expected.put(slot, before.get(slot));
            if (!Objects.equals(before.get(slot), after[slot])) updates.put(slot, after[slot]);
        }
        if (!gameplay.applyInventoryTransaction(playerId, expected, updates)) return false;
        uses.put(usageKey, currentUses + 1);
        return true;
    }

    private boolean remove(GameplayRuntime.ItemStack[] inventory, List<Ingredient> costs) {
        for (Ingredient cost : costs) {
            int remaining = cost.count();
            for (int slot = 0; slot < inventory.length && remaining > 0; slot++) {
                GameplayRuntime.ItemStack stack = inventory[slot];
                if (stack == null || !stack.identifier().equals(cost.identifier())) continue;
                int taken = Math.min(remaining, stack.count());
                inventory[slot] = stack.withCount(stack.count() - taken);
                remaining -= taken;
            }
            if (remaining != 0) return false;
        }
        return true;
    }

    private boolean insert(GameplayRuntime.ItemStack[] inventory, List<Ingredient> rewards) {
        for (Ingredient reward : rewards) {
            int remaining = reward.count();
            for (int slot = 0; slot < inventory.length && remaining > 0; slot++) {
                GameplayRuntime.ItemStack stack = inventory[slot];
                if (stack == null || !stack.identifier().equals(reward.identifier()) || stack.damage() != 0 || stack.count() >= 64) continue;
                int added = Math.min(64 - stack.count(), remaining);
                inventory[slot] = stack.withCount(stack.count() + added);
                remaining -= added;
            }
            for (int slot = 0; slot < inventory.length && remaining > 0; slot++) {
                if (inventory[slot] != null) continue;
                int added = Math.min(64, remaining);
                inventory[slot] = new GameplayRuntime.ItemStack(reward.identifier(), added, 0);
                remaining -= added;
            }
            if (remaining != 0) return false;
        }
        return true;
    }

    private int used(Session session, int index) {
        return uses.getOrDefault(usageKey(session, index), 0);
    }

    private String usageKey(Session session, int index) {
        return session.villagerId() + "|" + session.tableId() + "|" + session.tier() + "|" + index;
    }

    private Session requireSession(UUID playerId) {
        Session session = sessions.get(playerId);
        if (session == null) throw new IllegalStateException("Player has no active villager trade session");
        if (gameplay.player(playerId) == null) {
            sessions.remove(playerId);
            throw new IllegalStateException("Player is no longer online");
        }
        return session;
    }

    private static List<Ingredient> parseItems(JsonNode node) {
        List<Ingredient> result = new ArrayList<>();
        if (node == null || node.isNull() || node.isMissingNode()) return result;
        if (node.isArray()) {
            for (JsonNode entry : node) addIngredient(result, entry);
        } else if (node.isObject()) {
            addIngredient(result, node);
        }
        return List.copyOf(result);
    }

    private static void addIngredient(List<Ingredient> target, JsonNode node) {
        if (node == null || !node.isObject()) return;
        String id = node.path("item").asText(node.path("id").asText(""));
        if (id.isBlank()) return; // Tags are not item identifiers and must not be charged as if they were.
        int count = node.path("count").asInt(node.path("quantity").asInt(1));
        if (count > 0 && count <= 64 * 36) target.add(new Ingredient(id, count));
    }

    public record Ingredient(String identifier, int count) {
        public Ingredient {
            if (identifier == null || identifier.isBlank() || count < 1) throw new IllegalArgumentException("Invalid trade ingredient");
        }
    }

    public record Offer(int index, List<Ingredient> costs, List<Ingredient> rewards,
                        int maxUses, int uses, int traderExperience) {}

    public record Session(UUID playerId, UUID villagerId, String tableId, int tier, long openedAtNanos) {}
}
