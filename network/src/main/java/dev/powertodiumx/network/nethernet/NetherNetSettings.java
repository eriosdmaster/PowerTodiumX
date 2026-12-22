package dev.powertodiumx.network.nethernet;

import dev.powertodiumx.bedrockprotocol.BedrockProtocol2259;
import dev.powertodiumx.utilities.Preconditions;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

public record NetherNetSettings(
        InetSocketAddress bindAddress,
        OperatorIdentity identity,
        TokenTrust tokenTrust,
        PongData motd,
        boolean serveHttp,
        boolean requiresTls,
        SslContext sslContext) {
    public NetherNetSettings(InetSocketAddress bindAddress, OperatorIdentity identity, TokenTrust tokenTrust,
                             PongData motd, boolean serveHttp, boolean requiresTls) {
        this(bindAddress, identity, tokenTrust, motd, serveHttp, requiresTls, null);
    }

    public NetherNetSettings {
        Preconditions.requireNonNull(bindAddress, "bindAddress");
        Preconditions.requireNonNull(identity, "identity");
        Preconditions.requireNonNull(tokenTrust, "tokenTrust");
        Preconditions.requireNonNull(motd, "motd");
    }

    public static NetherNetSettings create(InetSocketAddress bindAddress, OperatorIdentity identity) {
        return new NetherNetSettings(bindAddress, identity, TokenTrust.MINECRAFT_AUTH, defaultMotd(), true, true);
    }

    public static NetherNetSettings create(InetSocketAddress bindAddress, OperatorIdentity identity,
                                           SslContext sslContext) {
        return new NetherNetSettings(bindAddress, identity, TokenTrust.MINECRAFT_AUTH, defaultMotd(), true, true,
                Preconditions.requireNonNull(sslContext, "sslContext"));
    }

    public static NetherNetSettings create(InetSocketAddress bindAddress, OperatorIdentity identity,
                                           Path certificateChain, Path privateKey) throws SSLException {
        return create(bindAddress, identity, SslContextBuilder.forServer(certificateChain.toFile(), privateKey.toFile()).build());
    }

    public static NetherNetSettings create(InetSocketAddress bindAddress, OperatorIdentity identity,
                                           Path keyStorePath, char[] password) throws GeneralSecurityException, IOException {
        Preconditions.requireNonNull(keyStorePath, "keyStorePath");
        char[] keyPassword = password == null ? new char[0] : password;
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(keyStorePath)) {
            keyStore.load(input, keyPassword);
        }
        KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keyStore, keyPassword);
        return create(bindAddress, identity, SslContextBuilder.forServer(keyManagers).build());
    }

    public NetherNetSettings withSslContext(SslContext sslContext) {
        return new NetherNetSettings(bindAddress, identity, tokenTrust, motd, serveHttp, requiresTls,
                Preconditions.requireNonNull(sslContext, "sslContext"));
    }

    void validate() {
        if (requiresTls && sslContext == null) {
            throw new IllegalStateException("TLS is required but no SSL context was configured");
        }
    }

    private static PongData defaultMotd() {
        return new PongData.Builder()
                .setServerName("PowerTodiumX")
                .setProtocol(BedrockProtocol2259.PROTOCOL_VERSION)
                .setVersion(BedrockProtocol2259.MINECRAFT_VERSION)
                .setLevelName("World")
                .setTransportLayer(2)
                .build();
    }
}
