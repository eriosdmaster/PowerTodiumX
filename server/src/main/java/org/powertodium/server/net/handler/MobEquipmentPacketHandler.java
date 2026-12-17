package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.MobEquipmentPacket;
import java.util.Objects;
import java.util.function.Consumer;

/** Dedicated typed handler for the MobEquipmentPacket packet in Bedrock protocol 2259. */
public final class MobEquipmentPacketHandler {
    private final Consumer<MobEquipmentPacket> action;

    public MobEquipmentPacketHandler(Consumer<MobEquipmentPacket> action) {
        this.action = Objects.requireNonNull(action, "action");
    }

    public void handle(MobEquipmentPacket packet) {
        action.accept(Objects.requireNonNull(packet, "packet"));
    }
}
