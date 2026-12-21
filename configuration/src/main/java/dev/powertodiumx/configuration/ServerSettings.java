package dev.powertodiumx.configuration;

import dev.powertodiumx.utilities.Preconditions;

public record ServerSettings(String bindAddress, int port, int maxPlayers, String motd) {
    public ServerSettings {
        Preconditions.requireNotBlank(bindAddress, "bindAddress");
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port must be between 1 and 65535");
        }
        if (maxPlayers < 1) {
            throw new IllegalArgumentException("maxPlayers must be positive");
        }
        Preconditions.requireNonNull(motd, "motd");
    }

    public static ServerSettings defaults() {
        return new ServerSettings("0.0.0.0", 19132, 20, "PowerTodiumX Server");
    }
}
