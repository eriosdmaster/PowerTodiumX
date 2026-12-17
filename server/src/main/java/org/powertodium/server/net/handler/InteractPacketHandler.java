package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.InteractPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the InteractPacket packet in Bedrock protocol 2259. */
public final class InteractPacketHandler {
    private final Consumer<InteractPacket> action;

    public InteractPacketHandler(Consumer<InteractPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(InteractPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
