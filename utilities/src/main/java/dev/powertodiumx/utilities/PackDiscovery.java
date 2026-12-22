package dev.powertodiumx.utilities;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public final class PackDiscovery {
    private PackDiscovery() {
    }

    public static List<PackDescriptor> discover(Path root) throws IOException {
        Preconditions.requireNonNull(root, "root");
        if (Files.notExists(root)) {
            return List.of();
        }
        if (!Files.isDirectory(root)) {
            throw new IOException("Pack root is not a directory: " + root);
        }
        List<Path> manifests;
        try (Stream<Path> paths = Files.list(root)) {
            manifests = paths.filter(Files::isDirectory)
                    .map(directory -> directory.resolve("manifest.json"))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        }
        List<PackDescriptor> descriptors = new ArrayList<>();
        for (Path manifest : manifests) {
            descriptors.add(readDescriptor(manifest));
        }
        return List.copyOf(descriptors);
    }

    private static PackDescriptor readDescriptor(Path manifest) throws IOException {
        String json = Files.readString(manifest);
        if (json.isBlank()) {
            throw new IOException("Manifest is blank: " + manifest);
        }
        return new PackDescriptor(manifest.getParent(), json);
    }
}
