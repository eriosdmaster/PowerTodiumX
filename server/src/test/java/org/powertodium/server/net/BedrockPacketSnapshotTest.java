package org.powertodium.server.net;

import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BedrockPacketSnapshotTest {
    static final class SamplePacket extends BedrockPacket {
        public String getMessage() { return "hello"; }
        public List<String> getValues() { return List.of("a", "b"); }
        public Object getMutableInternalState() { return new Object(); }
    }

    @Test
    void capturesPacketFieldsWithoutExposingMutableObjects() {
        Map<String, Object> snapshot = BedrockPacketSnapshot.capture(new SamplePacket());
        assertEquals(SamplePacket.class.getName(), snapshot.get("class"));
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) snapshot.get("fields");
        assertEquals("hello", fields.get("message"));
        assertEquals(List.of("a", "b"), fields.get("values"));
        assertFalse(fields.containsKey("mutableInternalState"));
    }
}
