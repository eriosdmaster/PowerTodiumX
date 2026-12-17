package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.RequestChunkRadiusPacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for RequestChunkRadiusPacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class RequestChunkRadiusPacketHandler {
    private final Consumer<RequestChunkRadiusPacket> action;

    public RequestChunkRadiusPacketHandler(Consumer<RequestChunkRadiusPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(RequestChunkRadiusPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
