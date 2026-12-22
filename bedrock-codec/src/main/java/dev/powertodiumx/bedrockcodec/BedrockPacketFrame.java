package dev.powertodiumx.bedrockcodec;

import dev.powertodiumx.utilities.Preconditions;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import io.netty.util.ReferenceCounted;

public record BedrockPacketFrame(int packetId, int senderSubClientId, int targetSubClientId, BedrockPacket packet) implements AutoCloseable {
    public BedrockPacketFrame {
        if (packetId < 0 || packetId > 0x3ff) {
            throw new IllegalArgumentException("packetId must fit in 10 bits");
        }
        if (senderSubClientId < 0 || senderSubClientId > 3 || targetSubClientId < 0 || targetSubClientId > 3) {
            throw new IllegalArgumentException("sub-client IDs must fit in 2 bits");
        }
        Preconditions.requireNonNull(packet, "packet");
    }

    @Override
    public void close() {
        if (packet instanceof ReferenceCounted referenceCounted && referenceCounted.refCnt() > 0) {
            referenceCounted.release();
        }
    }
}
