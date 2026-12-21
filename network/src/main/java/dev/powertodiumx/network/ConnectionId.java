package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.util.UUID;

public record ConnectionId(UUID value) {
    public ConnectionId {
        Preconditions.requireNonNull(value, "value");
    }

    public static ConnectionId random() {
        return new ConnectionId(UUID.randomUUID());
    }
}
