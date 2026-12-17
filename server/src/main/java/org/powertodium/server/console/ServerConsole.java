package org.powertodium.server.console;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Logger;

/** Interactive server console with a dedicated input thread and safe shutdown. */
public final class ServerConsole implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger("PowerTodiumX/Console");
    private final AtomicBoolean running = new AtomicBoolean();
    private final Consumer<String> commandHandler;
    private Thread thread;

    public ServerConsole(Consumer<String> commandHandler) {
        this.commandHandler = Objects.requireNonNull(commandHandler);
    }

    public void start() {
        if (!running.compareAndSet(false, true)) return;
        thread = new Thread(this::readLoop, "PowerTodiumX-Console");
        thread.setDaemon(true);
        thread.start();
        LOG.info("Console ready. Type help for available commands.");
    }

    private void readLoop() {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while (running.get() && (line = input.readLine()) != null) {
                String command = line.trim();
                if (command.isEmpty()) continue;
                try { commandHandler.accept(command); }
                catch (RuntimeException e) { LOG.warning("Command failed: " + e.getMessage()); }
            }
        } catch (IOException e) {
            if (running.get()) LOG.warning("Console input stopped: " + e.getMessage());
        } finally { running.set(false); }
    }

    public static String normalize(String command) {
        String value = command == null ? "" : command.trim();
        return value.startsWith("/") ? value.substring(1) : value;
    }

    @Override public void close() {
        running.set(false);
        if (thread != null) thread.interrupt();
    }
}