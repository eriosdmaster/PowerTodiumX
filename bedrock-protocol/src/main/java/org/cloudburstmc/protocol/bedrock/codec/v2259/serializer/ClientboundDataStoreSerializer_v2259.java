package org.cloudburstmc.protocol.bedrock.codec.v2259.serializer;

import io.netty.buffer.ByteBuf;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper;
import org.cloudburstmc.protocol.bedrock.codec.v898.serializer.ClientboundDataStoreSerializer_v898;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStoreChange;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStorePropertyType;
import org.cloudburstmc.protocol.bedrock.data.ddui.DataStoreRemoval;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataStorePacket;
import org.cloudburstmc.protocol.common.util.VarInts;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClientboundDataStoreSerializer_v2259 extends ClientboundDataStoreSerializer_v898 {
    public static final ClientboundDataStoreSerializer_v2259 INSTANCE = new ClientboundDataStoreSerializer_v2259();

    private static final int MAX_VARIABLE_NAME_LENGTH = 2000;

    @Override
    protected void writeDataStoreChange(ByteBuf buffer, BedrockCodecHelper helper, DataStoreChange change) {
        helper.writeString(buffer, change.getVariableName());
        buffer.writeIntLE(change.getUpdateCount());
        VarInts.writeUnsignedInt(buffer, change.getType().ordinal());
        switch (change.getType()) {
            case DOUBLE:
                buffer.writeDoubleLE((double) change.getNewValue());
                break;
            case BOOLEAN:
                buffer.writeBoolean((boolean) change.getNewValue());
                break;
            case STRING:
                helper.writeString(buffer, (String) change.getNewValue());
                break;
        }
    }

    @Override
    protected DataStoreChange readDataStoreChange(ByteBuf buffer, BedrockCodecHelper helper) {
        final DataStoreChange change = new DataStoreChange();
        change.setVariableName(helper.readStringMaxLen(buffer, MAX_VARIABLE_NAME_LENGTH));
        change.setUpdateCount(buffer.readIntLE());
        change.setType(DataStorePropertyType.from(VarInts.readUnsignedInt(buffer)));
        switch (change.getType()) {
            case DOUBLE:
                change.setNewValue(buffer.readDoubleLE());
                break;
            case BOOLEAN:
                change.setNewValue(buffer.readBoolean());
                break;
            case STRING:
                change.setNewValue(helper.readString(buffer));
                break;
        }
        return change;
    }

    @Override
    protected DataStoreRemoval readDataStoreRemoval(ByteBuf buffer, BedrockCodecHelper helper) {
        final DataStoreRemoval removal = new DataStoreRemoval();
        removal.setDataStoreName(helper.readStringMaxLen(buffer, MAX_VARIABLE_NAME_LENGTH));
        return removal;
    }
}
