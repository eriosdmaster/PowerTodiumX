package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the InventoryTransactionPacket packet in Bedrock protocol 2259. */
public final class InventoryTransactionPacketHandler {
    private final Consumer<InventoryTransactionPacket> action;

    public InventoryTransactionPacketHandler(Consumer<InventoryTransactionPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(InventoryTransactionPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
