package dev.powertodiumx.player;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class PlayerRegistry {
    private final Map<UUID, Player> players = new ConcurrentHashMap<>();

    public void register(Player player) {
        Preconditions.requireNonNull(player, "player");
        Player existing = players.putIfAbsent(player.id(), player);
        if (existing != null) {
            throw new IllegalArgumentException("Player already registered: " + player.id());
        }
    }

    public void update(Player player) {
        Preconditions.requireNonNull(player, "player");
        if (players.replace(player.id(), player) == null) {
            throw new IllegalArgumentException("Unknown player: " + player.id());
        }
    }

    public Optional<Player> get(UUID id) {
        Preconditions.requireNonNull(id, "id");
        return Optional.ofNullable(players.get(id));
    }

    public Player require(UUID id) {
        Preconditions.requireNonNull(id, "id");
        Player player = players.get(id);
        if (player == null) {
            throw new IllegalArgumentException("Unknown player: " + id);
        }
        return player;
    }

    public boolean unregister(UUID id) {
        Preconditions.requireNonNull(id, "id");
        return players.remove(id) != null;
    }

    public Set<UUID> ids() {
        return players.keySet().stream()
                .sorted()
                .collect(Collectors.toUnmodifiableSet());
    }

    public int size() {
        return players.size();
    }
}
