package org.powertodium.server.net;

import org.powertodium.protocol.BedrockPacketSnapshot;

import org.powertodium.protocol.BedrockPacketSnapshot;

import org.cloudburstmc.protocol.bedrock.packet.ModalFormResponsePacket;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BedrockPacketSnapshotTest {
    @Test
    void capturesDecodedPacketClassAndFieldsWithoutExposingMutableObjects() {
        Map<String, Object> snapshot = BedrockPacketSnapshot.capture(new ModalFormResponsePacket());
        assertEquals(ModalFormResponsePacket.class.getName(), snapshot.get("class"));
        assertInstanceOf(Map.class, snapshot.get("fields"));
        Map<?, ?> fields = (Map<?, ?>) snapshot.get("fields");
        assertFalse(fields.isEmpty(), "Snapshot must read packet getters, not just return the packet class");
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put("changed", true));
        assertThrows(UnsupportedOperationException.class, () -> ((Map<Object, Object>) fields).put("changed", true));
    }
}
