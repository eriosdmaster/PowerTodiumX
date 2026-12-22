package dev.powertodiumx.network.session;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.jose4j.json.JsonUtil;
import org.jose4j.jws.JsonWebSignature;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginAuthenticatorTest {
    @Test
    void validatesOfflineChainAndClientDataSignatures() throws Exception {
        KeyPair keys = keyPair();
        String publicKey = publicKey(keys);
        UUID id = UUID.randomUUID();
        LoginPacket login = login(keys, publicKey, id, "Alex", keys);

        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> {
            throw new AssertionError("Token authenticator must not be called for a certificate chain");
        }, true);
        ClientIdentity identity = authenticator.authenticate(login);

        assertEquals(id, identity.id());
        assertEquals("Alex", identity.name());
        assertEquals(publicKey, Base64.getEncoder().encodeToString(identity.publicKey().getEncoded()));
        assertFalse(identity.authenticated());
        assertEquals("1.26.70", identity.clientData().get("GameVersion"));
    }

    @Test
    void rejectsClientDataSignedByAnotherKey() throws Exception {
        KeyPair identityKeys = keyPair();
        KeyPair otherKeys = keyPair();
        LoginPacket login = login(identityKeys, publicKey(identityKeys), UUID.randomUUID(), "Alex", otherKeys);
        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> {
            throw new AssertionError("Token authenticator must not be called");
        }, true);

        assertThrows(SecurityException.class, () -> authenticator.authenticate(login));
    }

    @Test
    void rejectsOfflineLoginWhenDisabledAndWrongProtocol() throws Exception {
        KeyPair keys = keyPair();
        LoginPacket login = login(keys, publicKey(keys), UUID.randomUUID(), "Alex", keys);
        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> {
            throw new AssertionError("Token authenticator must not be called");
        }, false);
        assertThrows(SecurityException.class, () -> authenticator.authenticate(login));

        login.setProtocolVersion(BedrockProtocol2259.PROTOCOL_VERSION - 1);
        LoginAuthenticator offline = new LoginAuthenticator((token, type) -> {
            throw new AssertionError("Token authenticator must not be called");
        }, true);
        assertThrows(SecurityException.class, () -> offline.authenticate(login));
    }

    @Test
    void delegatesModernTokenAndVerifiesItsClientData() throws Exception {
        KeyPair keys = keyPair();
        String publicKey = publicKey(keys);
        UUID id = UUID.randomUUID();
        ClientIdentity tokenIdentity = new ClientIdentity(id, "Alex", null, keys.getPublic(), false, Map.of());
        AtomicReference<String> receivedToken = new AtomicReference<>();
        LoginAuthenticator authenticator = new LoginAuthenticator((token, type) -> {
            receivedToken.set(token);
            assertEquals(AuthType.SELF_SIGNED, type);
            return tokenIdentity;
        }, true);
        LoginPacket login = new LoginPacket();
        login.setProtocolVersion(BedrockProtocol2259.PROTOCOL_VERSION);
        login.setAuthPayload(new TokenPayload("self-signed-token", AuthType.SELF_SIGNED));
        login.setClientJwt(sign(keys, publicKey, Map.of("GameVersion", "1.26.70")));

        ClientIdentity result = authenticator.authenticate(login);

        assertEquals("self-signed-token", receivedToken.get());
        assertEquals(id, result.id());
        assertTrue(result.clientData().containsKey("GameVersion"));
    }

    private static LoginPacket login(KeyPair identityKeys, String publicKey, UUID id, String name,
                                     KeyPair clientKeys) throws Exception {
        long now = Instant.now().getEpochSecond();
        Map<String, Object> extraData = new HashMap<>();
        extraData.put("displayName", name);
        extraData.put("identity", id.toString());
        extraData.put("XUID", "");
        Map<String, Object> claims = new HashMap<>();
        claims.put("extraData", extraData);
        claims.put("identityPublicKey", publicKey);
        claims.put("nbf", now - 60);
        claims.put("exp", now + 3600);
        String identity = sign(identityKeys, publicKey, claims);
        LoginPacket login = new LoginPacket();
        login.setProtocolVersion(BedrockProtocol2259.PROTOCOL_VERSION);
        login.setAuthPayload(new CertificateChainPayload(List.of(identity), AuthType.SELF_SIGNED));
        login.setClientJwt(sign(clientKeys, publicKey(identityKeys), Map.of("GameVersion", "1.26.70")));
        return login;
    }

    private static KeyPair keyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp384r1"));
        return generator.generateKeyPair();
    }

    private static String publicKey(KeyPair keys) {
        return Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
    }

    private static String sign(KeyPair keys, String publicKey, Map<String, Object> claims) throws Exception {
        JsonWebSignature signature = new JsonWebSignature();
        signature.setAlgorithmHeaderValue("ES384");
        signature.setHeader("x5u", publicKey);
        signature.setPayload(JsonUtil.toJson(claims));
        signature.setKey(keys.getPrivate());
        return signature.getCompactSerialization();
    }
}
