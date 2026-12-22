package dev.powertodiumx.network.session;

import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;
import org.cloudburstmc.protocol.bedrock.util.ChainValidationResult;
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils;

import java.util.Map;

final class MojangTokenAuthenticator implements TokenAuthenticator {
    @Override
    public ClientIdentity authenticate(String token, AuthType type) throws Exception {
        ChainValidationResult result = EncryptionUtils.validateToken(type, token);
        ChainValidationResult.IdentityClaims claims = result.identityClaims();
        ChainValidationResult.IdentityData data = claims.extraData;
        if (data == null || data.displayName == null || data.displayName.isBlank()) {
            throw new SecurityException("Mojang token has no player identity");
        }
        return new ClientIdentity(resolveId(result.rawIdentityClaims(), data), data.displayName,
                result.signed() ? data.xuid : null, claims.parsedIdentityPublicKey(), result.signed(), Map.of());
    }

    private static java.util.UUID resolveId(Map<String, Object> claims, ChainValidationResult.IdentityData data) {
        Object legacy = claims.get("leguuid");
        if (legacy instanceof String value && !value.isBlank()) {
            return java.util.UUID.fromString(value);
        }
        if (data.identity != null) {
            return data.identity;
        }
        if (data.xuid == null || data.xuid.isBlank()) {
            throw new IllegalArgumentException("Player identity is missing both a legacy UUID and XUID");
        }
        return java.util.UUID.nameUUIDFromBytes(("pocket-auth-1-xuid:" + data.xuid)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
