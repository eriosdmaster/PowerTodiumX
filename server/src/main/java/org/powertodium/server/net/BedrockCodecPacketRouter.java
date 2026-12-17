package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockPacketDefinition;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.powertodium.protocol.BedrockPacketDispatcher;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Builds a typed dispatch route for every packet class registered by the selected
 * Bedrock codec. This is protocol-wide ingress coverage, not a claim that every
 * packet already has gameplay semantics.
 */
public final class BedrockCodecPacketRouter {
    private final BedrockPacketDispatcher dispatcher;
    private final int definitionCount;
    private final int packetClassCount;

    public BedrockCodecPacketRouter(BedrockCodec codec, Consumer<BedrockPacket> handler,
                                    Consumer<Object> unregistered) {
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(unregistered, "unregistered");
        this.dispatcher = new BedrockPacketDispatcher(unregistered);
        List<BedrockCodecCatalog.Entry> definitions = BedrockCodecCatalog.inspect(codec);
        Set<Class<?>> registered = new HashSet<>();
        for (BedrockCodecCatalog.Entry entry : definitions) {
            BedrockPacketDefinition<?> definition = codec.getPacketDefinition(entry.id());
            if (definition == null) {
                throw new IllegalStateException("Codec definition disappeared for packet id " + entry.id());
            }
            BedrockPacket sample = (BedrockPacket) definition.getFactory().get();
            if (registered.add(sample.getClass())) {
                register(sample.getClass(), handler);
            }
        }
        this.definitionCount = definitions.size();
        this.packetClassCount = registered.size();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void register(Class<?> packetClass, Consumer<BedrockPacket> handler) {
        dispatcher.register((Class) packetClass, packet -> handler.accept((BedrockPacket) packet));
    }

    public void dispatch(BedrockPacket packet) throws Exception {
        dispatcher.dispatch(packet);
    }

    /** Number of packet IDs/definitions exposed by the codec, including both directions. */
    public int definitionCount() {
        return definitionCount;
    }

    /** Number of distinct Java packet classes registered with the typed dispatcher. */
    public int packetClassCount() {
        return packetClassCount;
    }
}
