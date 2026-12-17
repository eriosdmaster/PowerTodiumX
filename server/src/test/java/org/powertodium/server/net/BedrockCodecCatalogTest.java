package org.powertodium.server.net;

import org.powertodium.protocol.BedrockCodecCatalog;

import org.powertodium.protocol.BedrockCodecCatalog;

import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BedrockCodecCatalogTest {
    @Test
    void enumeratesTheVersionedCodecRegistryWithoutDuplicateIds() {
        var codec = Bedrock_v2259.CODEC;
        var entries = BedrockCodecCatalog.inspect(codec);

        assertEquals(2259, codec.getProtocolVersion());
        assertTrue(entries.size() >= 200,
                "The 1.26.70 codec should expose the full packet registry");
        Set<Integer> ids = new HashSet<>();
        for (var entry : entries) {
            assertTrue(ids.add(entry.id()), "Duplicate packet ID " + entry.id());
            assertNotNull(entry.packetClass());
            assertFalse(entry.packetClass().isBlank());
            assertNotNull(entry.recipient());
        }
    }

    @Test
    void reportsBothDirectionsAndSharedPackets() {
        var entries = BedrockCodecCatalog.inspect(Bedrock_v2259.CODEC);

        assertTrue(BedrockCodecCatalog.countForRecipient(entries, "CLIENT") > 0);
        assertTrue(BedrockCodecCatalog.countForRecipient(entries, "SERVER") > 0);
        assertTrue(BedrockCodecCatalog.countForRecipient(entries, "BOTH") > 0);
    }
}
