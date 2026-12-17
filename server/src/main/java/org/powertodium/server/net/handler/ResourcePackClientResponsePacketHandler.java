package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ResourcePackClientResponsePacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ResourcePackClientResponsePacketHandler {
    private final Consumer<ResourcePackClientResponsePacket> action;

    public ResourcePackClientResponsePacketHandler(Consumer<ResourcePackClientResponsePacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ResourcePackClientResponsePacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
