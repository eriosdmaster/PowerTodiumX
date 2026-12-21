package dev.powertodiumx.server;

import dev.powertodiumx.configuration.ConfigurationLoader;
import dev.powertodiumx.configuration.ServerSettings;
import dev.powertodiumx.console.ConsoleLogger;
import dev.powertodiumx.console.ConsoleSender;
import dev.powertodiumx.core.PowerTodiumServer;
import dev.powertodiumx.core.ServerEvents;
import dev.powertodiumx.events.EventPriority;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;

public final class PowerTodiumXApplication {
    private PowerTodiumXApplication() {
    }

    public static void main(String[] args) throws IOException {
        ServerSettings settings = ConfigurationLoader.loadOrDefault(Path.of("server.properties"));
        PowerTodiumServer server = new PowerTodiumServer(settings);
        ConsoleLogger logger = ConsoleLogger.system();
        server.getCommandDispatcher().register(new StopCommand(server));
        server.getEventBus().register(ServerEvents.Starting.class, EventPriority.NORMAL,
                event -> logger.info("Starting " + PowerTodiumServer.NAME));
        server.getEventBus().register(ServerEvents.Started.class, EventPriority.NORMAL,
                event -> logger.info("Server started"));
        server.getEventBus().register(ServerEvents.Stopping.class, EventPriority.NORMAL,
                event -> logger.info("Stopping server"));
        server.getEventBus().register(ServerEvents.Stopped.class, EventPriority.NORMAL,
                event -> logger.info("Server stopped"));
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "powertodiumx-shutdown"));
        try (server; BufferedReader reader = new BufferedReader(new InputStreamReader(System.in))) {
            server.start();
            ConsoleSender console = new ConsoleSender(logger::info);
            while (server.isRunning()) {
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                if (!line.isBlank()) {
                    server.getCommandDispatcher().dispatch(console, line);
                }
            }
        }
    }
}
