package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.nio.ByteBuffer;

public final class PacketReader {
    private final ByteBuffer buffer;

    public PacketReader(byte[] data) {
        buffer = ByteBuffer.wrap(Preconditions.requireNonNull(data, "data"));
    }

    public byte readByte() {
        return buffer.get();
    }

    public short readShort() {
        return buffer.getShort();
    }

    public int readInt() {
        return buffer.getInt();
    }

    public long readLong() {
        return buffer.getLong();
    }

    public float readFloat() {
        return buffer.getFloat();
    }

    public double readDouble() {
        return buffer.getDouble();
    }

    public boolean readBoolean() {
        return buffer.get() != 0;
    }

    public byte[] readBytes(int length) {
        if (length < 0) {
            throw new IllegalArgumentException("length must not be negative");
        }
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return bytes;
    }

    public int remaining() {
        return buffer.remaining();
    }
}
