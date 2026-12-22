package dev.powertodiumx.resourcepack;

import java.util.List;
import java.util.UUID;

public record ResourcePackMetadata(UUID id, String version, long size, List<String> dependencies) {
    public ResourcePackMetadata {
        dependencies = List.copyOf(dependencies);
    }
}
