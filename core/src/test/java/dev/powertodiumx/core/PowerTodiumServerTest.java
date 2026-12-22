package dev.powertodiumx.core;

import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.configuration.ServerSettings;
import dev.powertodiumx.events.EventPriority;
import dev.powertodiumx.network.ConnectionState;
import dev.powertodiumx.network.Session;
import dev.powertodiumx.pluginapi.Plugin;
import dev.powertodiumx.pluginapi.PluginManager;
import dev.powertodiumx.pluginloader.PluginLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerTodiumServerTest {
    @Test
    void lifecyclePublishesEventsAndExposesWorkingCommands() {
        PowerTodiumServer server = new PowerTodiumServer();
        List<String> events = new ArrayList<>();
        server.getEventBus().register(ServerEvents.Starting.class, EventPriority.NORMAL, event -> events.add("starting"));
        server.getEventBus().register(ServerEvents.Started.class, EventPriority.NORMAL, event -> events.add("started"));
        server.getEventBus().register(ServerEvents.Stopping.class, EventPriority.NORMAL, event -> events.add("stopping"));
        server.getEventBus().register(ServerEvents.Stopped.class, EventPriority.NORMAL, event -> events.add("stopped"));

        server.start();
        assertTrue(server.isRunning());
        TestSender sender = new TestSender();
        assertTrue(server.getCommandDispatcher().dispatch(sender, "version"));
        assertEquals(List.of("PowerTodiumX 0.1.0-SNAPSHOT"), sender.messages);

        server.stop();

        assertEquals(ServerState.STOPPED, server.getState());
        assertEquals(List.of("starting", "started", "stopping", "stopped"), events);
        assertTrue(server.getScheduler().isClosed());
    }

    @Test
    void stopClosesNetworkSessions() {
        PowerTodiumServer server = new PowerTodiumServer();
        Session session = server.getSessionManager().open(InetSocketAddress.createUnresolved("localhost", 19132));
        server.start();

        server.stop();

        assertEquals(ConnectionState.DISCONNECTED, session.getState());
        assertEquals(0, server.getSessionManager().size());
    }

    @Test
    void exposesConfiguredSettings() {
        ServerSettings settings = new ServerSettings("127.0.0.1", 19133, 50, "Test Server");
        PowerTodiumServer server = new PowerTodiumServer(settings);

        assertEquals(settings, server.getSettings());
        server.stop();
    }

    @Test
    void rejectsSecondStart() {
        PowerTodiumServer server = new PowerTodiumServer();
        server.start();
        try {
            assertThrows(IllegalStateException.class, server::start);
        } finally {
            server.stop();
        }
    }

    @Test
    void stopIsIdempotent() {
        PowerTodiumServer server = new PowerTodiumServer();

        server.stop();
        server.stop();

        assertEquals(ServerState.STOPPED, server.getState());
    }

    @Test
    void optionalPluginLoaderParticipatesInServerLifecycle(@TempDir Path temp) throws Exception {
        Path pluginDirectory = Files.createDirectories(temp.resolve("test"));
        String mainClass = TestPlugin.class.getName();
        String classResource = mainClass.replace('.', '/') + ".class";
        try (InputStream input = TestPlugin.class.getClassLoader().getResourceAsStream(classResource);
             JarOutputStream jar = new JarOutputStream(Files.newOutputStream(pluginDirectory.resolve("test.jar")))) {
            jar.putNextEntry(new JarEntry(classResource));
            input.transferTo(jar);
            jar.closeEntry();
        }
        Files.writeString(pluginDirectory.resolve("plugin.json"), """
                {
                  "name": "test",
                  "version": "1.0.0",
                  "main": "%s",
                  "api": "1.0"
                }
                """.formatted(mainClass));
        TestPlugin.disables = 0;
        PluginManager plugins = new PluginManager();
        PowerTodiumServer server = new PowerTodiumServer();
        server.setPluginLoader(new PluginLoader(temp, plugins));
        server.start();
        assertEquals(Set.of("test"), plugins.getEnabledPlugins());

        server.stop();

        assertEquals(0, plugins.size());
        assertEquals(1, TestPlugin.disables);
    }

    public static class TestPlugin implements Plugin {
        private static int disables;

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public void onDisable() {
            disables++;
        }
    }

    private static final class TestSender implements CommandSender {
        private final List<String> messages = new ArrayList<>();

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public boolean hasPermission(String permission) {
            return true;
        }

        @Override
        public void sendMessage(String message) {
            messages.add(message);
        }
    }
}
