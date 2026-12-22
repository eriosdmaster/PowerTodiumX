package dev.powertodiumx.behaviorpack;

import dev.powertodiumx.utilities.PackDescriptor;
import dev.powertodiumx.utilities.PackDiscovery;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public record BehaviorPack(Path path, String manifestJson) {
    public BehaviorPack {
        path = Preconditions.requireNonNull(path, "path");
        manifestJson = Preconditions.requireNonNull(manifestJson, "manifestJson");
        if (manifestJson.isBlank()) {
            throw new IllegalArgumentException("manifestJson must not be blank");
        }
    }

    public static List<BehaviorPack> discover(Path root) throws IOException {
        return PackDiscovery.discover(root).stream()
                .map(BehaviorPack::toBehaviorPack)
                .toList();
    }

    private static BehaviorPack toBehaviorPack(PackDescriptor descriptor) {
        return new BehaviorPack(descriptor.path(), descriptor.manifestJson());
    }
}
