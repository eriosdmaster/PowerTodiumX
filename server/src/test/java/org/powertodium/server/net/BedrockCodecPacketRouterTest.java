package org.powertodium.server.net;

import org.powertodium.protocol.BedrockCodecPacketRouter;

import org.powertodium.protocol.BedrockCodecPacketRouter;

import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class BedrockCodecPacketRouterTest {
    @Test
    void registersAndDispatchesEveryPacketClassFromProtocol2259() throws Exception {
        var codec = Bedrock_v2259.CODEC;
        var routed = new AtomicInteger();
        var unregistered = new AtomicInteger();
        var router = new BedrockCodecPacketRouter(codec, packet -> routed.incrementAndGet(),
                packet -> unregistered.incrementAndGet());

        var entries = BedrockCodecCatalog.inspect(codec);
        assertTrue(entries.size() >= 244,
                "Protocol 2259 must expose at least the 244 known packet definitions");
        assertEquals(entries.size(), router.definitionCount(),
                "Router definition count must match the live codec registry");
        for (var entry : entries) {
            var definition = codec.getPacketDefinition(entry.id());
            assertNotNull(definition, "Missing codec definition for packet id " + entry.id());
            BedrockPacket packet = (BedrockPacket) definition.getFactory().get();
            router.dispatch(packet);
        }

        assertEquals(entries.size(), routed.get(),
                "Every codec packet definition must resolve to a registered packet-class route");
        assertEquals(0, unregistered.get());
        assertTrue(router.packetClassCount() > 200);
    }
}
