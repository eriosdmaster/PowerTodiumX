package dev.powertodiumx.network;

import dev.powertodiumx.utilities.Preconditions;

import java.util.Arrays;

public final class PacketWriter {
    private byte[] buffer = new byte[256];
    private int position;

    public PacketWriter writeByte(int value) {
        ensureCapacity(1);
        buffer[position++] = (byte) value;
        return this;
    }

    public PacketWriter writeShort(int value) {
        ensureCapacity(2);
        buffer[position++] = (byte) (value >>> 8);
        buffer[position++] = (byte) value;
        return this;
    }

    public PacketWriter writeInt(int value) {
        ensureCapacity(4);
        buffer[position++] = (byte) (value >>> 24);
        buffer[position++] = (byte) (value >>> 16);
        buffer[position++] = (byte) (value >>> 8);
        buffer[position++] = (byte) value;
        return this;
    }

    public PacketWriter writeLong(long value) {
        ensureCapacity(8);
        for (int shift = 56; shift >= 0; shift -= 8) {
            buffer[position++] = (byte) (value >>> shift);
        }
        return this;
    }

    public PacketWriter writeFloat(float value) {
        return writeInt(Float.floatToIntBits(value));
    }

    public PacketWriter writeDouble(double value) {
        return writeLong(Double.doubleToLongBits(value));
    }

    public PacketWriter writeBoolean(boolean value) {
        return writeByte(value ? 1 : 0);
    }

    public PacketWriter writeBytes(byte[] bytes) {
        Preconditions.requireNonNull(bytes, "bytes");
        ensureCapacity(bytes.length);
        System.arraycopy(bytes, 0, buffer, position, bytes.length);
        position += bytes.length;
        return this;
    }

    public byte[] toByteArray() {
        return Arrays.copyOf(buffer, position);
    }

    private void ensureCapacity(int bytes) {
        if (position + bytes > buffer.length) {
            buffer = Arrays.copyOf(buffer, Math.max(position + bytes, buffer.length * 2));
        }
    }
}
