package dev.powertodiumx.bedrockcodec;

import dev.powertodiumx.utilities.Preconditions;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class BedrockBatchCodec {
    public static final int MAX_DECOMPRESSED_BYTES = 10 * 1024 * 1024;
    private static final int ZLIB_HEADER = 0x00;
    private static final int NONE_HEADER = 0xff;

    private BedrockBatchCodec() {
    }

    public static byte[] encode(byte[] uncompressed, boolean compress) {
        Preconditions.requireNonNull(uncompressed, "uncompressed");
        if (!compress) {
            byte[] framed = new byte[uncompressed.length + 1];
            framed[0] = (byte) NONE_HEADER;
            System.arraycopy(uncompressed, 0, framed, 1, uncompressed.length);
            return framed;
        }
        Deflater deflater = new Deflater(7, true);
        try {
            deflater.setInput(uncompressed);
            deflater.finish();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                int count = deflater.deflate(buffer);
                if (count == 0 && deflater.needsInput()) {
                    break;
                }
                output.write(buffer, 0, count);
            }
            byte[] compressed = output.toByteArray();
            byte[] framed = new byte[compressed.length + 1];
            framed[0] = ZLIB_HEADER;
            System.arraycopy(compressed, 0, framed, 1, compressed.length);
            return framed;
        } finally {
            deflater.end();
        }
    }

    public static byte[] decode(byte[] framed) {
        Preconditions.requireNonNull(framed, "framed");
        if (framed.length == 0) {
            throw new IllegalArgumentException("Batch frame is empty");
        }
        int header = framed[0] & 0xff;
        if (header == NONE_HEADER) {
            return Arrays.copyOfRange(framed, 1, framed.length);
        }
        if (header != ZLIB_HEADER) {
            throw new IllegalArgumentException("Unsupported batch compression header: " + header);
        }
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(framed, 1, framed.length - 1);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count > 0) {
                    if (output.size() + count > MAX_DECOMPRESSED_BYTES) {
                        throw new IllegalArgumentException("Decompressed batch exceeds size limit");
                    }
                    output.write(buffer, 0, count);
                    continue;
                }
                if (inflater.finished()) {
                    break;
                }
                if (inflater.needsDictionary() || inflater.needsInput()) {
                    throw new IllegalArgumentException("Truncated or invalid raw-ZLIB batch");
                }
            }
            return output.toByteArray();
        } catch (DataFormatException exception) {
            throw new IllegalArgumentException("Invalid raw-ZLIB batch", exception);
        } finally {
            inflater.end();
        }
    }
}
