package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ChatPacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ChatPacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ChatPacketHandler {
    private final Consumer<ChatPacket> action;

    public ChatPacketHandler(Consumer<ChatPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ChatPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
