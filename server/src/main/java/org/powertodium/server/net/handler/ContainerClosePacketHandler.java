package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ContainerClosePacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ContainerClosePacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ContainerClosePacketHandler {
    private final Consumer<ContainerClosePacket> action;

    public ContainerClosePacketHandler(Consumer<ContainerClosePacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ContainerClosePacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
