package org.powertodium.server.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jose4j.jws.JsonWebSignature;
import org.powertodium.protocol.LoginPacketDecoder.LoginConnectionRequest;
import org.cloudburstmc.protocol.bedrock.data.payload.skin.SerializedSkin;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Strict legacy Mojang-chain and modern Franchise authorization token verifier. */
public final class BedrockLegacyChainAuthenticator {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MOJANG_ROOT =
            "MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAECRXueJeTDqNRRgJi/vlRufByu/2G0i2Ebt6YMar5QX/R0DIIyrJMcUpruK4QveTfJSTp3Shlq4Gk34cD/4GUWwkv0DVuzeuB+tXija7HBxii03NHDbPAD0AKnLr2wdAp";
    private static final String FRANCHISE_ISSUER = "https://authorization.franchise.minecraft-services.net/";
    private static final String FRANCHISE_AUDIENCE = "api://auth-minecraft-services/multiplayer";
    private static final URI FRANCHISE_JWKS = URI.create(FRANCHISE_ISSUER + ".well-known/keys");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final Object KEY_LOCK = new Object();
    private static volatile Map<String, PublicKey> franchiseKeys = Map.of();
    private static volatile Instant lastKeyFetch = Instant.EPOCH;

    public record AuthenticatedIdentity(String displayName, String identity, String xuid,
                                        String playFabId, String titleId, PublicKey publicKey, SerializedSkin skin) {}

    public AuthenticatedIdentity authenticate(LoginConnectionRequest request) throws Exception {
        if (request.authenticationType() != 0) {
            throw new SecurityException("Unsupported or offline Bedrock authentication type: " + request.authenticationType());
        }
        if (!request.token().isBlank()) return authenticateFranchiseToken(request);
        return authenticateLegacyChain(request);
    }

    private AuthenticatedIdentity authenticateFranchiseToken(LoginConnectionRequest request) throws Exception {
        JsonWebSignature token = parseCompact(request.token());
        if (!"RS256".equals(token.getAlgorithmHeaderValue()))
            throw new SecurityException("Franchise token must use RS256");
        Object kidValue = token.getHeader("kid");
        if (!(kidValue instanceof String kid) || kid.isBlank())
            throw new SecurityException("Franchise token has no kid header");
        PublicKey signingKey = resolveFranchiseKey(kid);
        if (signingKey == null) throw new SecurityException("Franchise token signing key is not trusted: " + kid);
        JsonNode claims = verify(token, signingKey);

        if (!FRANCHISE_ISSUER.equals(text(claims, "iss")))
            throw new SecurityException("Unexpected Franchise token issuer");
        if (!hasAudience(claims.path("aud"), FRANCHISE_AUDIENCE))
            throw new SecurityException("Unexpected Franchise token audience");
        validateTimes(claims);

        String encodedClientKey = text(claims, "cpk");
        PublicKey clientKey = decodePublicKey(encodedClientKey);
        JsonWebSignature clientData = parse(request.clientDataJwt());
        JsonNode clientClaims = verifyClientData(clientData, clientKey);
        if (!clientClaims.isObject()) throw new SecurityException("Client-data JWT claims are invalid");

        String xuid = text(claims, "xid");
        String name = text(claims, "xname");
        String identity = text(claims, "mid");
        String titleId = text(claims, "tid");
        if (xuid.isBlank() || name.isBlank() || identity.isBlank())
            throw new SecurityException("Verified Franchise token is missing xid, xname or mid");
        return new AuthenticatedIdentity(name, identity, xuid, "", titleId, clientKey, BedrockSkinDecoder.decode(clientClaims));
    }

    private AuthenticatedIdentity authenticateLegacyChain(LoginConnectionRequest request) throws Exception {
        List<String> chain = request.chain();
        if (chain.size() != 3)
            throw new SecurityException("Login requires a valid modern Franchise token or a three-token Mojang certificate chain");
        JsonWebSignature first = parse(request.chain().get(0));
        PublicKey firstKey = decodePublicKey(stringHeader(first, "x5u"));
        JsonNode firstClaims = verify(first, firstKey);
        if (!MOJANG_ROOT.equals(text(firstClaims, "identityPublicKey")))
            throw new SecurityException("Login chain does not terminate at the pinned Mojang root key");

        PublicKey currentKey = decodePublicKey(MOJANG_ROOT);
        JsonNode secondClaims = verify(parse(chain.get(1)), currentKey);
        requireIssuer(secondClaims, "Mojang");
        currentKey = decodePublicKey(text(secondClaims, "identityPublicKey"));

        JsonNode thirdClaims = verify(parse(chain.get(2)), currentKey);
        requireIssuer(thirdClaims, "Mojang");
        String finalKeyText = text(thirdClaims, "identityPublicKey");
        PublicKey clientKey = decodePublicKey(finalKeyText);
        JsonNode clientClaims = verifyClientData(parse(request.clientDataJwt()), clientKey);
        if (!clientClaims.isObject()) throw new SecurityException("Client-data JWT claims are not an object");

        JsonNode extra = thirdClaims.path("extraData");
        String xuid = text(extra, "XUID");
        String name = text(extra, "displayName");
        String identity = text(extra, "identity");
        if (xuid.isBlank() || name.isBlank() || identity.isBlank())
            throw new SecurityException("Verified Xbox identity is missing XUID, displayName or identity");
        return new AuthenticatedIdentity(name, identity, xuid,
                text(extra, "PlayFabId"), text(extra, "titleId"), clientKey, BedrockSkinDecoder.decode(clientClaims));
    }

