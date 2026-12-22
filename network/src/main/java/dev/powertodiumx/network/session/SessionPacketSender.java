package dev.powertodiumx.network.session;

import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.security.PublicKey;

public interface SessionPacketSender {
    void send(BedrockPacket packet);

    default void compression(PacketCompressionAlgorithm algorithm, int threshold) {
    }

    default void validateIdentity(PublicKey publicKey, String xuid) {
    }

    default void close() {
    }
}
