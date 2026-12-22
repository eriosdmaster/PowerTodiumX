package dev.powertodiumx.network.session;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import org.cloudburstmc.protocol.bedrock.codec.LoginLimits;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.jose4j.jwa.AlgorithmConstraints;
import org.jose4j.json.JsonUtil;
import org.jose4j.jws.JsonWebSignature;
import org.jose4j.jwx.HeaderParameterNames;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

public final class LoginAuthenticator {
    private static final String MOJANG_PUBLIC_KEY = "MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAECRXueJeTDqNRRgJi/vlRufByu/2G0i2Ebt6YMar5QX/R0DIIyrJMcUpruK4QveTfJSTp3Shlq4Gk34cD/4GUWwkv0DVuzeuB+tXija7HBxii03NHDbPAD0AKnLr2wdAp";
    private static final AlgorithmConstraints ALGORITHM_CONSTRAINTS = new AlgorithmConstraints(
            AlgorithmConstraints.ConstraintType.PERMIT, "ES384");

    private final TokenAuthenticator tokenAuthenticator;
    private final boolean allowOffline;

    public LoginAuthenticator() {
        this(new MojangTokenAuthenticator(), false);
    }

    public LoginAuthenticator(TokenAuthenticator tokenAuthenticator, boolean allowOffline) {
        this.tokenAuthenticator = java.util.Objects.requireNonNull(tokenAuthenticator, "tokenAuthenticator");
        this.allowOffline = allowOffline;
    }

    public ClientIdentity authenticate(LoginPacket packet) throws Exception {
        if (packet == null || packet.getProtocolVersion() != BedrockProtocol2259.PROTOCOL_VERSION) {
            throw new SecurityException("Unsupported login protocol");
        }
        AuthPayload payload = packet.getAuthPayload();
        if (payload == null) {
            throw new SecurityException("Login authentication payload is missing");
        }
        if (payload.getAuthType() == AuthType.GUEST) {
            throw new SecurityException("Guest login is not supported");
        }

        ClientIdentity identity = switch (payload) {
            case CertificateChainPayload chain -> authenticateChain(chain);
            case TokenPayload token -> tokenAuthenticator.authenticate(token.getToken(), token.getAuthType());
            default -> throw new SecurityException("Unsupported login authentication payload");
        };
        if (identity == null) {
            throw new SecurityException("Login identity could not be validated");
        }
        if (!identity.authenticated() && !allowOffline) {
            throw new SecurityException("Offline login is disabled");
        }
        if (identity.authenticated() && (identity.xuid() == null || identity.xuid().isBlank())) {
            throw new SecurityException("Authenticated login has no XUID");
        }
        if (payload.getAuthType() == AuthType.FULL
                && (!identity.authenticated() || identity.xuid() == null || identity.xuid().isBlank())) {
            throw new SecurityException("Full authentication requires an authenticated XUID");
        }
        Map<String, Object> clientData = verifyClientData(packet.getClientJwt(), identity.publicKey());
        return new ClientIdentity(identity.id(), identity.name(), identity.xuid(), identity.publicKey(),
                identity.authenticated(), clientData);
    }

    private ClientIdentity authenticateChain(CertificateChainPayload payload) throws Exception {
        if (payload.getChain() == null || payload.getChain().isEmpty()) {
            throw new SecurityException("Login certificate chain is empty");
        }
        return switch (payload.getChain().size()) {
            case 1 -> {
                if (!allowOffline || payload.getAuthType() == AuthType.FULL) {
                    throw new SecurityException("Offline login is disabled");
                }
                yield identityFromClaims(parsePayload(payload.getChain().get(0)), false);
            }
            case 3 -> identityFromClaims(verifyChain(payload.getChain()), true);
            default -> throw new SecurityException("Unexpected login chain length");
        };
    }

