package org.powertodium.server.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.data.PacketRecipient;
import org.cloudburstmc.protocol.bedrock.codec.PacketSerializeException;

/**
 * Protocol-2259 packet serializer only. It deliberately does not install or use
 * the upstream RakNet connection pipeline; NetherNet remains the transport.
 */
public final class BedrockCodecPacketEncoder {
    private static final BedrockCodec CODEC = Bedrock_v2259.CODEC;

    private BedrockCodecPacketEncoder() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static ByteBuf encode(BedrockPacket packet) throws PacketSerializeException {
        if (packet == null) throw new IllegalArgumentException("packet cannot be null");
        var definition = CODEC.getPacketDefinition((Class) packet.getClass());
        if (definition == null) {
            throw new IllegalArgumentException("Packet is not registered in Bedrock protocol 2259: "
                    + packet.getClass().getName());
        }
        if (definition.getRecipient() == PacketRecipient.SERVER) {
            throw new IllegalArgumentException("Cannot send serverbound packet to a Bedrock client: "
                    + packet.getClass().getName());
        }
        ByteBuf output = Unpooled.buffer();
        writeUnsignedVarInt(output, definition.getId());
        CODEC.tryEncode(CODEC.createHelper(), output, packet);
        return output;
    }

    private static void writeUnsignedVarInt(ByteBuf out, int value) {
        while ((value & 0xffffff80) != 0) {
            out.writeByte((value & 0x7f) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }
}