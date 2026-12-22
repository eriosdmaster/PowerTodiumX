package dev.powertodiumx.bedrockcodec;

import dev.powertodiumx.utilities.Preconditions;
import org.xerial.snappy.Snappy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class BedrockBatchCodec {
    public static final int MAX_DECOMPRESSED_BYTES = 10 * 1024 * 1024;

    public enum Algorithm {
        NONE(0xff),
        ZLIB(0x00),
        SNAPPY(0x01);

        private final int header;

        Algorithm(int header) {
            this.header = header;
        }

        public int header() {
            return header;
        }
    }

    private BedrockBatchCodec() {
    }

    public static byte[] encode(byte[] uncompressed, boolean compress) {
        return encode(uncompressed, compress ? Algorithm.ZLIB : Algorithm.NONE);
    }

    public static byte[] encode(byte[] uncompressed, Algorithm algorithm) {
        Preconditions.requireNonNull(uncompressed, "uncompressed");
        Preconditions.requireNonNull(algorithm, "algorithm");
        return switch (algorithm) {
            case NONE -> frame(algorithm.header(), uncompressed);
            case ZLIB -> frame(algorithm.header(), compressZlib(uncompressed));
            case SNAPPY -> frame(algorithm.header(), compressSnappy(uncompressed));
        };
    }

    public static byte[] decode(byte[] framed) {
        Preconditions.requireNonNull(framed, "framed");
        if (framed.length == 0) {
            throw new IllegalArgumentException("Batch frame is empty");
        }
        int header = framed[0] & 0xff;
        byte[] payload = Arrays.copyOfRange(framed, 1, framed.length);
        if (header == Algorithm.NONE.header()) {
            return payload;
        }
        if (header == Algorithm.ZLIB.header()) {
            return decompressZlib(payload);
        }
        if (header == Algorithm.SNAPPY.header()) {
            return decompressSnappy(payload);
        }
        throw new IllegalArgumentException("Unsupported batch compression header: " + header);
    }

    private static byte[] frame(int header, byte[] payload) {
        byte[] framed = new byte[payload.length + 1];
        framed[0] = (byte) header;
        System.arraycopy(payload, 0, framed, 1, payload.length);
        return framed;
    }

    private static byte[] compressZlib(byte[] uncompressed) {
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
            return output.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] decompressZlib(byte[] compressed) {
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(compressed);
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

    private static byte[] compressSnappy(byte[] uncompressed) {
        try {
            return Snappy.compress(uncompressed);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not compress Snappy batch", exception);
        }
    }

    private static byte[] decompressSnappy(byte[] compressed) {
        try {
            int size = Snappy.uncompressedLength(compressed);
            if (size < 0 || size > MAX_DECOMPRESSED_BYTES) {
                throw new IllegalArgumentException("Decompressed batch exceeds size limit");
            }
            byte[] result = Snappy.uncompress(compressed);
            if (result.length > MAX_DECOMPRESSED_BYTES) {
                throw new IllegalArgumentException("Decompressed batch exceeds size limit");
            }
            return result;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid Snappy batch", exception);
        }
    }
}
