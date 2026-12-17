package org.powertodium.server.ui;

import org.cloudburstmc.protocol.bedrock.data.ddui.DataStoreChange;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStorePropertyType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUICloseScreenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUIShowScreenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataStorePacket;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundDataStorePacket;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStoreUpdate;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public final class DataDrivenUiManager {
    private record Screen(String screenId, int formId, int dataInstanceId, Map<String, Integer> updateCounts) {}
    private final BiConsumer<UUID, BedrockPacket> sender;
    private final Map<UUID, Screen> screens = new ConcurrentHashMap<>();

    public DataDrivenUiManager(BiConsumer<UUID, BedrockPacket> sender) {
        this.sender = sender == null ? (player, packet) -> {} : sender;
    }

    public boolean open(UUID player, String screenId, int formId, int dataInstanceId, Map<String, ?> initialValues) {
        if (player == null || screenId == null || !screenId.matches("[a-zA-Z0-9_.:/-]{1,256}") || screenId.contains("..") || formId < 0 || dataInstanceId < 0) return false;
        Screen screen = new Screen(screenId, formId, dataInstanceId, new ConcurrentHashMap<>());
        screens.put(player, screen);
        ClientboundDataDrivenUIShowScreenPacket show = new ClientboundDataDrivenUIShowScreenPacket();
        show.setScreenId(screenId);
        show.setFormId(formId);
        show.setDataInstanceId(dataInstanceId);
        sender.accept(player, show);
        if (initialValues != null) {
            for (var entry : initialValues.entrySet()) {
                if (!set(player, entry.getKey(), entry.getValue())) {
                    close(player);
                    return false;
                }
            }
        }
        return true;
    }

    public boolean set(UUID player, String variableName, Object value) {
        Screen screen = screens.get(player);
        if (screen == null || variableName == null || variableName.isBlank() || variableName.length() > 2000) return false;
        DataStorePropertyType type;
        Object normalized;
        if (value instanceof Boolean bool) {
            type = DataStorePropertyType.BOOLEAN;
            normalized = bool;
        } else if (value instanceof Number number && Double.isFinite(number.doubleValue())) {
            type = DataStorePropertyType.DOUBLE;
            normalized = number.doubleValue();
        } else if (value instanceof String string && string.length() <= 32767) {
            type = DataStorePropertyType.STRING;
            normalized = string;
        } else return false;
        int count = screen.updateCounts().merge(variableName, 1, Integer::sum);
        DataStoreChange change = new DataStoreChange();
        change.setVariableName(variableName);
        change.setUpdateCount(count);
        change.setType(type);
        change.setNewValue(normalized);
        ClientboundDataStorePacket packet = new ClientboundDataStorePacket();
        packet.getUpdates().add(change);
        sender.accept(player, packet);
        return true;
    }

    public boolean close(UUID player) {
        Screen screen = screens.remove(player);
        if (screen == null) return false;
        ClientboundDataDrivenUICloseScreenPacket packet = new ClientboundDataDrivenUICloseScreenPacket();
        packet.setFormId(screen.formId());
        sender.accept(player, packet);
        return true;
    }

    public boolean closeFromClient(UUID player, int formId) {
        Screen screen = screens.get(player);
        return screen != null && screen.formId() == formId && screens.remove(player, screen);
    }

    public DataStoreUpdate clientUpdate(UUID player, ServerboundDataStorePacket packet) {
        return screens.containsKey(player) && packet != null ? packet.getUpdate() : null;
    }

    public boolean isOpen(UUID player) { return screens.containsKey(player); }
}
