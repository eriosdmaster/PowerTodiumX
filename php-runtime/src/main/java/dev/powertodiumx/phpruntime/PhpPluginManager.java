package dev.powertodiumx.phpruntime;

import dev.powertodiumx.command.CommandDispatcher;
import dev.powertodiumx.command.CommandSender;
import dev.powertodiumx.events.EventBus;
import dev.powertodiumx.player.PlayerRegistry;
import dev.powertodiumx.scheduler.ServerScheduler;
import dev.powertodiumx.scoreboard.Scoreboard;
import dev.powertodiumx.storage.KeyValueStore;
import dev.powertodiumx.utilities.Preconditions;
import dev.powertodiumx.world.WorldManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PhpPluginManager implements AutoCloseable {
    private final Path root;
    private final PhpRuntime runtime;
    private final CommandDispatcher commands;
    private final EventBus events;
    private final JavaApiBridge bridge;
    private final Scoreboard scoreboard;
    private final Map<String, PhpPluginManifest> loaded = new LinkedHashMap<>();

    public PhpPluginManager(Path root, Path phpExecutable, CommandDispatcher commands, EventBus events,
                            PlayerRegistry players, WorldManager worlds, KeyValueStore storage,
                            ServerScheduler scheduler) {
        this(root, phpExecutable, commands, events, players, worlds, storage, scheduler, new Scoreboard());
    }

    public PhpPluginManager(Path root, Path phpExecutable, CommandDispatcher commands, EventBus events,
                            PlayerRegistry players, WorldManager worlds, KeyValueStore storage,
                            ServerScheduler scheduler, Scoreboard scoreboard) {
        this(root, new PhpRuntime(phpExecutable), commands, events, players, worlds, storage, scheduler, scoreboard);
    }

    public PhpPluginManager(Path root, PhpRuntime runtime, CommandDispatcher commands, EventBus events,
                            PlayerRegistry players, WorldManager worlds, KeyValueStore storage,
                            ServerScheduler scheduler) {
        this(root, runtime, commands, events, players, worlds, storage, scheduler, new Scoreboard());
    }

    public PhpPluginManager(Path root, PhpRuntime runtime, CommandDispatcher commands, EventBus events,
                            PlayerRegistry players, WorldManager worlds, KeyValueStore storage,
                            ServerScheduler scheduler, Scoreboard scoreboard) {
        this.root = Preconditions.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.runtime = Preconditions.requireNonNull(runtime, "runtime");
        this.commands = Preconditions.requireNonNull(commands, "commands");
        this.events = Preconditions.requireNonNull(events, "events");
        this.scoreboard = Preconditions.requireNonNull(scoreboard, "scoreboard");
        this.bridge = new JavaApiBridge(commands, events, players, worlds, storage, scheduler, scoreboard);
        this.bridge.setRuntime(runtime);
        runtime.setJavaBridge(bridge);
    }

    public synchronized void loadAll() throws IOException {
        if (!loaded.isEmpty()) {
            throw new IllegalStateException("PHP plugins are already loaded");
        }
        List<PhpPluginManifest> ordered = sort(byName(discover()));
        String loading = null;
        try {
            for (PhpPluginManifest manifest : ordered) {
                loading = manifest.name();
                Map<String, Object> parameters = new HashMap<>();
                parameters.put("name", manifest.name());
                parameters.put("path", manifest.mainFile().toString());
                if (manifest.className() != null) {
                    parameters.put("class", manifest.className());
                }
                runtime.request("loadPlugin", parameters);
                loaded.put(manifest.name(), manifest);
                runtime.request("enablePlugin", Map.of("name", manifest.name()));
                loading = null;
            }
        } catch (RuntimeException exception) {
            if (loading != null && !loaded.containsKey(loading)) {
                try {
                    runtime.request("unloadPlugin", Map.of("name", loading));
                } catch (RuntimeException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                } finally {
                    bridge.unregisterOwner(loading);
                }
            }
            try {
                closeLoaded();
            } catch (RuntimeException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
    }

    public synchronized void unload(String name) {
        Preconditions.requireNotBlank(name, "name");
        if (!loaded.containsKey(name)) {
            throw new IllegalArgumentException("Unknown loaded PHP plugin: " + name);
        }
        List<String> dependents = loaded.values().stream()
                .filter(manifest -> manifest.depends().contains(name))
                .map(PhpPluginManifest::name)
                .sorted()
                .toList();
        if (!dependents.isEmpty()) {
            throw new IllegalStateException("Cannot unload " + name + " while required by " + dependents);
        }
        try {
            runtime.request("unloadPlugin", Map.of("name", name));
        } finally {
            bridge.unregisterOwner(name);
            loaded.remove(name);
        }
    }

    public boolean dispatch(CommandSender sender, String input) {
        Preconditions.requireNonNull(sender, "sender");
        bridge.registerSender(sender);
        try {
            return commands.dispatch(sender, input);
        } finally {
            bridge.unregisterSender(sender.getName());
        }
    }

    public void publishEvent(String name, Map<String, Object> data) {
        events.publish(new PhpEvent(name, data));
    }

    public synchronized List<String> getLoadedPlugins() {
        return List.copyOf(loaded.keySet());
    }

    public PhpRuntime getRuntime() {
        return runtime;
    }

    public Scoreboard getScoreboard() {
        return scoreboard;
    }

    @Override
    public synchronized void close() {
        try {
            closeLoaded();
        } finally {
            runtime.close();
        }
    }

    private List<PhpPluginManifest> discover() throws IOException {
        return PhpPluginManifestReader.discover(root);
    }

    private Map<String, PhpPluginManifest> byName(List<PhpPluginManifest> manifests) throws IOException {
        Map<String, PhpPluginManifest> result = new HashMap<>();
        for (PhpPluginManifest manifest : manifests) {
            if (result.putIfAbsent(manifest.name(), manifest) != null) {
                throw new IOException("Duplicate PHP plugin name: " + manifest.name());
            }
        }
        return result;
    }

    private List<PhpPluginManifest> sort(Map<String, PhpPluginManifest> byName) throws IOException {
        List<PhpPluginManifest> result = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (String name : byName.keySet().stream().sorted().toList()) {
            visit(name, byName, visiting, visited, result);
        }
        return result;
    }

    private void visit(String name, Map<String, PhpPluginManifest> byName,
                       Set<String> visiting, Set<String> visited, List<PhpPluginManifest> result) throws IOException {
        if (visited.contains(name)) {
            return;
        }
        if (!visiting.add(name)) {
            throw new IOException("PHP plugin dependency cycle at: " + name);
        }
        PhpPluginManifest manifest = byName.get(name);
        for (String dependency : manifest.depends()) {
            if (!byName.containsKey(dependency)) {
                throw new IOException("Missing PHP plugin dependency: " + dependency + " required by " + name);
            }
            visit(dependency, byName, visiting, visited, result);
        }
        visiting.remove(name);
        visited.add(name);
        result.add(manifest);
    }

    private void closeLoaded() {
        RuntimeException failure = null;
        List<PhpPluginManifest> reverse = new ArrayList<>(loaded.values());
        for (int index = reverse.size() - 1; index >= 0; index--) {
            PhpPluginManifest manifest = reverse.get(index);
            try {
                runtime.request("unloadPlugin", Map.of("name", manifest.name()));
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            } finally {
                bridge.unregisterOwner(manifest.name());
                loaded.remove(manifest.name());
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
