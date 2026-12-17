package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockPacketDefinition;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Registers every packet class from the selected codec and supports typed
 * per-packet handlers. Explicit handlers override the codec-wide fallback.
 */
public final class BedrockCodecPacketRouter {
    @FunctionalInterface
    public interface Handler<T extends BedrockPacket> {
        void handle(T packet) throws Exception;
    }

    private final Map<Class<?>, Handler<?>> handlers = new HashMap<>();
    private final Consumer<Object> unregistered;
    private final int definitionCount;
    private final int packetClassCount;

    public BedrockCodecPacketRouter(BedrockCodec codec, Consumer<BedrockPacket> fallback,
                                    Consumer<Object> unregistered) {
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(fallback, "fallback");
        this.unregistered = Objects.requireNonNull(unregistered, "unregistered");
        List<BedrockCodecCatalog.Entry> definitions = BedrockCodecCatalog.inspect(codec);
        Set<Class<?>> registered = new HashSet<>();
        for (BedrockCodecCatalog.Entry entry : definitions) {
            BedrockPacketDefinition<?> definition = codec.getPacketDefinition(entry.id());
            if (definition == null) throw new IllegalStateException(
                    "Codec definition disappeared for packet id " + entry.id());
            BedrockPacket sample = (BedrockPacket) definition.getFactory().get();
            if (registered.add(sample.getClass())) registerFallback(sample.getClass(), fallback);
        }
        this.definitionCount = definitions.size();
        this.packetClassCount = registered.size();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void registerFallback(Class<?> type, Consumer<BedrockPacket> fallback) {
        handlers.put(type, packet -> fallback.accept((BedrockPacket) packet));
    }

    /** An explicit typed handler replaces the codec-wide fallback for this packet class. */
    public synchronized <T extends BedrockPacket> void register(Class<T> type, Handler<T> handler) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(handler, "handler");
        handlers.put(type, handler);
    }

    public void dispatch(BedrockPacket packet) throws Exception {
        Objects.requireNonNull(packet, "packet");
        Handler<?> handler;
        synchronized (this) { handler = handlers.get(packet.getClass()); }
        if (handler == null) {
            unregistered.accept(packet);
            return;
        }
        invoke(handler, packet);
    }

    @SuppressWarnings("unchecked")
    private static <T extends BedrockPacket> void invoke(Handler<?> handler, BedrockPacket packet) throws Exception {
        ((Handler<T>) handler).handle((T) packet);
    }

    public int definitionCount() { return definitionCount; }
    public int packetClassCount() { return packetClassCount; }
}
