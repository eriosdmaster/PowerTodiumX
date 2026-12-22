package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.network.Session;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

@FunctionalInterface
public interface BedrockPacketHandler {
    void handle(Session session, BedrockPacket packet, boolean reliable);
}
