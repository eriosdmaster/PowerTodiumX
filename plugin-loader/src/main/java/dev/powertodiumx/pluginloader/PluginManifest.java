package dev.powertodiumx.pluginloader;

import dev.powertodiumx.utilities.Preconditions;

import java.nio.file.Path;
import java.util.List;

public record PluginManifest(
        String name,
        String version,
        String mainClass,
        String apiVersion,
        List<String> depends,
        Path directory,
        Path jar) {
    public PluginManifest {
        Preconditions.requireNotBlank(name, "name");
        Preconditions.requireNotBlank(version, "version");
        Preconditions.requireNotBlank(mainClass, "mainClass");
        Preconditions.requireNotBlank(apiVersion, "apiVersion");
        Preconditions.requireNonNull(depends, "depends");
        depends = List.copyOf(depends);
        Preconditions.requireNonNull(directory, "directory");
        Preconditions.requireNonNull(jar, "jar");
    }
}
