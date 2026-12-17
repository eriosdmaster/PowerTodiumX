package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Dedicated protocol-2259 handler for ItemStackRequestPacket.
 * The transport supplies the session-bound action; this class keeps the packet
 * type isolated and prevents unrelated packet families sharing a dispatch branch.
 */
public final class ItemStackRequestPacketHandler {
    private final Consumer<ItemStackRequestPacket> action;

    public ItemStackRequestPacketHandler(Consumer<ItemStackRequestPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(ItemStackRequestPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
