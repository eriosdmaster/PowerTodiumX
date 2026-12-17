package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.MovePlayerPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the MovePlayerPacket packet in Bedrock protocol 2259. */
public final class MovePlayerPacketHandler {
    private final Consumer<MovePlayerPacket> action;

    public MovePlayerPacketHandler(Consumer<MovePlayerPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(MovePlayerPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
