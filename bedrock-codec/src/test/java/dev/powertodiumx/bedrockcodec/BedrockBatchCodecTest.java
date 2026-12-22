package dev.powertodiumx.bedrockcodec;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedrockBatchCodecTest {
    @Test
    void roundTripsCompressedAndUncompressedBatches() {
        byte[] payload = "PowerTodiumX-".repeat(1000).getBytes(StandardCharsets.UTF_8);
        byte[] compressed = BedrockBatchCodec.encode(payload, true);
        assertEquals(0, compressed[0]);
        assertTrue(compressed.length < payload.length);
        assertArrayEquals(payload, BedrockBatchCodec.decode(compressed));

        byte[] uncompressed = BedrockBatchCodec.encode(payload, false);
        assertEquals(0xff, uncompressed[0] & 0xff);
        assertArrayEquals(payload, BedrockBatchCodec.decode(uncompressed));
    }

    @Test
    void roundTripsSnappyBatches() {
        byte[] payload = "PowerTodiumX-Snappy-".repeat(1000).getBytes(StandardCharsets.UTF_8);
        byte[] compressed = BedrockBatchCodec.encode(payload, BedrockBatchCodec.Algorithm.SNAPPY);
        assertEquals(1, compressed[0]);
        assertArrayEquals(payload, BedrockBatchCodec.decode(compressed));
    }

    @Test
    void rejectsInvalidFrames() {
        assertThrows(IllegalArgumentException.class, () -> BedrockBatchCodec.decode(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> BedrockBatchCodec.decode(new byte[]{2, 1}));
        assertThrows(IllegalArgumentException.class,
                () -> BedrockBatchCodec.decode(new byte[]{0, 1, 2, 3}));
    }

    @Test
    void limitsDecompressedSize() {
        byte[] compressed = BedrockBatchCodec.encode(new byte[BedrockBatchCodec.MAX_DECOMPRESSED_BYTES + 1], true);
        assertThrows(IllegalArgumentException.class, () -> BedrockBatchCodec.decode(compressed));
        assertEquals(0, compressed[0]);
        assertArrayEquals(new byte[0], BedrockBatchCodec.decode(BedrockBatchCodec.encode(new byte[0], true)));
    }
}
