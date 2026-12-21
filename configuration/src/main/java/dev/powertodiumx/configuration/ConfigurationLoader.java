package dev.powertodiumx.configuration;

import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class ConfigurationLoader {
    public static final String BIND_ADDRESS_KEY = "bind.address";
    public static final String PORT_KEY = "server.port";
    public static final String MAX_PLAYERS_KEY = "server.max-players";
    public static final String MOTD_KEY = "server.motd";

    private ConfigurationLoader() {
    }

    public static ServerSettings load(Path path) throws IOException {
        Preconditions.requireNonNull(path, "path");
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
        }
        return from(properties);
    }

    public static ServerSettings loadOrDefault(Path path) throws IOException {
        Preconditions.requireNonNull(path, "path");
        if (Files.notExists(path)) {
            return ServerSettings.defaults();
        }
        return load(path);
    }

    public static ServerSettings from(Properties properties) {
        Preconditions.requireNonNull(properties, "properties");
        ServerSettings defaults = ServerSettings.defaults();
        String bindAddress = properties.getProperty(BIND_ADDRESS_KEY, defaults.bindAddress());
        int port = parseInteger(properties, PORT_KEY, defaults.port());
        int maxPlayers = parseInteger(properties, MAX_PLAYERS_KEY, defaults.maxPlayers());
        String motd = properties.getProperty(MOTD_KEY, defaults.motd());
        return new ServerSettings(bindAddress, port, maxPlayers, motd);
    }

    private static int parseInteger(Properties properties, String key, int defaultValue) {
        String value = properties.getProperty(key);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer for " + key + ": " + value, exception);
        }
    }
}
