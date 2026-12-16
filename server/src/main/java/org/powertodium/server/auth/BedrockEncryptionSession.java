package org.powertodium.server.auth;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.handler.codec.MessageToMessageDecoder;
import org.jose4j.jws.JsonWebSignature;
import org.powertodium.protocol.BedrockPacketWriter;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** ECDH P-384 + AES-256-CFB8 encryption negotiation for a Bedrock login session. */
public final class BedrockEncryptionSession {
    private final KeyPair serverKey;
    private final byte[] salt = new byte[16];

    public BedrockEncryptionSession() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        this.serverKey = generator.generateKeyPair();
        new SecureRandom().nextBytes(salt);
    }

    /** Builds the unencrypted ServerToClientHandshake packet (packet ID 3). */
    public ByteBuf createHandshakePacket() throws Exception {
        String publicKey = Base64.getEncoder().encodeToString(serverKey.getPublic().getEncoded());
        String saltText = Base64.getEncoder().withoutPadding().encodeToString(salt);
        JsonWebSignature jwt = new JsonWebSignature();
        jwt.setAlgorithmHeaderValue("ES384");
        jwt.getHeaders().setStringHeaderValue("x5u", publicKey);
        jwt.setKey(serverKey.getPrivate());
        jwt.setPayload(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of("salt", saltText)));
        String compact = jwt.getCompactSerialization();
        ByteBuf packet = BedrockPacketWriter.packet(3);
        BedrockPacketWriter.writeString(packet, compact);
        return packet;
    }

    /** Installs stream ciphers after the unencrypted handshake packet has been sent. */
    public void install(ChannelHandlerContext ctx, PublicKey clientPublicKey) throws Exception {
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(serverKey.getPrivate());
        agreement.doPhase(clientPublicKey, true);
        byte[] sharedSecret = agreement.generateSecret();
        byte[] input = new byte[salt.length + sharedSecret.length];
        System.arraycopy(salt, 0, input, 0, salt.length);
        System.arraycopy(sharedSecret, 0, input, salt.length, sharedSecret.length);
        byte[] key = MessageDigest.getInstance("SHA-256").digest(input);
        Cipher decrypt = cipher(Cipher.DECRYPT_MODE, key);
        Cipher encrypt = cipher(Cipher.ENCRYPT_MODE, key);
        if (ctx.pipeline().get("bedrock-decrypt") != null || ctx.pipeline().get("bedrock-encrypt") != null) {
            throw new IllegalStateException("Bedrock encryption is already installed");
        }
        ctx.pipeline().addBefore("bedrock-ingress", "bedrock-decrypt", new DecryptHandler(decrypt));
        ctx.pipeline().addAfter("bedrock-ingress", "bedrock-encrypt", new EncryptHandler(encrypt));
    }

    private static Cipher cipher(int mode, byte[] key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CFB8/NoPadding");
        SecretKeySpec secret = new SecretKeySpec(key, "AES");
        cipher.init(mode, secret, new IvParameterSpec(Arrays.copyOf(key, 16)));
        return cipher;
    }

    private static final class DecryptHandler extends MessageToMessageDecoder<ByteBuf> {
        private final Cipher cipher;
        private DecryptHandler(Cipher cipher) { this.cipher = cipher; }
        @Override protected void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) throws Exception {
            byte[] encrypted = new byte[msg.readableBytes()];
            msg.readBytes(encrypted);
            byte[] plain = cipher.update(encrypted);
            if (plain != null && plain.length > 0) out.add(Unpooled.wrappedBuffer(plain));
        }
    }

    private static final class EncryptHandler extends MessageToByteEncoder<ByteBuf> {
        private final Cipher cipher;
        private EncryptHandler(Cipher cipher) { this.cipher = cipher; }
        @Override protected void encode(ChannelHandlerContext ctx, ByteBuf msg, ByteBuf out) throws Exception {
            byte[] plain = new byte[msg.readableBytes()];
            msg.getBytes(msg.readerIndex(), plain);
            byte[] encrypted = cipher.update(plain);
            if (encrypted != null) out.writeBytes(encrypted);
        }
    }
}
