package dev.powertodiumx.configuration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ConfigurationLoaderTest {
    @TempDir
    Path tempDir;

    @Test
    void providesDefaults() {
        ServerSettings settings = ServerSettings.defaults();

        assertEquals("0.0.0.0", settings.bindAddress());
        assertEquals(19132, settings.port());
        assertEquals(20, settings.maxPlayers());
        assertEquals("PowerTodiumX Server", settings.motd());
    }

    @Test
    void loadsPropertiesFromFile() throws IOException {
        Path path = tempDir.resolve("server.properties");
        Files.writeString(path, """
                bind.address=127.0.0.1
                server.port=19133
                server.max-players=50
                server.motd=Test Server
                """);

        ServerSettings settings = ConfigurationLoader.load(path);

        assertEquals("127.0.0.1", settings.bindAddress());
        assertEquals(19133, settings.port());
        assertEquals(50, settings.maxPlayers());
        assertEquals("Test Server", settings.motd());
    }

    @Test
    void usesDefaultsForMissingProperties() {
        ServerSettings settings = ConfigurationLoader.from(new Properties());

        assertEquals(ServerSettings.defaults(), settings);
    }

    @Test
    void rejectsInvalidPort() {
        Properties properties = new Properties();
        properties.setProperty(ConfigurationLoader.PORT_KEY, "70000");

        assertThrows(IllegalArgumentException.class, () -> ConfigurationLoader.from(properties));
    }

    @Test
    void rejectsNonNumericPort() {
        Properties properties = new Properties();
        properties.setProperty(ConfigurationLoader.PORT_KEY, "invalid");

        assertThrows(IllegalArgumentException.class, () -> ConfigurationLoader.from(properties));
    }

    @Test
    void loadOrDefaultReturnsDefaultsWhenFileIsMissing() throws IOException {
        ServerSettings settings = ConfigurationLoader.loadOrDefault(tempDir.resolve("missing.properties"));

        assertEquals(ServerSettings.defaults(), settings);
    }
}
