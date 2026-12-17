package org.powertodium.server.ui;

import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUICloseScreenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUIShowScreenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataStorePacket;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DataDrivenUiManagerTest {
    @Test void opensScreenUpdatesTypedVariablesAndCloses() {
        UUID player = UUID.randomUUID();
        List<Object> sent = new ArrayList<>();
        DataDrivenUiManager manager = new DataDrivenUiManager((id, packet) -> { assertEquals(player, id); sent.add(packet); });
        assertTrue(manager.open(player, "server_form:shop", 42, 3, Map.of("title", "Shop", "enabled", true, "balance", 12.5)));
        assertInstanceOf(ClientboundDataDrivenUIShowScreenPacket.class, sent.get(0));
        assertEquals(4, sent.size());
        for (int i = 1; i < 4; i++) {
            ClientboundDataStorePacket update = assertInstanceOf(ClientboundDataStorePacket.class, sent.get(i));
            assertEquals(1, update.getUpdates().size());
        }
        assertTrue(manager.set(player, "balance", 20));
        assertFalse(manager.set(player, "unsupported", List.of("not", "serializable")));
        assertTrue(manager.close(player));
        assertInstanceOf(ClientboundDataDrivenUICloseScreenPacket.class, sent.get(sent.size() - 1));
        assertFalse(manager.isOpen(player));
    }
    @Test void validatesScreenIdsAndFormIds() {
        DataDrivenUiManager manager = new DataDrivenUiManager((player, packet) -> {});
        assertFalse(manager.open(UUID.randomUUID(), "../invalid", 1, 0, Map.of()));
        assertFalse(manager.open(UUID.randomUUID(), "valid:screen", -1, 0, Map.of()));
    }
}