    private static Map<String, Object> verifyChain(java.util.List<String> chain) throws Exception {
        String currentKey = null;
        Map<String, Object> parsed = null;
        for (int index = 0; index < 3; index++) {
            JsonWebSignature signature = new JsonWebSignature();
            signature.setCompactSerialization(chain.get(index));
            String headerKey = signature.getHeader(HeaderParameterNames.X509_URL);
            if (headerKey == null || headerKey.isBlank()) {
                throw new SecurityException("Login chain header has no identity key");
            }
            if (currentKey == null) {
                currentKey = headerKey;
            } else if (!currentKey.equals(headerKey)) {
                throw new SecurityException("Login certificate chain is broken");
            }
            signature.setAlgorithmConstraints(ALGORITHM_CONSTRAINTS);
            signature.setKey(parsePublicKey(currentKey));
            if (!signature.verifySignature()) {
                throw new SecurityException("Login certificate chain signature is invalid");
            }
            if (index == 1 && !MOJANG_PUBLIC_KEY.equals(currentKey)) {
                throw new SecurityException("Login chain is not signed by Mojang");
            }
            parsed = JsonUtil.parseJson(signature.getUnverifiedPayload());
            if (index > 0) {
                checkWindow(parsed);
            }
            String nextKey = string(parsed, "identityPublicKey");
            if (nextKey == null) {
                nextKey = string(parsed, "cpk");
            }
            if (nextKey == null || nextKey.isBlank()) {
                throw new SecurityException("Login chain has no identity public key");
            }
            currentKey = nextKey;
        }
        return parsed;
    }

    private static void checkWindow(Map<String, Object> claims) {
        long now = Instant.now().getEpochSecond();
        Object expiration = claims.get("exp");
        if (!(expiration instanceof Number)) {
            throw new SecurityException("Login certificate has no expiration");
        }
        if (now > ((Number) expiration).longValue() + 60) {
            throw new SecurityException("Login certificate has expired");
        }
        Object notBefore = claims.get("nbf");
        if (notBefore != null && !(notBefore instanceof Number)) {
            throw new SecurityException("Login certificate has an invalid not-before value");
        }
        if (notBefore instanceof Number && now + 60 < ((Number) notBefore).longValue()) {
            throw new SecurityException("Login certificate is not active yet");
        }
    }

    private static ClientIdentity identityFromClaims(Map<String, Object> claims, boolean authenticated) throws Exception {
        Map<String, Object> extraData = map(claims.get("extraData"));
        String name = firstString(extraData, "displayName", claims, "xname");
        String xuid = firstString(extraData, "XUID", claims, "xid");
        String identityPublicKey = firstString(claims, "identityPublicKey", claims, "cpk");
        if (name == null || name.isBlank() || identityPublicKey == null || identityPublicKey.isBlank()) {
            throw new SecurityException("Login identity is incomplete");
        }
        String legacyId = firstString(extraData, "identity", claims, "leguuid");
        UUID id;
        if (legacyId != null && !legacyId.isBlank()) {
            try {
                id = UUID.fromString(legacyId);
            } catch (IllegalArgumentException exception) {
                throw new SecurityException("Player identity is not a valid UUID", exception);
            }
        } else if (xuid != null && !xuid.isBlank()) {
            id = UUID.nameUUIDFromBytes(("pocket-auth-1-xuid:" + xuid).getBytes(StandardCharsets.UTF_8));
        } else {
            throw new SecurityException("Player identity is missing both a legacy UUID and XUID");
        }
        return new ClientIdentity(id, name, authenticated ? xuid : null, parsePublicKey(identityPublicKey),
                authenticated, Map.of());
    }

    private static Map<String, Object> verifyClientData(String clientJwt, PublicKey identityPublicKey) throws Exception {
        if (clientJwt == null || clientJwt.isBlank()) {
            throw new SecurityException("Client data JWT is missing");
        }
        LoginLimits.checkJwtHeader(clientJwt);
        JsonWebSignature clientData = new JsonWebSignature();
        clientData.setCompactSerialization(clientJwt);
        clientData.setAlgorithmConstraints(ALGORITHM_CONSTRAINTS);
        clientData.setKey(identityPublicKey);
        if (!clientData.verifySignature()) {
            throw new SecurityException("Client data signature does not match the identity key");
        }
        return JsonUtil.parseJson(new String(clientData.getUnverifiedPayloadBytes(), StandardCharsets.UTF_8));
    }

    private static Map<String, Object> parsePayload(String jwt) throws Exception {
        JsonWebSignature signature = new JsonWebSignature();
        signature.setCompactSerialization(jwt);
        return JsonUtil.parseJson(signature.getUnverifiedPayload());
    }

    private static PublicKey parsePublicKey(String encoded) throws Exception {
        return KeyFactory.getInstance("EC").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
    }

    private static String firstString(Map<String, Object> first, String firstKey,
                                      Map<String, Object> second, String secondKey) {
        String value = string(first, firstKey);
        return value != null ? value : string(second, secondKey);
    }

    private static String string(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value instanceof String text ? text : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }
}
