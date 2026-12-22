package dev.powertodiumx.utilities;

import java.nio.file.Path;

public record PackDescriptor(Path path, String manifestJson) {
    public PackDescriptor {
        path = Preconditions.requireNonNull(path, "path");
        manifestJson = Preconditions.requireNonNull(manifestJson, "manifestJson");
        if (manifestJson.isBlank()) {
            throw new IllegalArgumentException("manifestJson must not be blank");
        }
    }
}
