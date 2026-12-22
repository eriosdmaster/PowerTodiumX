package dev.powertodiumx.bedrockcodec;

import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.VirtualContainerClosePacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedrockPacketCodecTest {
    private final BedrockPacketCodec codec = new BedrockPacketCodec(Bedrock_v2259.CODEC);

    @Test
    void roundTripsRequestNetworkSettings() {
        RequestNetworkSettingsPacket packet = new RequestNetworkSettingsPacket();
        packet.setProtocolVersion(2259);

        byte[] encoded = codec.encode(packet);
        try (BedrockPacketFrame frame = codec.decode(encoded)) {
            RequestNetworkSettingsPacket decoded = (RequestNetworkSettingsPacket) frame.packet();
            assertEquals(193, frame.packetId());
            assertEquals(2259, decoded.getProtocolVersion());
        }
    }

    @Test
    void roundTripsNewVirtualContainerPacket() {
        VirtualContainerClosePacket packet = new VirtualContainerClosePacket();
        packet.setSessionId(0x0102030405060708L);
        packet.setKind(VirtualContainerClosePacket.Kind.CLOSED);
        packet.setCause(VirtualContainerClosePacket.Cause.USER_CLOSED);

        byte[] encoded = codec.encode(packet);
        try (BedrockPacketFrame frame = codec.decode(encoded)) {
            VirtualContainerClosePacket decoded = (VirtualContainerClosePacket) frame.packet();
            assertEquals(367, frame.packetId());
            assertEquals(packet.getSessionId(), decoded.getSessionId());
            assertEquals(packet.getKind(), decoded.getKind());
            assertEquals(packet.getCause(), decoded.getCause());
        }
    }

    @Test
    void readsAllRegisteredPacketIds() {
        assertEquals(250, codec.packetIds().size());
        assertTrue(codec.supports(1));
        assertTrue(codec.supports(361));
        assertTrue(codec.supports(367));
    }

    @Test
    void rejectsTrailingBytes() {
        PlayStatusPacket packet = new PlayStatusPacket();
        packet.setStatus(PlayStatusPacket.Status.PLAYER_SPAWN);
        byte[] encoded = codec.encode(packet);
        byte[] withTrailingByte = java.util.Arrays.copyOf(encoded, encoded.length + 1);

        assertThrows(IllegalArgumentException.class, () -> codec.decode(withTrailingByte));
    }
}
