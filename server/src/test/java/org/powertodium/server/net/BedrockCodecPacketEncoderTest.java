package org.powertodium.server.net;

import org.powertodium.protocol.BedrockCodecPacketEncoder;

import org.cloudburstmc.protocol.bedrock.packet.RequestChunkRadiusPacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class BedrockCodecPacketEncoderTest {
    @Test
    void refusesToEncodeServerboundPacketsAsClientboundTraffic() {
        assertThrows(IllegalArgumentException.class,
                () -> BedrockCodecPacketEncoder.encode(new RequestChunkRadiusPacket()));
    }
}
