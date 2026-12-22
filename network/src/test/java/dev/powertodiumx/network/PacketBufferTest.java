package dev.powertodiumx.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketBufferTest {
    @Test
    void writesAndReadsPrimitiveValues() {
        PacketWriter writer = new PacketWriter();
        writer.writeByte(1)
                .writeShort(0x0203)
                .writeInt(0x04050607)
                .writeLong(0x08090A0B0C0D0E0FL)
                .writeFloat(1.5f)
                .writeDouble(2.5)
                .writeBoolean(true)
                .writeBytes(new byte[]{9, 8});

        PacketReader reader = new PacketReader(writer.toByteArray());

        assertEquals(1, reader.readByte());
        assertEquals((short) 0x0203, reader.readShort());
        assertEquals(0x04050607, reader.readInt());
        assertEquals(0x08090A0B0C0D0E0FL, reader.readLong());
        assertEquals(1.5f, reader.readFloat());
        assertEquals(2.5, reader.readDouble());
        assertTrue(reader.readBoolean());
        assertArrayEquals(new byte[]{9, 8}, reader.readBytes(2));
        assertEquals(0, reader.remaining());
    }
}
