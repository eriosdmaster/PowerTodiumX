package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerClosePacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for VirtualContainerClosePacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class VirtualContainerClosePacketHandler {
    private final Consumer<VirtualContainerClosePacket> action;

    public VirtualContainerClosePacketHandler(Consumer<VirtualContainerClosePacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(VirtualContainerClosePacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
