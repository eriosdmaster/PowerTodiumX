package dev.powertodiumx.resourcepack;

import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

@FunctionalInterface
public interface ResourcePackSender {
    void send(BedrockPacket packet);
}
