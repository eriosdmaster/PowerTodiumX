package org.powertodium.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Strict decoder for the Bedrock Login packet and its nested connection request. */
public final class LoginPacketDecoder {
    private static final int MAX_LOGIN_BYTES = 1_048_576;
    private static final ObjectMapper JSON = new ObjectMapper();

    private LoginPacketDecoder() {}

    public record LoginPacket(int clientProtocol, LoginConnectionRequest request) {}
    public record LoginConnectionRequest(List<String> chain, int authenticationType,
                                         String token, String clientDataJwt) {
        public LoginConnectionRequest { chain = List.copyOf(chain); }
    }

    /** Body starts immediately after packet ID 1; protocol is a big-endian int32. */
    public static LoginPacket decode(ByteBuffer body) throws IOException {
        ByteBuffer input = body.slice().order(ByteOrder.BIG_ENDIAN);
        if (input.remaining() < 4) throw new IOException("Login packet is missing client protocol");
        int protocol = input.getInt();
        int requestLength = readUnsignedVarInt(input);
        if (requestLength <= 0 || requestLength > MAX_LOGIN_BYTES || requestLength > input.remaining()) {
            throw new IOException("Invalid Login connection-request length: " + requestLength);
        }
        byte[] requestBytes = new byte[requestLength];
        input.get(requestBytes);
        if (input.hasRemaining()) throw new IOException("Trailing bytes after Login connection request");
        return new LoginPacket(protocol, decodeConnectionRequest(requestBytes));
    }

    public static LoginConnectionRequest decodeConnectionRequest(byte[] bytes) throws IOException {
        if (bytes.length > MAX_LOGIN_BYTES) throw new IOException("Login connection request is too large");
        ByteBuffer input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int jsonLength = readLength32(input, "certificate JSON");
        byte[] jsonBytes = new byte[jsonLength];
        input.get(jsonBytes);
        JsonNode root = JSON.readTree(new String(jsonBytes, StandardCharsets.UTF_8));
        JsonNode certificate = root.path("Certificate");
        JsonNode chainNode;
        if (certificate.isTextual()) {
            JsonNode certJson = JSON.readTree(certificate.asText());
            chainNode = certJson.path("chain");
        } else if (certificate.isObject()) {
            chainNode = certificate.path("chain");
        } else {
            chainNode = root.path("chain");
        }
        List<String> chain = new ArrayList<>();
        if (chainNode.isArray()) for (JsonNode item : chainNode) {
            if (!item.isTextual() || item.asText().isBlank()) throw new IOException("Login chain contains an empty token");
            chain.add(item.asText());
        }
        int authenticationType = root.path("AuthenticationType").asInt(0);
        String token = root.path("Token").asText("");
        if (chain.isEmpty() && token.isBlank()) throw new IOException("Login has neither a certificate chain nor a modern multiplayer token");
        int rawLength = readLength32(input, "client-data JWT");
        byte[] raw = new byte[rawLength];
        input.get(raw);
        if (input.hasRemaining()) throw new IOException("Trailing bytes in connection request");
        String clientDataJwt = new String(raw, StandardCharsets.UTF_8);
        if (clientDataJwt.isBlank()) throw new IOException("Client-data JWT is empty");
        return new LoginConnectionRequest(chain, authenticationType, token, clientDataJwt);
    }

    private static int readLength32(ByteBuffer input, String field) throws IOException {
        if (input.remaining() < 4) throw new IOException("Missing " + field + " length");
        int length = input.getInt();
        if (length <= 0 || length > MAX_LOGIN_BYTES || length > input.remaining()) {
            throw new IOException("Invalid " + field + " length: " + length);
        }
        return length;
    }

    private static int readUnsignedVarInt(ByteBuffer input) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            if (!input.hasRemaining()) throw new IOException("Truncated VarInt string length");
            int b = input.get() & 0xff;
            value |= (b & 0x7f) << shift;
            if ((b & 0x80) == 0) {
                if (value < 0) throw new IOException("Negative VarInt length");
                return value;
            }
        }
        throw new IOException("VarInt string length is too long");
    }
}
