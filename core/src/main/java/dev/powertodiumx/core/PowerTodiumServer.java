package dev.powertodiumx.core;

import dev.powertodiumx.block.BlockRegistry;
import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.command.HelpCommand;
import dev.powertodiumx.configuration.ServerSettings;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.forms.Form;
import dev.powertodiumx.forms.FormManager;
import dev.powertodiumx.forms.FormResponse;
import dev.powertodiumx.forms.FormSender;
import dev.powertodiumx.network.SessionManager;
import dev.powertodiumx.network.nethernet.NetherNetTransport;
import dev.powertodiumx.network.session.ClientSessionManager;
import dev.powertodiumx.network.session.LoginAuthenticator;
import dev.powertodiumx.network.session.NetworkFormBridge;
import dev.powertodiumx.network.session.WorldPlayerInitializer;
import dev.powertodiumx.javascriptapi.JavaScriptPackManager;
import dev.powertodiumx.phpruntime.PhpPluginManager;
import dev.powertodiumx.pluginloader.PluginLoader;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.resourcepack.ResourcePackManager;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.utilities.Preconditions;
import dev.powertodiumx.world.BlockPos;
import dev.powertodiumx.world.ChunkPos;
import dev.powertodiumx.world.Dimension;
import dev.powertodiumx.world.World;
import dev.powertodiumx.world.WorldBorder;
import dev.powertodiumx.world.WorldManager;
import dev.powertodiumx.world.WorldSettings;
import dev.powertodiumx.worldgeneration.FlatChunkGenerator;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

public final class PowerTodiumServer implements AutoCloseable {
    public static final String NAME = "PowerTodiumX";
    public static final String VERSION = "0.1.0-SNAPSHOT";