    private static PublicKey resolveFranchiseKey(String kid) throws Exception {
        Map<String, PublicKey> current = franchiseKeys;
        if (current.containsKey(kid)) return current.get(kid);
        synchronized (KEY_LOCK) {
            current = franchiseKeys;
            if (current.containsKey(kid)) return current.get(kid);
            if (Instant.now().isBefore(lastKeyFetch.plus(Duration.ofMinutes(5))))
                throw new SecurityException("Unknown Franchise key id; JWKS refresh is rate limited");
            HttpRequest request = HttpRequest.newBuilder(FRANCHISE_JWKS).timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json").header("User-Agent", "PowerTodiumX").GET().build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200)
                throw new SecurityException("Franchise JWKS endpoint returned HTTP " + response.statusCode());
            JsonNode root = JSON.readTree(response.body());
            JsonNode keys = root.path("keys");
            if (!keys.isArray()) throw new SecurityException("Franchise JWKS response has no keys array");
            Map<String, PublicKey> fetched = new HashMap<>();
            for (JsonNode jwk : keys) {
                if (!"RSA".equals(text(jwk, "kty"))) continue;
                String keyId = text(jwk, "kid");
                String modulus = text(jwk, "n");
                String exponent = text(jwk, "e");
                if (keyId.isBlank() || modulus.isBlank() || exponent.isBlank()) continue;
                byte[] n = Base64.getUrlDecoder().decode(modulus);
                byte[] e = Base64.getUrlDecoder().decode(exponent);
                RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, n), new BigInteger(1, e));
                fetched.put(keyId, KeyFactory.getInstance("RSA").generatePublic(spec));
            }
            if (fetched.isEmpty()) throw new SecurityException("Franchise JWKS contained no usable RSA keys");
            franchiseKeys = Map.copyOf(fetched);
            lastKeyFetch = Instant.now();
            return franchiseKeys.get(kid);
        }
    }

    private static JsonWebSignature parse(String compact) throws Exception {
        JsonWebSignature jws = parseCompact(compact);
        if (!"ES384".equals(jws.getAlgorithmHeaderValue()))
            throw new SecurityException("Legacy Bedrock chain and client-data JWTs must use ES384");
        return jws;
    }

    private static JsonWebSignature parseCompact(String compact) throws Exception {
        if (compact == null || compact.isBlank()) throw new SecurityException("Empty JWT");
        JsonWebSignature jws = new JsonWebSignature();
        jws.setCompactSerialization(compact);
        return jws;
    }

    private static JsonNode verify(JsonWebSignature jws, PublicKey key) throws Exception {
        jws.setKey(key);
        if (!jws.verifySignature()) throw new SecurityException("Invalid Bedrock JWT signature");
        JsonNode claims = JSON.readTree(jws.getPayload().getBytes(StandardCharsets.UTF_8));
        if (!claims.isObject()) throw new SecurityException("JWT claims must be a JSON object");
        validateTimes(claims);
        return claims;
    }

    /** Client-data JWTs prove possession of cpk; they are not time-limited identity tickets. */
    private static JsonNode verifyClientData(JsonWebSignature jws, PublicKey key) throws Exception {
        if (!"ES384".equals(jws.getAlgorithmHeaderValue()))
            throw new SecurityException("Client-data JWT must use ES384");
        jws.setKey(key);
        if (!jws.verifySignature()) throw new SecurityException("Client-data JWT is not signed by the authenticated client key");
        JsonNode claims = JSON.readTree(jws.getPayload().getBytes(StandardCharsets.UTF_8));
        if (!claims.isObject()) throw new SecurityException("Client-data JWT claims must be a JSON object");
        return claims;
    }

    private static void validateTimes(JsonNode claims) {
        long now = Instant.now().getEpochSecond();
        long exp = claims.path("exp").asLong(0);
        long nbf = claims.path("nbf").asLong(0);
        if (exp == 0 || now >= exp + 120) throw new SecurityException("JWT is expired or has no exp claim");
        if (nbf > 0 && now + 120 < nbf) throw new SecurityException("JWT is not valid yet");
    }

    private static boolean hasAudience(JsonNode audience, String expected) {
        if (audience.isTextual()) return expected.equals(audience.asText());
        if (audience.isArray()) for (JsonNode value : audience) if (value.isTextual() && expected.equals(value.asText())) return true;
        return false;
    }

    private static String stringHeader(JsonWebSignature jws, String name) {
        Object value = jws.getHeader(name);
        if (!(value instanceof String s) || s.isBlank()) throw new SecurityException("JWT is missing " + name + " header");
        return s;
    }

    private static PublicKey decodePublicKey(String encoded) throws Exception {
        if (encoded == null || encoded.isBlank()) throw new SecurityException("JWT is missing client public key");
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