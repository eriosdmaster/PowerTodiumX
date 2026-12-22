package dev.powertodiumx.behaviorpack;

import dev.powertodiumx.utilities.PackDescriptor;
import dev.powertodiumx.utilities.PackDiscovery;
import dev.powertodiumx.utilities.Preconditions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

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

    public List<Path> discoverScripts() throws IOException {
        Path scripts = path.resolve("scripts");
        if (Files.notExists(scripts)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(scripts)) {
            return paths.filter(Files::isRegularFile)
                    .filter(candidate -> candidate.getFileName().toString().endsWith(".js"))
                    .sorted()
                    .toList();
        }
    }

    private static BehaviorPack toBehaviorPack(PackDescriptor descriptor) {
        return new BehaviorPack(descriptor.path(), descriptor.manifestJson());
    }
}
