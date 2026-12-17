package org.powertodium.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.PacketSerializeException;
import org.cloudburstmc.protocol.bedrock.codec.v2259.Bedrock_v2259;
import org.cloudburstmc.protocol.bedrock.data.PacketRecipient;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;

import java.util.List;
import java.util.Objects;

/**
 * Authoritative protocol-2259 entry point used by PowerTodiumX.
 *
 * The upstream codec supplies the complete Bedrock packet wire schemas and
 * packet factories. This module owns the selected version, registry exposure,
 * direction checks, decoding and encoding so transport code never maintains
 * a parallel packet-ID table.
 */
public final class BedrockProtocol2259 {
    public static final int PROTOCOL_VERSION = 2259;
    public static final String GAME_VERSION = "1.26.70";
    private static final BedrockCodec CODEC = Bedrock_v2259.CODEC;

    private BedrockProtocol2259() {}

    public static BedrockCodec codec() {
        return CODEC;
    }

    public static List<BedrockCodecCatalog.Entry> packetDefinitions() {
        return BedrockCodecCatalog.inspect(CODEC);
    }

    public static BedrockPacket decode(ByteBuf payload, int packetId, PacketRecipient recipient) {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(recipient, "recipient");
        if (packetId < 0 || packetId > 0xFFFF) {
            throw new IllegalArgumentException("Invalid Bedrock packet ID: " + packetId);
        }
        var definition = CODEC.getPacketDefinition(packetId);
        if (definition == null) {
            throw new IllegalArgumentException("Unknown protocol-2259 packet ID: " + packetId);
        }
        if (definition.getRecipient() != PacketRecipient.BOTH
                && definition.getRecipient() != recipient) {
            throw new IllegalArgumentException("Packet " + packetId + " is not valid for " + recipient);
        }
        return CODEC.tryDecode(CODEC.createHelper(), payload, packetId, recipient);
    }

    public static ByteBuf encode(BedrockPacket packet, PacketRecipient recipient)
            throws PacketSerializeException {
        Objects.requireNonNull(packet, "packet");
        Objects.requireNonNull(recipient, "recipient");
        var definition = CODEC.getPacketDefinition(packet.getClass());
        if (definition == null) {
            throw new IllegalArgumentException("Packet is not registered in protocol 2259: "
                    + packet.getClass().getName());
        }
        if (definition.getRecipient() != PacketRecipient.BOTH
                && definition.getRecipient() != recipient) {
            throw new IllegalArgumentException("Packet " + packet.getClass().getName()
                    + " cannot be encoded for " + recipient);
        }
        ByteBuf output = Unpooled.buffer();
        writeUnsignedVarInt(output, definition.getId());
        CODEC.tryEncode(CODEC.createHelper(), output, packet);
        return output;
    }

    private static void writeUnsignedVarInt(ByteBuf out, int value) {
        while ((value & 0xFFFFFF80) != 0) {
            out.writeByte((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }
}
