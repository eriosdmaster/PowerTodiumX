package dev.powertodiumx.pluginloader;

import dev.powertodiumx.pluginapi.Plugin;
import dev.powertodiumx.pluginapi.PluginManager;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PluginLoader implements AutoCloseable {
    private final Path root;
    private final PluginManager pluginManager;
    private final Map<String, LoadedPlugin> loaded = new LinkedHashMap<>();

    public PluginLoader(Path root, PluginManager pluginManager) {
        this.root = Preconditions.requireNonNull(root, "root").toAbsolutePath().normalize();
        this.pluginManager = Preconditions.requireNonNull(pluginManager, "pluginManager");
    }

    public List<PluginManifest> discover() throws IOException {
        return PluginManifestReader.discover(root);
    }

    public synchronized void loadAll() throws IOException {
        if (!loaded.isEmpty()) {
            throw new IllegalStateException("Plugins are already loaded");
        }
        Map<String, PluginManifest> byName = new HashMap<>();
        for (PluginManifest manifest : discover()) {
            PluginManifest previous = byName.putIfAbsent(manifest.name(), manifest);
            if (previous != null) {
                throw new IOException("Duplicate plugin name: " + manifest.name());
            }
        }
        List<PluginManifest> ordered = sort(byName);
        try {
            for (PluginManifest manifest : ordered) {
                load(manifest);
            }
        } catch (IOException | RuntimeException exception) {
            try {
                closeLoadedPlugins();
            } catch (IOException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
    }

    public synchronized void unload(String name) throws IOException {
        Preconditions.requireNotBlank(name, "name");
        LoadedPlugin plugin = loaded.get(name);
        if (plugin == null) {
            throw new IllegalArgumentException("Unknown loaded plugin: " + name);
        }
        List<String> dependents = loaded.values().stream()
                .filter(candidate -> candidate.manifest().depends().contains(name))
                .map(candidate -> candidate.manifest().name())
                .sorted()
                .toList();
        if (!dependents.isEmpty()) {
            throw new IllegalStateException("Cannot unload " + name + " while required by " + dependents);
        }
        IOException failure = null;
        try {
            pluginManager.unregister(name);
        } catch (RuntimeException exception) {
            failure = new IOException("Failed to unload plugin " + name, exception);
        } finally {
            try {
                plugin.classLoader().close();
            } catch (IOException exception) {
                if (failure == null) {
                    failure = exception;
                } else {
                    failure.addSuppressed(exception);
                }
            }
            loaded.remove(name);
        }
        if (failure != null) {
            throw failure;
        }
    }

    public synchronized List<String> getLoadOrder() {
        return List.copyOf(loaded.keySet());
    }

    @Override
    public synchronized void close() throws IOException {
        closeLoadedPlugins();
    }

    private void load(PluginManifest manifest) throws IOException {
        URLClassLoader classLoader = null;
        boolean registered = false;
        try {
            classLoader = new URLClassLoader(
                    new java.net.URL[]{manifest.jar().toUri().toURL()},
                    PluginLoader.class.getClassLoader());
            Class<?> mainClass = Class.forName(manifest.mainClass(), true, classLoader);
            if (!Plugin.class.isAssignableFrom(mainClass)) {
                throw new IOException("Main class does not implement Plugin: " + manifest.mainClass());
            }
            Plugin plugin = (Plugin) mainClass.getDeclaredConstructor().newInstance();
            if (!manifest.name().equals(plugin.getName())) {
                throw new IOException("Plugin name does not match manifest: " + manifest.name());
            }
            pluginManager.register(plugin);
            registered = true;
            pluginManager.enable(manifest.name());
            loaded.put(manifest.name(), new LoadedPlugin(manifest, plugin, classLoader));
        } catch (Exception exception) {
            if (registered) {
                try {
                    pluginManager.unregister(manifest.name());
                } catch (RuntimeException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                }
            }
            if (classLoader != null) {
                try {
                    classLoader.close();
                } catch (IOException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                }
            }
            if (exception instanceof IOException ioException) {
                throw ioException;
            }
            if (exception instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IOException("Cannot load plugin " + manifest.name(), exception);
        }
    }

    private List<PluginManifest> sort(Map<String, PluginManifest> byName) throws IOException {
        List<PluginManifest> result = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (String name : byName.keySet().stream().sorted().toList()) {
            visit(name, byName, visiting, visited, result);
        }
        return result;
    }

    private void visit(String name, Map<String, PluginManifest> byName,
                       Set<String> visiting, Set<String> visited, List<PluginManifest> result) throws IOException {
        if (visited.contains(name)) {
            return;
        }
        if (!visiting.add(name)) {
            throw new IOException("Plugin dependency cycle at: " + name);
        }
        PluginManifest manifest = byName.get(name);
        for (String dependency : manifest.depends()) {
            if (!byName.containsKey(dependency)) {
                throw new IOException("Missing plugin dependency: " + dependency + " required by " + name);
            }
            visit(dependency, byName, visiting, visited, result);
        }
        visiting.remove(name);
        visited.add(name);
        result.add(manifest);
    }

    private void closeLoadedPlugins() throws IOException {
        IOException failure = null;
        List<LoadedPlugin> reverse = new ArrayList<>(loaded.values());
        for (int index = reverse.size() - 1; index >= 0; index--) {
            LoadedPlugin plugin = reverse.get(index);
            String name = plugin.manifest().name();
            try {
                pluginManager.unregister(name);
            } catch (RuntimeException exception) {
                IOException wrapped = new IOException("Failed to unload plugin " + name, exception);
                if (failure == null) {
                    failure = wrapped;
                } else {
                    failure.addSuppressed(wrapped);
                }
            } finally {
                try {
                    plugin.classLoader().close();
                } catch (IOException exception) {
                    if (failure == null) {
                        failure = new IOException("Failed to close plugin class loader", exception);
                    } else {
                        failure.addSuppressed(exception);
                    }
                }
                loaded.remove(name);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private record LoadedPlugin(PluginManifest manifest, Plugin plugin, URLClassLoader classLoader) {
    }
}
