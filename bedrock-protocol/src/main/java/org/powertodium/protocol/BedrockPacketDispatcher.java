package org.powertodium.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dependency-free typed dispatcher. The protocol module deliberately does not
 * depend on the concrete Bedrock codec; callers provide decoded packet types.
 */
public final class BedrockPacketDispatcher {
    @FunctionalInterface
    public interface Handler<T> {
        void handle(T packet) throws Exception;
    }

    private final Map<Class<?>, Handler<?>> handlers = new LinkedHashMap<>();
    private final Consumer<Object> unhandled;

    public BedrockPacketDispatcher(Consumer<Object> unhandled) {
        this.unhandled = Objects.requireNonNull(unhandled, "unhandled");
    }

    public synchronized <T> void register(Class<T> type, Handler<T> handler) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(handler, "handler");
        if (handlers.putIfAbsent(type, handler) != null) {
            throw new IllegalStateException("A packet handler is already registered for " + type.getName());
        }
    }

    public void dispatch(Object packet) throws Exception {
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
    private static <T> void invoke(Handler<?> raw, Object packet) throws Exception {
        ((Handler<T>) raw).handle((T) packet);
    }

    public synchronized int registeredPacketTypes() {
        return handlers.size();
    }
}
