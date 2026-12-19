package org.powertodium.server.net.handler;

import org.cloudburstmc.protocol.bedrock.packet.*;
import org.powertodium.server.gameplay.BedrockGameplayPacketAdapter;

/**
 * Typed ingress table for gameplay packets currently backed by the authoritative
 * gameplay adapter. Every packet has its own class; unsupported packet families
 * are not reported as handled.
 */
public final class BedrockGameplayPacketHandlers {
    private final BedrockGameplayPacketAdapter gameplay;

    public BedrockGameplayPacketHandlers(BedrockGameplayPacketAdapter gameplay) {
        this.gameplay = java.util.Objects.requireNonNull(gameplay, "gameplay");
    }

    public boolean dispatch(BedrockPacket packet) {
        if (packet instanceof ChatPacket value) {
            new ChatPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof PlayerAuthInputPacket value) {
            new PlayerAuthInputPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof MovePlayerPacket value) {
            new MovePlayerPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof PlayerActionPacket value) {
            new PlayerActionPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof CommandRequestPacket value) {
            new CommandRequestPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof InventoryTransactionPacket value) {
            new InventoryTransactionPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof InteractPacket value) {
            new InteractPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof MobEquipmentPacket value) {
            new MobEquipmentPacketHandler(gameplay::handle).handle(value); return true;
        }
        if (packet instanceof PlayerHotbarPacket value) {
            new PlayerHotbarPacketHandler(gameplay::handle).handle(value); return true;
        }
        return false;
    }
}
