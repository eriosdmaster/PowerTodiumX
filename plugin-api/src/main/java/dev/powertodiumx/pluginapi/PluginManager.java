package dev.powertodiumx.pluginapi;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class PluginManager {
    private final Map<String, Plugin> plugins = new ConcurrentHashMap<>();
    private final Set<String> enabled = ConcurrentHashMap.newKeySet();

    public void register(Plugin plugin) {
        Preconditions.requireNonNull(plugin, "plugin");
        String name = Preconditions.requireNotBlank(plugin.getName(), "plugin.name");
        Plugin existing = plugins.putIfAbsent(name, plugin);
        if (existing != null) {
            throw new IllegalArgumentException("Plugin already registered: " + name);
        }
    }

    public boolean unregister(String name) {
        Preconditions.requireNotBlank(name, "name");
        Plugin plugin = plugins.get(name);
        if (plugin == null) {
            return false;
        }
        try {
            disable(name);
        } finally {
            plugins.remove(name);
        }
        return true;
    }

    public void disableAll() {
        for (String name : Set.copyOf(enabled)) {
            disable(name);
        }
    }

    public Set<String> getPluginNames() {
        return Set.copyOf(plugins.keySet());
    }

    public void enable(String name) {
        Plugin plugin = require(name);
        if (enabled.add(name)) {
            plugin.onEnable();
        }
    }

    public void disable(String name) {
        Plugin plugin = require(name);
        if (enabled.remove(name)) {
            plugin.onDisable();
        }
    }

    public Optional<Plugin> get(String name) {
        Preconditions.requireNotBlank(name, "name");
        return Optional.ofNullable(plugins.get(name));
    }

    public Plugin require(String name) {
        Preconditions.requireNotBlank(name, "name");
        Plugin plugin = plugins.get(name);
        if (plugin == null) {
            throw new IllegalArgumentException("Unknown plugin: " + name);
        }
        return plugin;
    }

    public Set<String> getEnabledPlugins() {
        return Set.copyOf(enabled);
    }

    public int size() {
        return plugins.size();
    }
}
