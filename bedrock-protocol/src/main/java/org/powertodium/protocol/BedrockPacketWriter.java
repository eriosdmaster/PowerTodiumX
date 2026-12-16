package org.powertodium.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Encoders for the small set of control packets needed before gameplay codecs are active. */
public final class BedrockPacketWriter {
    private BedrockPacketWriter() {}

    public static ByteBuf networkSettings() {
        ByteBuf out = packet(143);
        // Bedrock 1.26.70: threshold, algorithm, throttle enabled, throttle threshold,
        // throttle scalar, SCTP recovery profile. 65535 means no compression.
        out.writeShortLE(0);
        out.writeShortLE(65535);
        out.writeBoolean(false);
        out.writeByte(0);
        out.writeFloatLE(0.0f);
        out.writeByte(0);
        return out;
    }

    public static ByteBuf playStatus(int status) {
        ByteBuf out = packet(2);
        out.writeInt(status);
        return out;
    }

    public static ByteBuf disconnect(String message) {
        ByteBuf out = packet(5);
        out.writeBoolean(false);
        writeString(out, message);
        return out;
    }

    public static ByteBuf packet(int packetId) {
        ByteBuf out = Unpooled.buffer();
        writeUnsignedVarInt(out, packetId);
        return out;
    }

    public static void writeString(ByteBuf out, String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        writeUnsignedVarInt(out, bytes.length);
        out.writeBytes(bytes);
    }

    public static void writeUnsignedVarInt(ByteBuf out, int value) {
        while ((value & 0xffffff80) != 0) {
            out.writeByte((value & 0x7f) | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }
}
