package org.powertodium.protocol;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class LoginPacketDecoderTest {
    @Test
    void decodesBedrockLoginAndNestedCertificateRequest() throws Exception {
        String certificate = "{\"Certificate\":{\"chain\":[\"header.payload.signature\"]},\"AuthenticationType\":0,\"Token\":\"\"}";
        byte[] clientJwt = "client.header.signature".getBytes(StandardCharsets.UTF_8);
        byte[] certificateBytes = certificate.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        DataOutputStream little = new DataOutputStream(request);
        writeLittleInt(little, certificateBytes.length);
        little.write(certificateBytes);
        writeLittleInt(little, clientJwt.length);
        little.write(clientJwt);

        byte[] requestBytes = request.toByteArray();
        ByteBuffer packet = ByteBuffer.allocate(4 + 5 + requestBytes.length).order(ByteOrder.BIG_ENDIAN);
        packet.putInt(2259);
        writeVarInt(packet, requestBytes.length);
        packet.put(requestBytes);
        packet.flip();

        LoginPacketDecoder.LoginPacket decoded = LoginPacketDecoder.decode(packet);
        assertEquals(2259, decoded.clientProtocol());
        assertEquals(1, decoded.request().chain().size());
        assertEquals("header.payload.signature", decoded.request().chain().get(0));
        assertEquals("client.header.signature", decoded.request().clientDataJwt());
    }

    @Test
    void decodesModernFranchiseTokenWithoutCertificateChain() throws Exception {
        String envelope = "{\\"AuthenticationType\\":0,\\"Token\\":\\"signed.multiplayer.token\\"}";
        byte[] clientJwt = "client.header.signature".getBytes(StandardCharsets.UTF_8);
        byte[] envelopeBytes = envelope.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream request = new ByteArrayOutputStream();
        DataOutputStream little = new DataOutputStream(request);
        writeLittleInt(little, envelopeBytes.length);
        little.write(envelopeBytes);
        writeLittleInt(little, clientJwt.length);
        little.write(clientJwt);

        LoginPacketDecoder.LoginConnectionRequest decoded =
                LoginPacketDecoder.decodeConnectionRequest(request.toByteArray());
        assertTrue(decoded.chain().isEmpty());
        assertEquals(0, decoded.authenticationType());
        assertEquals("signed.multiplayer.token", decoded.token());
        assertEquals("client.header.signature", decoded.clientDataJwt());
    }

    @Test
    void rejectsTrailingBytesInOuterLoginPacket() throws Exception {
        ByteBuffer packet = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN);
        packet.putInt(2259).put((byte) 1).put(new byte[]{0,0,0,0}).put((byte) 9).flip();
        assertThrows(java.io.IOException.class, () -> LoginPacketDecoder.decode(packet));
    }

    private static void writeLittleInt(DataOutputStream out, int value) throws Exception {
        out.writeByte(value);
        out.writeByte(value >>> 8);
        out.writeByte(value >>> 16);
        out.writeByte(value >>> 24);
    }

    private static void writeVarInt(ByteBuffer out, int value) {
        while ((value & 0xffffff80) != 0) {
            out.put((byte) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.put((byte) value);
    }
}
