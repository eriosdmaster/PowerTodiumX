package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PacketRouter {
    private final Map<Integer, PacketHandler> handlers = new ConcurrentHashMap<>();

    public void register(int packetId, PacketHandler handler) {
        Preconditions.requireNonNull(handler, "handler");
        PacketHandler existing = handlers.putIfAbsent(packetId, handler);
        if (existing != null) {
            throw new IllegalArgumentException("Packet handler already registered: " + packetId);
        }
    }

    public void route(int packetId, PacketReader reader) {
        Preconditions.requireNonNull(reader, "reader");
        PacketHandler handler = handlers.get(packetId);
        if (handler == null) {
            throw new IllegalArgumentException("Unknown packet id: " + packetId);
        }
        handler.handle(reader);
    }

    public boolean unregister(int packetId) {
        return handlers.remove(packetId) != null;
    }

    public int size() {
        return handlers.size();
    }
}