    private final EventBus eventBus;
    private final ServerScheduler scheduler;
    private final CommandDispatcher commandDispatcher;
    private final SessionManager sessionManager;
    private final ServerSettings settings;
    private final WorldManager worldManager = new WorldManager();
    private final PlayerRegistry playerRegistry = new PlayerRegistry();
    private final BlockRegistry blockRegistry = new BlockRegistry();
    private final FormManager formManager;
    private final WorldPlayerInitializer playerInitializer;
    private final AtomicReference<ServerState> state = new AtomicReference<>(ServerState.NEW);
    private NetherNetTransport netherNetTransport;
    private PluginLoader pluginLoader;
    private PhpPluginManager phpPluginManager;
    private JavaScriptPackManager javaScriptPackManager;
    private volatile NetworkFormBridge formBridge;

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
        this.formManager = new FormManager(this::onFormResponse);
        this.playerInitializer = new WorldPlayerInitializer(worldManager, playerRegistry, blockRegistry);
        this.commandDispatcher.register(new HelpCommand(this.commandDispatcher));
        this.commandDispatcher.register(new VersionCommand());
    }

    private void onFormResponse(FormSender sender, Form form, FormResponse response) {
        eventBus.publish(new ServerEvents.FormSubmitted(this, sender.getName(), form, response));
    }

    public synchronized void start() {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("Server cannot start from state " + state.get());
        }
        state.set(ServerState.STARTING);
        try {
            ensureDefaultWorld();
            if (netherNetTransport != null) {
                netherNetTransport.start();
            }
            if (pluginLoader != null) {
                pluginLoader.loadAll();
            }
            if (phpPluginManager != null) {
                phpPluginManager.loadAll();
            }
            if (javaScriptPackManager != null) {
                javaScriptPackManager.loadAll();
            }
            eventBus.publish(new ServerEvents.Starting(this));
            state.set(ServerState.RUNNING);
            eventBus.publish(new ServerEvents.Started(this));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            state.set(ServerState.FAILED);
            closeAfterFailure(exception);
            throw new IllegalStateException("Server startup was interrupted", exception);
        } catch (IOException | RuntimeException exception) {
            state.set(ServerState.FAILED);
            closeAfterFailure(exception);
            if (exception instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("Could not load server plugins", exception);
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
            closeResources();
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

    public WorldManager getWorldManager() {
        return worldManager;
    }

    public PlayerRegistry getPlayerRegistry() {
        return playerRegistry;
    }

    public BlockRegistry getBlockRegistry() {
        return blockRegistry;
    }

    public FormManager getFormManager() {
        return formManager;
    }

    public WorldPlayerInitializer getPlayerInitializer() {
        return playerInitializer;
    }

    public synchronized ClientSessionManager createClientSessionManager(LoginAuthenticator authenticator,
                                                                         ResourcePackManager resourcePacks) {
        ServerState current = state.get();
        if (current != ServerState.NEW && current != ServerState.RUNNING) {
            throw new IllegalStateException("Client sessions cannot be created from state " + current);
        }
        ClientSessionManager manager = new ClientSessionManager(sessionManager, authenticator, resourcePacks, playerInitializer);
        NetworkFormBridge bridge = new NetworkFormBridge(manager, formManager);
        manager.setFormResponseHandler(bridge::handle);
        this.formBridge = bridge;
        wireJavaScriptForms();
        return manager;
    }

    public FormSender formSender(UUID playerId) {
        NetworkFormBridge bridge = formBridge;
        if (bridge == null) {
            throw new IllegalStateException("No client session manager was created; call createClientSessionManager first");
        }
        return bridge.sender(playerId);
    }

    public String sendForm(UUID playerId, Form form) {
        return formManager.send(formSender(playerId), form);
    }

    private void ensureDefaultWorld() {
        if (!worldManager.getWorlds().isEmpty()) {
            return;
        }
        World world = new World("world", new WorldSettings(0L, Dimension.OVERWORLD, true),
                new BlockPos(0, 64, 0), new WorldBorder(-60_000_000, 60_000_000, -60_000_000, 60_000_000));
        world.loadChunk(new ChunkPos(0, 0), new FlatChunkGenerator());
        worldManager.createWorld(world);
    }

    private void wireJavaScriptForms() {
        JavaScriptPackManager manager = javaScriptPackManager;
        NetworkFormBridge bridge = formBridge;
        if (manager != null && bridge != null) {
            manager.setFormManager(formManager);
            manager.setFormSenderProvider((playerId, playerName) -> bridge.sender(UUID.fromString(playerId)));
        }
    }

    public synchronized void setNetherNetTransport(NetherNetTransport netherNetTransport) {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("NetherNet transport must be configured before startup");
        }
        this.netherNetTransport = Preconditions.requireNonNull(netherNetTransport, "netherNetTransport");
    }

    public Optional<NetherNetTransport> getNetherNetTransport() {
        return Optional.ofNullable(netherNetTransport);
    }

    public synchronized void setPluginLoader(PluginLoader pluginLoader) {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("Plugin loader must be configured before startup");
        }
        this.pluginLoader = Preconditions.requireNonNull(pluginLoader, "pluginLoader");
    }

    public synchronized void setPhpPluginManager(PhpPluginManager phpPluginManager) {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("PHP plugin manager must be configured before startup");
        }
        this.phpPluginManager = Preconditions.requireNonNull(phpPluginManager, "phpPluginManager");
    }

    public synchronized void setJavaScriptPackManager(JavaScriptPackManager javaScriptPackManager) {
        if (state.get() != ServerState.NEW) {
            throw new IllegalStateException("JavaScript pack manager must be configured before startup");
        }
        this.javaScriptPackManager = Preconditions.requireNonNull(javaScriptPackManager, "javaScriptPackManager");
        wireJavaScriptForms();
    }

    private void closeAfterFailure(Throwable original) {
        try {
            closeResources();
        } catch (RuntimeException cleanupFailure) {
            original.addSuppressed(cleanupFailure);
        }
    }

    private void closeResources() {
        RuntimeException failure = null;
        if (phpPluginManager != null) {
            try {
                phpPluginManager.close();
            } catch (RuntimeException exception) {
                failure = exception;
            }
        }
        if (javaScriptPackManager != null) {
            try {
                javaScriptPackManager.close();
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (pluginLoader != null) {
            try {
                pluginLoader.close();
            } catch (IOException exception) {
                IllegalStateException wrapped = new IllegalStateException("Could not close Java plugin loader", exception);
                if (failure == null) {
                    failure = wrapped;
                } else {
                    failure.addSuppressed(wrapped);
                }
            }
        }
        try {
            closeNetherNet();
        } catch (RuntimeException exception) {
            if (failure == null) {
                failure = exception;
            } else {
                failure.addSuppressed(exception);
            }
        }
        scheduler.shutdown();
        sessionManager.closeAll();
        if (failure != null) {
            throw failure;
        }
    }

    private void closeNetherNet() {
        if (netherNetTransport != null) {
            netherNetTransport.close();
        }
    }

    @Override
    public void close() {
        stop();
    }
}
