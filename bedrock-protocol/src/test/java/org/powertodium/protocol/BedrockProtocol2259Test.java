package org.powertodium.protocol;

import org.junit.jupiter.api.Test;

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
}
