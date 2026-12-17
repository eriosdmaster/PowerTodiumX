package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ModalFormResponsePacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ModalFormResponsePacketHandler {
    private final Consumer<ModalFormResponsePacket> action;

    public ModalFormResponsePacketHandler(Consumer<ModalFormResponsePacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ModalFormResponsePacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
