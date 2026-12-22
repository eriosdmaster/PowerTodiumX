package dev.powertodiumx.pluginapi;

public interface Plugin {
    String getName();

    default void onEnable() {
    }

    default void onDisable() {
    }
}
