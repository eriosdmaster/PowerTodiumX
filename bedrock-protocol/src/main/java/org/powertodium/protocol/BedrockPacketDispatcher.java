package org.powertodium.protocol;

import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Typed dispatch layer for the complete packet set decoded by the selected
 * Cloudburst/PowerNukkitX Bedrock codec. The codec owns wire serialization;
 * this class routes decoded packet objects to server subsystems.
 */
public final class BedrockPacketDispatcher {
    @FunctionalInterface
    public interface Handler<T extends BedrockPacket> {
        void handle(T packet) throws Exception;
    }

    private final Map<Class<?>, Handler<?>> handlers = new LinkedHashMap<>();
    private final Consumer<BedrockPacket> unhandled;

    public BedrockPacketDispatcher(Consumer<BedrockPacket> unhandled) {
        this.unhandled = Objects.requireNonNull(unhandled, "unhandled");
    }

    public synchronized <T extends BedrockPacket> void register(Class<T> type, Handler<T> handler) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(handler, "handler");
        if (handlers.putIfAbsent(type, handler) != null) {
            throw new IllegalStateException("A packet handler is already registered for " + type.getName());
        }
    }

    public void dispatch(BedrockPacket packet) throws Exception {
        Objects.requireNonNull(packet, "packet");
        Handler<?> handler;
        synchronized (this) {
            handler = handlers.get(packet.getClass());
        }
        if (handler == null) {
            unhandled.accept(packet);
            return;
        }
        invoke(handler, packet);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BedrockPacket> void invoke(Handler<?> raw, BedrockPacket packet) throws Exception {
        ((Handler<T>) raw).handle((T) packet);
    }

    public synchronized int registeredPacketTypes() {
        return handlers.size();
    }
}
