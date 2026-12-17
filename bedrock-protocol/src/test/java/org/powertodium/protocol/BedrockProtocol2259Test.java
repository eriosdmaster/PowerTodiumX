package org.powertodium.protocol;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BedrockProtocol2259Test {
    @Test
    void exposesTheCompleteVersionedPacketRegistry() {
        assertEquals(BedrockProtocol2259.PROTOCOL_VERSION,
                BedrockProtocol2259.codec().getProtocolVersion());
        assertEquals("1.26.70", BedrockProtocol2259.GAME_VERSION);
        var definitions = BedrockProtocol2259.packetDefinitions();
        assertTrue(definitions.size() >= 244,
                "Protocol 2259 must expose all known packet definitions");
        assertTrue(definitions.stream().anyMatch(e -> e.recipient().equals("SERVER")));
        assertTrue(definitions.stream().anyMatch(e -> e.recipient().equals("CLIENT")));
        assertTrue(definitions.stream().anyMatch(e -> e.recipient().equals("BOTH")));
    }

    @Test
    void packetDefinitionIdsAreUniqueAndSorted() {
        var definitions = BedrockProtocol2259.packetDefinitions();
        int previous = -1;
        for (var definition : definitions) {
            assertTrue(definition.id() > previous);
            assertFalse(definition.packetClass().isBlank());
            previous = definition.id();
        }
    }

    @Test
    void registersEveryProtocol2259PacketWithItsOfficialIdAndDirection() {
        Map<Integer, BedrockCodecCatalog.Entry> byId =
                BedrockProtocol2259.packetDefinitions().stream()
                        .collect(Collectors.toMap(BedrockCodecCatalog.Entry::id, entry -> entry));

        assertPacket(byId, 361, "ChatPacket", "BOTH");
        assertPacket(byId, 362, "ServerboundRequestOnlineMusicPlaybackPacket", "SERVER");
        assertPacket(byId, 363, "ClientboundOnlineMusicPlaybackResponsePacket", "CLIENT");
        assertPacket(byId, 364, "PlayerToggleArmorVisibilityRequestPacket", "SERVER");
        assertPacket(byId, 365, "ClientboundMusicPlaybackFailurePacket", "CLIENT");
        assertPacket(byId, 366, "VirtualContainerOpenPacket", "CLIENT");
        assertPacket(byId, 367, "VirtualContainerClosePacket", "BOTH");
    }

    private static void assertPacket(Map<Integer, BedrockCodecCatalog.Entry> byId,
                                     int id, String simpleName, String recipient) {
        var definition = byId.get(id);
        assertNotNull(definition, "Missing packet ID " + id);
        assertTrue(definition.packetClass().endsWith("." + simpleName),
                "Unexpected packet class for ID " + id + ": " + definition.packetClass());
        assertEquals(recipient, definition.recipient(), "Wrong direction for packet ID " + id);
    }
}
