package dev.powertodiumx.core;

import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.command.HelpCommand;
import dev.powertodiumx.configuration.ServerSettings;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.network.SessionManager;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.utilities.Preconditions;

import java.util.concurrent.atomic.AtomicReference;

public final class PowerTodiumServer implements AutoCloseable {
    public static final String NAME = "PowerTodiumX";
    public static final String VERSION = "0.1.0-SNAPSHOT";

    private final EventBus eventBus;
    private final ServerScheduler scheduler;
    private final CommandDispatcher commandDispatcher;
    private final SessionManager sessionManager;
    private final ServerSettings settings;
    private final AtomicReference<ServerState> state = new AtomicReference<>(ServerState.NEW);

    public PowerTodiumServer() {
        this(ServerSettings.defaults());
    }

    public PowerTodiumServer(ServerSettings settings) {
        this(new EventBus(), new ServerScheduler("powertodiumx-async"), new CommandDispatcher(), new SessionManager(), settings);
    }

    public PowerTodiumServer(EventBus eventBus, ServerScheduler scheduler, CommandDispatcher commandDispatcher) {
        this(eventBus, scheduler, commandDispatcher, new SessionManager(), ServerSettings.defaults());
    }

    public PowerTodiumServer(EventBus eventBus, ServerScheduler scheduler, CommandDispatcher commandDispatcher, SessionManager sessionManager) {
        this(eventBus, scheduler, commandDispatcher, sessionManager, ServerSettings.defaults());
    }

    public PowerTodiumServer(EventBus eventBus, ServerScheduler scheduler, CommandDispatcher commandDispatcher, SessionManager sessionManager, ServerSettings settings) {
        this.eventBus = Preconditions.requireNonNull(eventBus, "eventBus");
        this.scheduler = Preconditions.requireNonNull(scheduler, "scheduler");
        this.commandDispatcher = Preconditions.requireNonNull(commandDispatcher, "commandDispatcher");
        this.sessionManager = Preconditions.requireNonNull(sessionManager, "sessionManager");
        this.settings = Preconditions.requireNonNull(settings, "settings");
        this.commandDispatcher.register(new HelpCommand(this.commandDispatcher));
        this.commandDispatcher.register(new VersionCommand());
    }

    public synchronized void start() {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("Server cannot start from state " + state.get());
        }
        state.set(ServerState.STARTING);
        try {
            eventBus.publish(new ServerEvents.Starting(this));
            state.set(ServerState.RUNNING);
            eventBus.publish(new ServerEvents.Started(this));
        } catch (RuntimeException exception) {
            state.set(ServerState.FAILED);
            scheduler.shutdown();
            sessionManager.closeAll();
            throw exception;
        }
    }

    public synchronized void stop() {
        ServerState current = state.get();
        if (current == ServerState.STOPPED || current == ServerState.STOPPING) {
            return;
        }
        state.set(ServerState.STOPPING);
        try {
            if (current == ServerState.RUNNING) {
                eventBus.publish(new ServerEvents.Stopping(this));
            }
            sessionManager.closeAll();
            scheduler.shutdown();
            state.set(ServerState.STOPPED);
            eventBus.publish(new ServerEvents.Stopped(this));
        } catch (RuntimeException exception) {
            state.set(ServerState.FAILED);
            throw exception;
        }
    }

    public boolean isRunning() {
        return state.get() == ServerState.RUNNING;
    }

    public ServerState getState() {
        return state.get();
    }

    public EventBus getEventBus() {
        return eventBus;
    }

    public ServerScheduler getScheduler() {
        return scheduler;
    }

    public CommandDispatcher getCommandDispatcher() {
        return commandDispatcher;
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public ServerSettings getSettings() {
        return settings;
    }

    @Override
    public void close() {
        stop();
    }
}
