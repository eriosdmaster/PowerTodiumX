package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ServerboundRequestOnlineMusicPlaybackPacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ServerboundRequestOnlineMusicPlaybackPacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ServerboundRequestOnlineMusicPlaybackPacketHandler {
    private final Consumer<ServerboundRequestOnlineMusicPlaybackPacket> action;

    public ServerboundRequestOnlineMusicPlaybackPacketHandler(Consumer<ServerboundRequestOnlineMusicPlaybackPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ServerboundRequestOnlineMusicPlaybackPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
