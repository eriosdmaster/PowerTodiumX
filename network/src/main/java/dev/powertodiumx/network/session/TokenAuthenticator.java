package dev.powertodiumx.network.session;

import org.cloudburstmc.protocol.bedrock.data.auth.AuthType;

@FunctionalInterface
public interface TokenAuthenticator {
    ClientIdentity authenticate(String token, AuthType type) throws Exception;
}
