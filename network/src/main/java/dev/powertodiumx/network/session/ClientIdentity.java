package dev.powertodiumx.network.session;

import dev.powertodiumx.utilities.Preconditions;

import java.security.PublicKey;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record ClientIdentity(UUID id, String name, String xuid, PublicKey publicKey,
                             boolean authenticated, Map<String, Object> clientData) {
    public ClientIdentity {
        Preconditions.requireNonNull(id, "id");
        Preconditions.requireNotBlank(name, "name");
        Preconditions.requireNonNull(publicKey, "publicKey");
        clientData = Collections.unmodifiableMap(new LinkedHashMap<>(
                java.util.Objects.requireNonNull(clientData, "clientData")));
    }
}
