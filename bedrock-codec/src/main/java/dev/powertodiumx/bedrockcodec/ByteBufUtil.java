package dev.powertodiumx.bedrockcodec;

import io.netty.buffer.ByteBuf;

final class ByteBufUtil {
    private ByteBufUtil() {
    }

    static byte[] bytes(ByteBuf buffer) {
        byte[] bytes = new byte[buffer.readableBytes()];
        buffer.getBytes(buffer.readerIndex(), bytes);
        return bytes;
    }
}
