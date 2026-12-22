package dev.powertodiumx.network;

@FunctionalInterface
public interface PacketHandler {
    void handle(PacketReader reader);
}
