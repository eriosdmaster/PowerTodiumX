package dev.powertodiumx.bedrockprotocol;

import dev.powertodiumx.bedrockcodec.BedrockPacketFrame;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedrockProtocol2259Test {
    @Test
    void exposesProtocolMetadataAndCompletePacketRegistry() {
        BedrockProtocol2259 protocol = new BedrockProtocol2259();

        assertEquals(2259, protocol.getProtocolVersion());
        assertEquals("1.26.70", protocol.getMinecraftVersion());
        assertTrue(protocol.supportsMinecraftVersion("1.26.70"));
        assertTrue(protocol.supportsMinecraftVersion("1.26.71"));
        assertEquals(250, protocol.getPacketIds().size());
        assertTrue(protocol.supportsPacket(361));
        assertTrue(protocol.supportsPacket(367));
    }

    @Test
    void coversEveryOfficialProtocol2259PacketId() throws Exception {
        InputStream resource = getClass().getResourceAsStream("/protocol-2259-official-packets.txt");
        Set<Integer> officialIds;
        try (resource; BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            officialIds = reader.lines().map(Integer::parseInt).collect(Collectors.toSet());
        }
        assertEquals(244, officialIds.size());
        BedrockProtocol2259 protocol = new BedrockProtocol2259();
        Set<Integer> missing = officialIds.stream().filter(id -> !protocol.supportsPacket(id)
                || protocol.getPacketDefinition(id).getSerializer() == null
                || protocol.getPacketDefinition(id).getFactory().get() == null).collect(Collectors.toSet());
        assertEquals(Set.of(), missing, "Missing official packet IDs or serializers");
    }

    @Test
    void encodesAndDecodesThroughPublicApi() {
        BedrockProtocol2259 protocol = new BedrockProtocol2259();
        RequestNetworkSettingsPacket packet = new RequestNetworkSettingsPacket();
        packet.setProtocolVersion(2259);

        byte[] encoded = protocol.encode(packet);
        try (BedrockPacketFrame frame = protocol.decode(encoded)) {
            assertEquals(193, frame.packetId());
            assertEquals(2259, ((RequestNetworkSettingsPacket) frame.packet()).getProtocolVersion());
        }
    }

    @Test
    void rejectsAnotherProtocolCodec() {
        assertThrows(IllegalArgumentException.class, () -> new BedrockProtocol2259(
                org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225.CODEC));
    }
}
