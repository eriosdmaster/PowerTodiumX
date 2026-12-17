package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.PlayerHotbarPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the PlayerHotbarPacket packet in Bedrock protocol 2259. */
public final class PlayerHotbarPacketHandler {
    private final Consumer<PlayerHotbarPacket> action;

    public PlayerHotbarPacketHandler(Consumer<PlayerHotbarPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(PlayerHotbarPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
