package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.PlayerToggleArmorVisibilityRequestPacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for PlayerToggleArmorVisibilityRequestPacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class PlayerToggleArmorVisibilityRequestPacketHandler {
    private final Consumer<PlayerToggleArmorVisibilityRequestPacket> action;

    public PlayerToggleArmorVisibilityRequestPacketHandler(Consumer<PlayerToggleArmorVisibilityRequestPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(PlayerToggleArmorVisibilityRequestPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
