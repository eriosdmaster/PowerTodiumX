package dev.powertodiumx.phpruntime;

import java.nio.file.Path;
import java.util.List;

public record PhpPluginManifest(
        String name,
        String version,
        String api,
        List<String> depends,
        Path directory,
        Path mainFile,
        String className) {
    public PhpPluginManifest {
        depends = List.copyOf(depends);
    }
}
