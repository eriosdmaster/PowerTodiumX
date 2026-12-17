package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.PlayerAuthInputPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the PlayerAuthInputPacket packet in Bedrock protocol 2259. */
public final class PlayerAuthInputPacketHandler {
    private final Consumer<PlayerAuthInputPacket> action;

    public PlayerAuthInputPacketHandler(Consumer<PlayerAuthInputPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(PlayerAuthInputPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
