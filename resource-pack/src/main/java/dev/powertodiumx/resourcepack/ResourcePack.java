package dev.powertodiumx.resourcepack;

import dev.powertodiumx.utilities.PackDescriptor;
import dev.powertodiumx.utilities.PackDiscovery;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public record ResourcePack(Path path, String manifestJson) {
    public ResourcePack {
        path = Preconditions.requireNonNull(path, "path");
        manifestJson = Preconditions.requireNonNull(manifestJson, "manifestJson");
        if (manifestJson.isBlank()) {
            throw new IllegalArgumentException("manifestJson must not be blank");
        }
    }

    public static List<ResourcePack> discover(Path root) throws IOException {
        return PackDiscovery.discover(root).stream()
                .map(ResourcePack::toResourcePack)
                .toList();
    }

    private static ResourcePack toResourcePack(PackDescriptor descriptor) {
        return new ResourcePack(descriptor.path(), descriptor.manifestJson());
    }
}
