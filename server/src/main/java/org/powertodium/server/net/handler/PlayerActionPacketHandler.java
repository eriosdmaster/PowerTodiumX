package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.PlayerActionPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the PlayerActionPacket packet in Bedrock protocol 2259. */
public final class PlayerActionPacketHandler {
    private final Consumer<PlayerActionPacket> action;

    public PlayerActionPacketHandler(Consumer<PlayerActionPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(PlayerActionPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
