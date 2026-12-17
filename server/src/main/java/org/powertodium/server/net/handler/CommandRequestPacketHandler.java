package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.CommandRequestPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the CommandRequestPacket packet in Bedrock protocol 2259. */
public final class CommandRequestPacketHandler {
    private final Consumer<CommandRequestPacket> action;

    public CommandRequestPacketHandler(Consumer<CommandRequestPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(CommandRequestPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
