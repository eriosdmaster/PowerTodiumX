package dev.powertodiumx.world;

import java.io.IOException;

public interface WorldStorage {
    void save(World world) throws IOException;

    World load(String name) throws IOException;
}
