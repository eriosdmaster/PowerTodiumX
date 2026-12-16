package org.powertodium.server.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bitbucket.crypto.AlgorithmIdentifier;
import org.jose4j.jws.JsonWebSignature;
import org.powertodium.protocol.LoginPacketDecoder.LoginConnectionRequest;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

/**
 * Verifies the legacy Mojang ES384 certificate chain. This is deliberately strict:
 * a client-supplied XUID or an unverified JWT is never treated as Xbox-authenticated.
 *
 * Modern OIDC multiplayer tokens require the current Mojang OIDC/JWKS verifier and
 * are rejected here rather than being accepted without verification.
 */
public final class BedrockLegacyChainAuthenticator {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MOJANG_ROOT =
            "MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAECRXueJeTDqNRRgJi/vlRufByu/2G0i2Ebt6YMar5QX/R0DIIyrJMcUpruK4QveTfJSTp3Shlq4Gk34cD/4GUWwkv0DVuzeuB+tXija7HBxii03NHDbPAD0AKnLr2wdAp";

    public record AuthenticatedIdentity(String displayName, String identity, String xuid,
                                        String playFabId, String titleId, PublicKey publicKey) {}

    public AuthenticatedIdentity authenticate(LoginConnectionRequest request) throws Exception {
        if (request.authenticationType() == 1) throw new SecurityException("Guest authentication is not supported");
        if (!request.token().isBlank()) {
            throw new SecurityException("Modern multiplayer OIDC token received, but OIDC/JWKS verification is not configured; refusing unverified login");
        }
        List<String> chain = request.chain();
        if (chain.size() != 3) {
            throw new SecurityException("Xbox Live login requires a three-token Mojang certificate chain; offline login is disabled");
        }

        JsonWebSignature first = parse(chain.get(0));
        PublicKey firstKey = decodePublicKey(stringHeader(first, "x5u"));
        JsonNode firstClaims = verify(first, firstKey);
        String trustedKeyText = text(firstClaims, "identityPublicKey");
        if (!MOJANG_ROOT.equals(trustedKeyText)) {
            throw new SecurityException("Login chain does not terminate at the pinned Mojang root key");
        }

        PublicKey currentKey = decodePublicKey(MOJANG_ROOT);
        JsonNode secondClaims = verify(parse(chain.get(1)), currentKey);
        requireIssuer(secondClaims, "Mojang");
        currentKey = decodePublicKey(text(secondClaims, "identityPublicKey"));

        JsonNode thirdClaims = verify(parse(chain.get(2)), currentKey);
        requireIssuer(thirdClaims, "Mojang");
        String finalKeyText = text(thirdClaims, "identityPublicKey");
        PublicKey clientKey = decodePublicKey(finalKeyText);

        JsonNode clientClaims = verify(parse(request.clientDataJwt()), clientKey);
        JsonNode extra = thirdClaims.path("extraData");
        String xuid = text(extra, "XUID");
        String name = text(extra, "displayName");
        String identity = text(extra, "identity");
        if (xuid.isBlank() || name.isBlank() || identity.isBlank()) {
            throw new SecurityException("Verified Xbox identity is missing XUID, displayName or identity");
        }
        // Client data is signature-verified and time-checked above. Keep it available for
        // future skin/device validation without trusting identity fields from it.
        if (!clientClaims.isObject()) throw new SecurityException("Client-data JWT claims are not an object");
        return new AuthenticatedIdentity(name, identity, xuid,
                extra.path("PlayFabId").asText(""), extra.path("titleId").asText(""), clientKey);
    }

    private static JsonWebSignature parse(String compact) throws Exception {
        JsonWebSignature jws = new JsonWebSignature();
        jws.setCompactSerialization(compact);
        if (!"ES384".equals(jws.getAlgorithmHeaderValue())) {
            throw new SecurityException("Only ES384 Bedrock login JWTs are accepted");
        }
        return jws;
    }

    private static JsonNode verify(JsonWebSignature jws, PublicKey key) throws Exception {
        jws.setKey(key);
        if (!jws.verifySignature()) throw new SecurityException("Invalid Bedrock JWT signature");
        JsonNode claims = JSON.readTree(jws.getPayload().getBytes(StandardCharsets.UTF_8));
        long now = Instant.now().getEpochSecond();
        long exp = claims.path("exp").asLong(0);
        long nbf = claims.path("nbf").asLong(0);
        if (exp == 0 || now >= exp) throw new SecurityException("Bedrock JWT is expired or has no exp claim");
        if (nbf > 0 && now < nbf) throw new SecurityException("Bedrock JWT is not valid yet");
        return claims;
    }

    private static String stringHeader(JsonWebSignature jws, String name) {
        Object value = jws.getHeader(name);
        if (!(value instanceof String s) || s.isBlank()) throw new SecurityException("JWT is missing " + name + " header");
        return s;
    }

    private static PublicKey decodePublicKey(String encoded) throws Exception {
        if (encoded == null || encoded.isBlank()) throw new SecurityException("JWT is missing identityPublicKey");
        byte[] der = Base64.getDecoder().decode(encoded);
        return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
    }

    private static String text(JsonNode node, String name) {
        JsonNode value = node.path(name);
        return value.isTextual() ? value.asText() : "";
    }

    private static void requireIssuer(JsonNode claims, String expected) {
        if (!expected.equals(text(claims, "iss"))) throw new SecurityException("Unexpected JWT issuer in Mojang chain");
    }
}
