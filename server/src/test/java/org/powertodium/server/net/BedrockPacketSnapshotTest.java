package org.powertodium.server.net;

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
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put("changed", true));
    }
}
